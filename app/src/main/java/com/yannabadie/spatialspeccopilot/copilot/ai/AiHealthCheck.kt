package com.yannabadie.spatialspeccopilot.copilot.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The relay sleeps when nobody uses it, and then needs 11.5 s to answer (measured on 25 December 2026 after a calm hour; 0.2 s once awake).
 * The check must outlast this start, and still end before the transport gives up.
 */
internal const val AI_HEALTH_TIMEOUT_MS: Long = 35_000L

private class HealthChecked(val failure: AiFailure?)

/**
 * Single `GET /v1/health` check after consent.
 *
 * [AiRelayTransport.health] returns null when the relay is ready, which would be ambiguous with
 * [withTimeoutOrNull] returning null on timeout. The result is therefore wrapped inside the
 * timeout block, so only a real timeout becomes [AiFailure.ServiceUnreachable]. With a judge
 * code saved, the public daily/total quotas are ignored: judge calls have their own share.
 */
suspend fun runHealthCheck(
    transport: AiRelayTransport,
    judgeCodePresent: Boolean,
    timeoutMs: Long
): AiFailure? {
    val checked: HealthChecked? = withTimeoutOrNull(timeoutMs) {
        val raw = try {
            transport.health()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            AiFailure.ServiceUnreachable
        }
        val failure = when (raw) {
            null -> null
            AiFailure.QuotaDay, AiFailure.QuotaTotal -> if (judgeCodePresent) null else raw
            AiFailure.NoNetwork,
            AiFailure.ServiceUnreachable,
            AiFailure.ServiceUnreachableDate,
            AiFailure.TimedOutServer,
            AiFailure.TimedOutClient,
            AiFailure.InvalidProposal,
            AiFailure.Cancelled,
            AiFailure.BadJudgeCode,
            is AiFailure.RateLimited -> raw
        }
        HealthChecked(failure)
    }
    return if (checked == null) AiFailure.ServiceUnreachable else checked.failure
}
