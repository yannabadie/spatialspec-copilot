package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayResult
import com.yannabadie.spatialspeccopilot.copilot.ai.HttpsAiRelayTransport
import com.yannabadie.spatialspeccopilot.copilot.ai.mapNetworkException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLHandshakeException

class HttpsAiRelayTransportTest {

    private data class CapturedRequest(
        val method: String,
        val path: String,
        val headers: List<Pair<String, String>>,
        val body: ByteArray
    ) {
        fun header(name: String): String? =
            headers.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second

        fun headerNamesLower(): Set<String> = headers.map { it.first.lowercase() }.toSet()

        fun assertNoDuplicateHeaders() {
            headers.groupBy { it.first.lowercase() }.forEach { (name, values) ->
                assertEquals("Header $name must appear once", 1, values.size)
            }
        }
    }

    private class LocalRelayServer(
        private val handler: (CapturedRequest, Socket) -> Unit
    ) : Closeable {
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val baseUrl: String = "http://127.0.0.1:${serverSocket.localPort}"
        val connections = AtomicInteger(0)
        val requests = CopyOnWriteArrayList<CapturedRequest>()
        val firstRequest = CountDownLatch(1)
        val lastError = AtomicReference<Throwable?>(null)
        private val sockets = CopyOnWriteArrayList<Socket>()

        private val acceptThread = Thread({
            try {
                while (!serverSocket.isClosed) {
                    val socket = serverSocket.accept()
                    connections.incrementAndGet()
                    sockets.add(socket)
                    Thread({ handle(socket) }, "local-relay-conn").apply {
                        isDaemon = true
                        start()
                    }
                }
            } catch (_: SocketException) {
                // Closed by the test.
            } catch (error: Throwable) {
                lastError.set(error)
            }
        }, "local-relay-accept").apply {
            isDaemon = true
            start()
        }

        private fun handle(socket: Socket) {
            try {
                socket.soTimeout = 10_000
                val input = socket.getInputStream()
                val requestLine = readHttpLine(input) ?: return
                val parts = requestLine.split(" ")
                val headers = mutableListOf<Pair<String, String>>()
                while (true) {
                    val line = readHttpLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers += line.substring(0, colon).trim() to line.substring(colon + 1).trim()
                    }
                }
                val contentLength = headers.firstOrNull {
                    it.first.equals("Content-Length", ignoreCase = true)
                }?.second?.toIntOrNull() ?: 0
                val body = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val count = input.read(body, read, contentLength - read)
                    if (count < 0) break
                    read += count
                }
                val request = CapturedRequest(
                    method = parts.getOrElse(0) { "" },
                    path = parts.getOrElse(1) { "" },
                    headers = headers,
                    body = body.copyOf(read)
                )
                requests += request
                firstRequest.countDown()
                handler(request, socket)
            } catch (error: Throwable) {
                if (!serverSocket.isClosed) lastError.set(error)
            } finally {
                runCatching { socket.close() }
            }
        }

        override fun close() {
            runCatching { serverSocket.close() }
            sockets.forEach { runCatching { it.close() } }
            acceptThread.join(1_000)
        }
    }

    private fun respond(
        socket: Socket,
        status: Int,
        body: ByteArray,
        contentType: String = "application/json",
        extraHeaders: List<Pair<String, String>> = emptyList()
    ) {
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason(status)).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            for ((name, value) in extraHeaders) {
                append(name).append(": ").append(value).append("\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        val output = socket.getOutputStream()
        output.write(head.toByteArray(StandardCharsets.US_ASCII))
        output.write(body)
        output.flush()
    }

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        302 -> "Found"
        400 -> "Bad Request"
        403 -> "Forbidden"
        413 -> "Payload Too Large"
        415 -> "Unsupported Media Type"
        418 -> "I'm a teapot"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        504 -> "Gateway Timeout"
        else -> "Status"
    }

    private fun validResponseJson(): String =
        "{\"schema\":\"spatialspec.propose.response/1\"," +
            "\"request_id\":\"b1f7c9e2a4d84c0f9a3e5d6c7b8a9f01\"," +
            "\"prompt_id\":\"eafd01b1923c39c5\"," +
            "\"model\":{\"requested\":\"gemini-4-neon\",\"version\":\"gemini-4-neon-001\"," +
            "\"thinking_level\":\"LOW\",\"location\":\"global\"}," +
            "\"latency_ms\":16840," +
            "\"usage\":{\"prompt_tokens\":1985,\"output_tokens\":171,\"thoughts_tokens\":1630," +
            "\"cost_micro_usd\":32970}," +
            "\"finish_reason\":\"STOP\"," +
            "\"model_input\":\"BOXES (centre; full size)\\n- BASE_RING: centre (0, -160, 0); size (242, 59.8, 242)\"," +
            "\"model_output\":\"{\\\"moves\\\":[],\\\"rules\\\":[]}\"}"

    private fun errorBody(error: String, retryAfterS: Int? = null): ByteArray =
        ("{\"schema\":\"spatialspec.error/1\",\"error\":\"$error\"," +
            "\"request_id\":\"req-1\",\"retry_after_s\":${retryAfterS ?: "null"}}")
            .toByteArray(StandardCharsets.UTF_8)

    private fun healthBody(status: String): ByteArray =
        ("{\"schema\":\"spatialspec.health/1\",\"status\":\"$status\"," +
            "\"prompt_id\":\"eafd01b1923c39c5\",\"model\":\"gemini-4-neon\"}")
            .toByteArray(StandardCharsets.UTF_8)

    private suspend fun withServer(
        responder: (CapturedRequest, Socket) -> Unit,
        block: suspend (LocalRelayServer) -> Unit
    ) {
        val server = LocalRelayServer(responder)
        try {
            block(server)
        } finally {
            server.close()
        }
    }

    @Test
    fun valid200_parsesEnvelopeSendsExactHeadersAndOneRequest() = runBlocking {
        val requestJson =
            "{\"schema\":\"spatialspec.propose.request/1\",\"design_level\":2," +
                "\"sentence\":\"Give the avionics bay at least 45 mm of lateral clearance.\"}"
        withServer({ _, socket ->
            respond(socket, 200, validResponseJson().toByteArray(StandardCharsets.UTF_8))
        }) { server ->
            val transport = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true)
            val result = transport.propose(requestJson, null)

            assertTrue("Expected a parsed answer, got $result", result is AiRelayResult.Answer)
            val envelope = (result as AiRelayResult.Answer).envelope
            assertEquals("spatialspec.propose.response/1", envelope.schema)
            assertEquals("b1f7c9e2a4d84c0f9a3e5d6c7b8a9f01", envelope.requestId)
            assertEquals("eafd01b1923c39c5", envelope.promptId)
            assertEquals("gemini-4-neon", envelope.modelRequested)
            assertEquals("gemini-4-neon-001", envelope.modelVersion)
            assertEquals("LOW", envelope.thinkingLevel)
            assertEquals("global", envelope.location)
            assertEquals(16840, envelope.latencyMs)
            assertEquals(1985, envelope.promptTokens)
            assertEquals(171, envelope.outputTokens)
            assertEquals(1630, envelope.thoughtsTokens)
            assertEquals(32970L, envelope.costMicroUsd)
            assertEquals("STOP", envelope.finishReason)
            assertTrue(envelope.modelInput.startsWith("BOXES (centre; full size)"))
            assertEquals("{\"moves\":[],\"rules\":[]}", envelope.modelOutput)

            assertEquals("Exactly one connection and one request", 1, server.connections.get())
            assertEquals("Exactly one request", 1, server.requests.size)
            val request = server.requests.single()
            assertEquals("POST", request.method)
            assertEquals("/v1/propose", request.path)
            assertEquals(requestJson, String(request.body, StandardCharsets.UTF_8))

            request.assertNoDuplicateHeaders()
            // useCaches=false makes the JDK add Cache-Control/Pragma: no-cache;
            // the application itself sends only its closed header list plus Host/Content-Length/Connection.
            assertEquals(
                setOf(
                    "host", "user-agent", "content-type", "accept", "connection", "content-length",
                    "cache-control", "pragma"
                ),
                request.headerNamesLower()
            )
            assertEquals("SpatialSpecCopilot/1.2", request.header("User-Agent"))
            assertFalse(request.header("User-Agent")!!.contains("Android"))
            assertFalse(request.header("User-Agent")!!.contains("Dalvik"))
            assertEquals("application/json; charset=utf-8", request.header("Content-Type"))
            assertEquals("application/json", request.header("Accept"))
            assertEquals("close", request.header("Connection"))
            assertEquals("no-cache", request.header("Cache-Control"))
            assertEquals("no-cache", request.header("Pragma"))
            assertEquals(requestJson.toByteArray(StandardCharsets.UTF_8).size.toString(),
                request.header("Content-Length"))
            assertNull(request.header("X-Judge-Code"))
        }
    }

    @Test
    fun judgeCodeHeaderOnlyWhenEntered() = runBlocking {
        withServer({ _, socket ->
            respond(socket, 200, validResponseJson().toByteArray(StandardCharsets.UTF_8))
        }) { server ->
            val withCode = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).propose("{}", "JUDGE-ABC12")
            assertTrue(withCode is AiRelayResult.Answer)
            val request = server.requests.single()
            request.assertNoDuplicateHeaders()
            assertEquals(
                setOf(
                    "host", "user-agent", "content-type", "accept", "connection",
                    "content-length", "x-judge-code", "cache-control", "pragma"
                ),
                request.headerNamesLower()
            )
            assertEquals("JUDGE-ABC12", request.header("X-Judge-Code"))
            assertEquals(1, server.connections.get())
        }
        withServer({ _, socket ->
            respond(socket, 200, validResponseJson().toByteArray(StandardCharsets.UTF_8))
        }) { server ->
            val blank = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).propose("{}", "   ")
            assertTrue(blank is AiRelayResult.Answer)
            val request = server.requests.single()
            assertNull(request.header("X-Judge-Code"))
            assertEquals(1, server.connections.get())
        }
    }

    @Test
    fun everyRelayErrorMapsToItsFailureWithOneRequest() = runBlocking {
        data class ErrorCase(
            val status: Int,
            val error: String,
            val expected: AiFailure,
            val retryAfterHeader: String? = null,
            val retryAfterBody: Int? = null
        )
        val cases = listOf(
            ErrorCase(400, "bad_request", AiFailure.InvalidProposal),
            ErrorCase(400, "bad_sentence", AiFailure.InvalidProposal),
            ErrorCase(403, "bad_judge_code", AiFailure.BadJudgeCode),
            ErrorCase(413, "too_large", AiFailure.InvalidProposal),
            ErrorCase(415, "bad_type", AiFailure.InvalidProposal),
            ErrorCase(429, "quota_day", AiFailure.QuotaDay),
            ErrorCase(429, "quota_total", AiFailure.QuotaTotal),
            ErrorCase(429, "rate_limited", AiFailure.RateLimited(180), retryAfterHeader = "180"),
            ErrorCase(429, "rate_limited", AiFailure.RateLimited(75), retryAfterBody = 75),
            ErrorCase(500, "internal", AiFailure.ServiceUnreachable),
            ErrorCase(502, "upstream_error", AiFailure.ServiceUnreachable),
            ErrorCase(502, "model_output_invalid", AiFailure.InvalidProposal),
            ErrorCase(503, "demo_disabled", AiFailure.ServiceUnreachable),
            ErrorCase(503, "budget_store_unavailable", AiFailure.ServiceUnreachable),
            ErrorCase(504, "upstream_timeout", AiFailure.TimedOutServer)
        )
        for (case in cases) {
            withServer({ _, socket ->
                val extra = listOfNotNull(case.retryAfterHeader?.let { "Retry-After" to it })
                respond(socket, case.status, errorBody(case.error, case.retryAfterBody), extraHeaders = extra)
            }) { server ->
                val result = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).propose("{}", null)
                assertEquals(
                    "HTTP ${case.status} ${case.error}",
                    AiRelayResult.Failure(case.expected),
                    result
                )
                assertEquals("HTTP ${case.status} ${case.error} request count", 1, server.requests.size)
                assertEquals("HTTP ${case.status} ${case.error} connection count", 1, server.connections.get())
                assertEquals("HTTP ${case.status} ${case.error} path", "/v1/propose", server.requests.single().path)
            }
        }
    }

    @Test
    fun foreign200ResponseIsNeverInvalidProposalOrGeminiAnswer() = runBlocking {
        val bodies = listOf(
            "not json at all" to "application/json",
            "<html><body>Wi-Fi login portal</body></html>" to "text/html",
            "{\"schema\":\"spatialspec.error/1\",\"error\":\"internal\"}" to "application/json",
            "{\"schema\":\"spatialspec.propose.response/2\",\"model_output\":\"{}\"}" to "application/json",
            "{\"schema\":\"spatialspec.propose.response/1\"}" to "application/json"
        )
        for ((body, contentType) in bodies) {
            withServer({ _, socket ->
                respond(socket, 200, body.toByteArray(StandardCharsets.UTF_8), contentType = contentType)
            }) { server ->
                val result = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).propose("{}", null)
                assertEquals(AiRelayResult.Failure(AiFailure.ServiceUnreachable), result)
                assertEquals(1, server.requests.size)
                assertEquals(1, server.connections.get())
            }
        }
    }

    @Test
    fun foreignErrorBodiesStayServiceUnreachable() = runBlocking {
        val cases = listOf(
            400 to "<html>bad gateway</html>",
            403 to "<html>Google 403</html>",
            403 to "{\"schema\":\"spatialspec.error/1\",\"error\":\"other\"}",
            429 to "{\"schema\":\"spatialspec.error/1\",\"error\":\"unknown\"}",
            500 to "<html>proxy error</html>",
            503 to "{\"error\":\"demo_disabled\"}",
            418 to "{\"schema\":\"spatialspec.error/1\",\"error\":\"internal\"}"
        )
        for ((status, body) in cases) {
            withServer({ _, socket ->
                respond(socket, status, body.toByteArray(StandardCharsets.UTF_8), contentType = "text/html")
            }) { server ->
                val result = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).propose("{}", null)
                assertEquals(
                    "HTTP $status with $body",
                    AiRelayResult.Failure(AiFailure.ServiceUnreachable),
                    result
                )
                assertEquals(1, server.requests.size)
                assertEquals(1, server.connections.get())
            }
        }
    }

    @Test
    fun redirect302IsNotFollowed() = runBlocking {
        val target = LocalRelayServer { _, socket ->
            respond(socket, 200, validResponseJson().toByteArray(StandardCharsets.UTF_8))
        }
        try {
            withServer({ _, socket ->
                respond(
                    socket,
                    302,
                    ByteArray(0),
                    extraHeaders = listOf("Location" to "${target.baseUrl}/v1/propose")
                )
            }) { server ->
                val result = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).propose("{}", null)
                assertEquals(AiRelayResult.Failure(AiFailure.ServiceUnreachable), result)
                Thread.sleep(150)
                assertEquals(1, server.requests.size)
                assertEquals(1, server.connections.get())
                assertEquals("Redirect target must receive nothing", 0, target.requests.size)
                assertEquals(0, target.connections.get())
            }
        } finally {
            target.close()
        }
    }

    @Test
    fun responseOver65536BytesIsRefused() = runBlocking {
        val base = validResponseJson()
        val oversized = base + " ".repeat(65_537 - base.toByteArray(StandardCharsets.UTF_8).size)
        withServer({ _, socket ->
            respond(socket, 200, oversized.toByteArray(StandardCharsets.UTF_8))
        }) { server ->
            val result = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).propose("{}", null)
            assertEquals(AiRelayResult.Failure(AiFailure.ServiceUnreachable), result)
            assertEquals(1, server.requests.size)
            assertEquals(1, server.connections.get())
        }
        val exact = base + " ".repeat(65_536 - base.toByteArray(StandardCharsets.UTF_8).size)
        withServer({ _, socket ->
            respond(socket, 200, exact.toByteArray(StandardCharsets.UTF_8))
        }) { server ->
            val result = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).propose("{}", null)
            assertTrue("65536 bytes is the allowed ceiling, got $result", result is AiRelayResult.Answer)
            assertEquals(1, server.requests.size)
        }
    }

    @Test
    fun slowServerHitsInjectedTotalTimeout() = runBlocking {
        withServer({ _, socket ->
            Thread.sleep(2_000)
            runCatching { respond(socket, 200, validResponseJson().toByteArray(StandardCharsets.UTF_8)) }
        }) { server ->
            val transport = HttpsAiRelayTransport(
                baseUrl = server.baseUrl,
                connectTimeoutMs = 1_000,
                readTimeoutMs = 5_000,
                totalTimeoutMs = 200L,
                allowLoopback = true
            )
            val startedAt = System.nanoTime()
            val result = transport.propose("{}", null)
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
            assertEquals(AiRelayResult.Failure(AiFailure.TimedOutClient), result)
            assertTrue("Client timeout should fire quickly, took $elapsedMs ms", elapsedMs < 1_500L)
            assertEquals(1, server.requests.size)
            assertEquals(1, server.connections.get())
        }
    }

    @Test
    fun cutWithoutResponseIsServiceUnreachable() = runBlocking {
        withServer({ _, _ ->
            // Returning closes the socket without a single response byte.
        }) { server ->
            val result = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).propose("{}", null)
            assertEquals(AiRelayResult.Failure(AiFailure.ServiceUnreachable), result)
            assertEquals(1, server.requests.size)
            assertEquals(1, server.connections.get())
        }
    }

    @Test
    fun cancellationDisconnectsOnBackgroundThreadAndNeverRetries() = runBlocking {
        val peerClosed = CountDownLatch(1)
        withServer({ _, socket ->
            socket.soTimeout = 10_000
            val input = socket.getInputStream()
            try {
                while (input.read() >= 0) {
                    // Wait for the client to disconnect.
                }
            } catch (_: IOException) {
                // Reset/close is expected after disconnect().
            } finally {
                peerClosed.countDown()
            }
        }) { server ->
            val disconnectThread = AtomicReference<String?>(null)
            val transport = HttpsAiRelayTransport(
                baseUrl = server.baseUrl,
                connectTimeoutMs = 2_000,
                readTimeoutMs = 10_000,
                totalTimeoutMs = 10_000L,
                allowLoopback = true,
                disconnectScheduler = { runnable ->
                    Thread({
                        disconnectThread.set(Thread.currentThread().name)
                        runnable.run()
                    }, "ai-relay-disconnect-test").apply {
                        isDaemon = true
                        start()
                    }
                }
            )
            val callerThread = Thread.currentThread().name
            val cancelled = AtomicReference<Throwable?>(null)
            val job = launch(Dispatchers.Default) {
                try {
                    transport.propose("{}", null)
                } catch (error: CancellationException) {
                    cancelled.set(error)
                    throw error
                }
            }
            assertTrue("Server must receive the request", server.firstRequest.await(5, TimeUnit.SECONDS))
            job.cancelAndJoin()
            assertNotNull("Cancellation must reach the caller", cancelled.get())
            assertTrue("disconnect() must close the socket", peerClosed.await(5, TimeUnit.SECONDS))
            val disconnectName = disconnectThread.get()
            assertNotNull("disconnect() must run on a background thread", disconnectName)
            assertTrue(disconnectName != callerThread)
            assertEquals("ai-relay-disconnect-test", disconnectName)
            Thread.sleep(150)
            assertEquals("A cancelled call must not be retried", 1, server.requests.size)
            assertEquals(1, server.connections.get())
        }
    }

    @Test
    fun exceptionMappingFollowsTheSpecTable() {
        assertEquals(AiFailure.NoNetwork, mapNetworkException(UnknownHostException("Unable to resolve host")))
        assertEquals(AiFailure.NoNetwork, mapNetworkException(NoRouteToHostException("No route to host")))
        assertEquals(
            AiFailure.NoNetwork,
            mapNetworkException(ConnectException("failed: ENETUNREACH (Network is unreachable)"))
        )
        assertEquals(
            AiFailure.ServiceUnreachable,
            mapNetworkException(ConnectException("Connection refused"))
        )
        assertEquals(
            AiFailure.ServiceUnreachable,
            mapNetworkException(SSLHandshakeException("CertificateExpiredException"), readPhase = false)
        )
        assertEquals(
            AiFailure.ServiceUnreachable,
            mapNetworkException(SocketTimeoutException("connect timed out"), readPhase = false)
        )
        assertEquals(
            AiFailure.TimedOutClient,
            mapNetworkException(SocketTimeoutException("Read timed out"), readPhase = true)
        )
        assertEquals(AiFailure.ServiceUnreachable, mapNetworkException(IOException("connection reset")))
        assertEquals(AiFailure.ServiceUnreachable, mapNetworkException(IllegalStateException("unexpected")))
    }

    @Test
    fun closedLoopbackPortIsServiceUnreachable() = runBlocking {
        val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val transport = HttpsAiRelayTransport(
            baseUrl = "http://127.0.0.1:$port",
            connectTimeoutMs = 1_000,
            readTimeoutMs = 1_000,
            totalTimeoutMs = 2_000L,
            allowLoopback = true
        )
        val result = transport.propose("{}", null)
        assertEquals(AiRelayResult.Failure(AiFailure.ServiceUnreachable), result)
    }

    @Test
    fun healthMapsEveryStatusCode() = runBlocking {
        val expected = listOf(
            "ok" to null,
            "disabled" to AiFailure.ServiceUnreachable,
            "degraded" to AiFailure.ServiceUnreachable,
            "quota_day" to AiFailure.QuotaDay,
            "quota_total" to AiFailure.QuotaTotal,
            "something_else" to AiFailure.ServiceUnreachable
        )
        for ((status, failure) in expected) {
            withServer({ _, socket ->
                respond(socket, 200, healthBody(status))
            }) { server ->
                val actual = HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).health()
                assertEquals("health status $status", failure, actual)
                assertEquals(1, server.requests.size)
                assertEquals(1, server.connections.get())
                val request = server.requests.single()
                assertEquals("GET", request.method)
                assertEquals("/v1/health", request.path)
                request.assertNoDuplicateHeaders()
                assertEquals(
                    setOf("host", "user-agent", "accept", "connection", "cache-control", "pragma"),
                    request.headerNamesLower()
                )
                assertEquals("SpatialSpecCopilot/1.2", request.header("User-Agent"))
                assertNull(request.header("X-Judge-Code"))
            }
        }
        withServer({ _, socket ->
            respond(socket, 200, "<html>portal</html>".toByteArray(StandardCharsets.UTF_8), contentType = "text/html")
        }) { server ->
            assertEquals(AiFailure.ServiceUnreachable, HttpsAiRelayTransport(server.baseUrl, allowLoopback = true).health())
            assertEquals(1, server.requests.size)
        }
    }
}

private fun readHttpLine(input: InputStream): String? {
    val out = StringBuilder()
    while (true) {
        val byte = input.read()
        if (byte < 0) return if (out.isEmpty()) null else out.toString()
        if (byte == '\n'.code) return out.toString().trimEnd('\r')
        out.append(byte.toChar())
    }
}
