package com.yannabadie.spatialspeccopilot.copilot.ai

/**
 * Formats the single safe Android log line written for each relay call:
 * `AI_RELAY attempt=3 outcome=OK http=200 ms=16840 request=b1f7c9e2 verdict=VERIFIED`.
 * Never receives or emits the sentence, judge code, JSON body or IP address.
 */
object AiRelayLog {
    private const val MAX_REQUEST_CHARS = 8

    fun outcome(failure: AiFailure): String = when (failure) {
        AiFailure.NoNetwork -> "NO_NETWORK"
        AiFailure.ServiceUnreachable -> "SERVICE_UNREACHABLE"
        AiFailure.ServiceUnreachableDate -> "SERVICE_UNREACHABLE_DATE"
        AiFailure.QuotaDay -> "QUOTA_DAY"
        AiFailure.QuotaTotal -> "QUOTA_TOTAL"
        AiFailure.TimedOutServer -> "TIMED_OUT_SERVER"
        AiFailure.TimedOutClient -> "TIMED_OUT_CLIENT"
        AiFailure.InvalidProposal -> "INVALID_PROPOSAL"
        AiFailure.Cancelled -> "CANCELLED"
        is AiFailure.RateLimited -> "RATE_LIMITED"
        AiFailure.BadJudgeCode -> "BAD_JUDGE_CODE"
    }

    fun line(
        attempt: Int,
        outcome: String,
        http: Int?,
        elapsedMs: Long,
        requestId: String?,
        verdict: String?
    ): String {
        val safeOutcome = safeToken(outcome, 32).ifEmpty { "UNKNOWN" }
        val safeRequest = safeRequestId(requestId)
        val safeVerdict = safeToken(verdict, 24).ifEmpty { "none" }
        return "AI_RELAY attempt=${attempt.coerceAtLeast(0)} outcome=$safeOutcome " +
            "http=${(http ?: 0).coerceAtLeast(0)} ms=${elapsedMs.coerceAtLeast(0L)} " +
            "request=$safeRequest verdict=$safeVerdict"
    }

    private fun safeToken(value: String?, maxLength: Int): String {
        val text = value.orEmpty()
        if (text.isEmpty() || text.length > maxLength) return ""
        if (!text.all { it.isLetterOrDigit() || it == '_' || it == '-' }) return ""
        return text
    }

    private fun safeRequestId(value: String?): String {
        val text = value.orEmpty()
        if (text.isEmpty()) return "none"
        val prefix = if (text.length > MAX_REQUEST_CHARS) text.take(MAX_REQUEST_CHARS) else text
        if (!prefix.all { it.isLetterOrDigit() || it == '_' || it == '-' }) return "none"
        return prefix
    }
}
