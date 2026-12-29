package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.BuildConfig
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonNumber
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.model.AiRelayEnvelope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Real HTTPS transport for the Gemini relay, using only [HttpURLConnection].
 *
 * One press sends exactly one request: no redirect is followed, no cache is used and a
 * fixed-length body is streamed once. Cancellation and the total budget of [TOTAL_TIMEOUT_MS] call
 * `disconnect()` on a background thread. Network exceptions map to the ten card failures
 * (confirmed by a trial on PICO Emulator 6.3.1 with airplane mode). Loopback HTTP is
 * refused unless [allowLoopback] is explicitly true (debug builds only, via BuildConfig.DEBUG).
 */
class HttpsAiRelayTransport(
    baseUrl: String,
    private val connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = READ_TIMEOUT_MS,
    private val totalTimeoutMs: Long = TOTAL_TIMEOUT_MS,
    private val maxResponseBytes: Int = MAX_RESPONSE_BYTES,
    private val allowLoopback: Boolean = false,
    private val disconnectScheduler: (Runnable) -> Unit = { runnable ->
        Thread(runnable, "ai-relay-disconnect").apply {
            isDaemon = true
            start()
        }
    }
) : AiRelayTransport {

    private val baseUrl: String = baseUrl.trimEnd('/')

    init {
        require(this.baseUrl.isNotEmpty()) { "Relay base URL must not be empty" }
        require(isAllowedTransportUrl(this.baseUrl, allowLoopback)) {
            "Relay base URL must be HTTPS (or localhost loopback with allowLoopback in debug)"
        }
        require(connectTimeoutMs > 0) { "connectTimeoutMs must be positive" }
        require(readTimeoutMs > 0) { "readTimeoutMs must be positive" }
        require(totalTimeoutMs > 0L) { "totalTimeoutMs must be positive" }
        require(maxResponseBytes > 0) { "maxResponseBytes must be positive" }
    }

    override suspend fun propose(requestJson: String, judgeCode: String?): AiRelayResult {
        val body = requestJson.toByteArray(Charsets.UTF_8)
        return when (val exchange = execute("POST", "/v1/propose", body, judgeCode)) {
            is Exchange.Failed -> AiRelayResult.Failure(exchange.failure)
            is Exchange.Response -> when (exchange.code) {
                200 -> {
                    if (exchange.bodyTooLong) {
                        AiRelayResult.Failure(AiFailure.ServiceUnreachable)
                    } else {
                        val envelope = parseEnvelope(exchange.body)
                        if (envelope == null) {
                            AiRelayResult.Failure(AiFailure.ServiceUnreachable)
                        } else {
                            AiRelayResult.Answer(envelope)
                        }
                    }
                }
                else -> AiRelayResult.Failure(mapHttpError(exchange))
            }
        }
    }

    override suspend fun health(): AiFailure? {
        return when (val exchange = execute("GET", "/v1/health", null, null)) {
            is Exchange.Failed -> exchange.failure
            is Exchange.Response -> when (exchange.code) {
                200 -> if (exchange.bodyTooLong) {
                    AiFailure.ServiceUnreachable
                } else {
                    parseHealth(exchange.body)
                }
                else -> mapHttpError(exchange)
            }
        }
    }

    private suspend fun execute(
        method: String,
        path: String,
        body: ByteArray?,
        judgeCode: String?
    ): Exchange {
        val outcome = withTimeoutOrNull(totalTimeoutMs) {
            suspendCancellableCoroutine<Exchange> { continuation ->
                val connectionRef = AtomicReference<HttpURLConnection?>(null)
                val cancelled = AtomicBoolean(false)
                val disconnectStarted = AtomicBoolean(false)

                fun requestDisconnect() {
                    val connection = connectionRef.get() ?: return
                    if (disconnectStarted.compareAndSet(false, true)) {
                        disconnectScheduler(Runnable { runCatching { connection.disconnect() } })
                    }
                }

                continuation.invokeOnCancellation {
                    cancelled.set(true)
                    requestDisconnect()
                }

                val worker = Thread({
                    var result: Exchange? = null
                    try {
                        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
                        connectionRef.set(connection)
                        if (cancelled.get()) {
                            requestDisconnect()
                            return@Thread
                        }
                        result = perform(connection, method, body, judgeCode)
                    } catch (error: Exception) {
                        if (!cancelled.get()) {
                            result = Exchange.Failed(mapNetworkException(error))
                        }
                    } finally {
                        requestDisconnect()
                    }
                    val finalResult = result
                    if (!cancelled.get() && finalResult != null) {
                        try {
                            continuation.resume(finalResult) { _, _, _ -> }
                        } catch (_: IllegalStateException) {
                            // The continuation was cancelled or completed concurrently.
                        }
                    }
                }, "ai-relay-request").apply {
                    isDaemon = true
                }
                if (!cancelled.get()) {
                    worker.start()
                }
            }
        }
        return outcome ?: Exchange.Failed(AiFailure.TimedOutClient)
    }

    private fun perform(
        connection: HttpURLConnection,
        method: String,
        body: ByteArray?,
        judgeCode: String?
    ): Exchange {
        connection.requestMethod = method
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.doInput = true
        if (body != null) {
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(body.size)
        }
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "application/json")
        // Closed header list: User-Agent, Accept, Content-Type and optional X-Judge-Code.
        // Connection: close avoids reusing a connection; useCaches = false makes HttpURLConnection
        // add Cache-Control: no-cache and Pragma: no-cache. No other application header is sent.
        connection.setRequestProperty("Connection", "close")
        if (body != null) {
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        val trimmedJudgeCode = judgeCode?.trim().orEmpty()
        if (trimmedJudgeCode.isNotEmpty()) {
            connection.setRequestProperty("X-Judge-Code", trimmedJudgeCode)
        }

        var connected = false
        return try {
            connection.connect()
            connected = true
            if (body != null) {
                connection.outputStream.use { output -> output.write(body) }
            }
            val status = connection.responseCode
            val retryAfter = connection.getHeaderField("Retry-After").orEmpty()
            val header = Exchange.Response(code = status, retryAfter = retryAfter)
            when {
                status == 200 -> {
                    val capped = readCapped(connection.inputStream)
                    header.copy(body = capped.bytes, bodyTooLong = capped.tooLong)
                }
                status in 300..399 -> header
                else -> {
                    val stream = connection.errorStream
                    if (stream == null) {
                        header
                    } else {
                        val capped = readCapped(stream)
                        header.copy(body = capped.bytes, bodyTooLong = capped.tooLong)
                    }
                }
            }
        } catch (error: Exception) {
            Exchange.Failed(mapNetworkException(error, readPhase = connected))
        }
    }

    private fun readCapped(stream: InputStream): CappedBody {
        stream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxResponseBytes) {
                    return CappedBody(ByteArray(0), tooLong = true)
                }
                output.write(buffer, 0, read)
            }
            return CappedBody(output.toByteArray(), tooLong = false)
        }
    }

    private fun parseEnvelope(raw: ByteArray): AiRelayEnvelope? = runCatching {
        val root = PureKotlinJson.parse(raw.toString(Charsets.UTF_8), strict = true)
            .asObjectOrThrow("propose response must be a JSON object")
        require(root.requireString("schema") == PROPOSE_RESPONSE_SCHEMA)
        val model = root.requireObject("model")
        val usage = root.requireObject("usage")
        AiRelayEnvelope(
            schema = PROPOSE_RESPONSE_SCHEMA,
            requestId = root.requireString("request_id"),
            promptId = root.requireString("prompt_id"),
            modelRequested = model.requireString("requested"),
            modelVersion = model.requireString("version"),
            thinkingLevel = model.requireString("thinking_level"),
            location = model.requireString("location"),
            latencyMs = root.requireInt("latency_ms"),
            promptTokens = usage.requireInt("prompt_tokens"),
            outputTokens = usage.requireInt("output_tokens"),
            thoughtsTokens = usage.requireInt("thoughts_tokens"),
            costMicroUsd = usage.requireLong("cost_micro_usd"),
            finishReason = root.requireString("finish_reason"),
            modelInput = root.requireString("model_input"),
            modelOutput = root.requireString("model_output")
        )
    }.getOrNull()

    private fun parseHealth(raw: ByteArray): AiFailure? {
        val status = runCatching {
            val root = PureKotlinJson.parse(raw.toString(Charsets.UTF_8), strict = true)
                .asObjectOrThrow("health response must be a JSON object")
            require(root.requireString("schema") == HEALTH_SCHEMA)
            root.requireString("status")
        }.getOrNull() ?: return AiFailure.ServiceUnreachable
        return when (status) {
            "ok" -> null
            "disabled", "degraded" -> AiFailure.ServiceUnreachable
            "quota_day" -> AiFailure.QuotaDay
            "quota_total" -> AiFailure.QuotaTotal
            else -> AiFailure.ServiceUnreachable
        }
    }

    private fun mapHttpError(response: Exchange.Response): AiFailure {
        if (response.bodyTooLong) return AiFailure.ServiceUnreachable
        val relayError = parseRelayError(response.body) ?: return AiFailure.ServiceUnreachable
        return when (response.code) {
            400 -> when (relayError.name) {
                "bad_request", "bad_sentence" -> AiFailure.InvalidProposal
                else -> AiFailure.ServiceUnreachable
            }
            403 -> if (relayError.name == "bad_judge_code") {
                AiFailure.BadJudgeCode
            } else {
                AiFailure.ServiceUnreachable
            }
            413 -> if (relayError.name == "too_large") {
                AiFailure.InvalidProposal
            } else {
                AiFailure.ServiceUnreachable
            }
            415 -> if (relayError.name == "bad_type") {
                AiFailure.InvalidProposal
            } else {
                AiFailure.ServiceUnreachable
            }
            429 -> when (relayError.name) {
                "quota_day" -> AiFailure.QuotaDay
                "quota_total" -> AiFailure.QuotaTotal
                "rate_limited" -> AiFailure.RateLimited(
                    resolveRetryAfterSeconds(response.retryAfter, relayError.retryAfterSeconds)
                )
                else -> AiFailure.ServiceUnreachable
            }
            500 -> AiFailure.ServiceUnreachable
            502 -> if (relayError.name == "model_output_invalid") {
                AiFailure.InvalidProposal
            } else {
                AiFailure.ServiceUnreachable
            }
            503 -> AiFailure.ServiceUnreachable
            504 -> if (relayError.name == "upstream_timeout") {
                AiFailure.TimedOutServer
            } else {
                AiFailure.ServiceUnreachable
            }
            else -> AiFailure.ServiceUnreachable
        }
    }

    private fun parseRelayError(raw: ByteArray): RelayError? = runCatching {
        val root = PureKotlinJson.parse(raw.toString(Charsets.UTF_8), strict = true)
            .asObjectOrThrow("error response must be a JSON object")
        require(root.requireString("schema") == ERROR_SCHEMA)
        val retryAfterSeconds = (root.fields["retry_after_s"] as? JsonNumber)?.value?.toInt()
        RelayError(root.requireString("error"), retryAfterSeconds)
    }.getOrNull()

    private fun resolveRetryAfterSeconds(header: String, bodySeconds: Int?): Int {
        val headerSeconds = header.trim().toIntOrNull()?.takeIf { it > 0 }
        if (headerSeconds != null) return headerSeconds
        if (bodySeconds != null && bodySeconds > 0) return bodySeconds
        return DEFAULT_RETRY_AFTER_SECONDS
    }

    private sealed interface Exchange {
        data class Response(
            val code: Int,
            val retryAfter: String = "",
            val body: ByteArray = ByteArray(0),
            val bodyTooLong: Boolean = false
        ) : Exchange

        data class Failed(val failure: AiFailure) : Exchange
    }

    private data class CappedBody(val bytes: ByteArray, val tooLong: Boolean)

    private data class RelayError(val name: String, val retryAfterSeconds: Int?)

    companion object {
        const val USER_AGENT: String = "SpatialSpecCopilot/${BuildConfig.VERSION_NAME}"
        const val CONNECT_TIMEOUT_MS: Int = 10_000
        /** A sleeping relay needs 11.5 s to start, then gives the model 35 s: the app waits for both. */
        const val TOTAL_TIMEOUT_MS: Long = 55_000L
        const val READ_TIMEOUT_MS: Int = 55_000
        const val MAX_RESPONSE_BYTES: Int = 65_536
        const val CERTIFICATE_DATE_WARNING: String = "Check the date and time of this device."
        const val PROPOSE_RESPONSE_SCHEMA: String = "spatialspec.propose.response/1"
        const val ERROR_SCHEMA: String = "spatialspec.error/1"
        const val HEALTH_SCHEMA: String = "spatialspec.health/1"
        private const val DEFAULT_RETRY_AFTER_SECONDS: Int = 60

        private fun isAllowedTransportUrl(url: String, allowLoopback: Boolean): Boolean {
            if (url.startsWith("https://")) return true
            if (!allowLoopback) return false
            if (url == "http://127.0.0.1") return true
            if (url.startsWith("http://127.0.0.1:")) return true
            if (url.startsWith("http://127.0.0.1/")) return true
            return false
        }
    }
}

private fun JsonObject.requireInt(key: String): Int {
    val value = (fields[key] as? JsonNumber)?.value
        ?: throw IllegalArgumentException("Missing/invalid number '$key'")
    require(value.isFinite() && value >= Int.MIN_VALUE && value <= Int.MAX_VALUE) {
        "Number out of range '$key'"
    }
    return value.toInt()
}

private fun JsonObject.requireLong(key: String): Long {
    val value = (fields[key] as? JsonNumber)?.value
        ?: throw IllegalArgumentException("Missing/invalid number '$key'")
    require(value.isFinite() && value >= Long.MIN_VALUE && value <= Long.MAX_VALUE) {
        "Number out of range '$key'"
    }
    return value.toLong()
}

/**
 * Maps Java network/TLS exceptions to the card failures. A trial confirmed that airplane mode
 * on PICO Emulator 6.3.1 raises [UnknownHostException] before any TCP attempt.
 */
internal fun mapNetworkException(error: Throwable, readPhase: Boolean = true): AiFailure {
    if (error is UnknownHostException || error is NoRouteToHostException) {
        return AiFailure.NoNetwork
    }
    if (error is ConnectException && error.message?.contains("ENETUNREACH", ignoreCase = true) == true) {
        return AiFailure.NoNetwork
    }
    if (isCertificateDateError(error)) {
        return AiFailure.ServiceUnreachableDate
    }
    if (error is SocketTimeoutException) {
        return if (readPhase) AiFailure.TimedOutClient else AiFailure.ServiceUnreachable
    }
    return AiFailure.ServiceUnreachable
}

private fun isCertificateDateError(error: Throwable): Boolean {
    var current: Throwable? = error
    while (current != null) {
        if (current is CertificateExpiredException || current is CertificateNotYetValidException) {
            return true
        }
        current = current.cause
    }
    return false
}
