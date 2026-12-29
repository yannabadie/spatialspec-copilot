package com.yannabadie.spatialspeccopilot.copilot.ai

import android.content.Context

/** On-device storage for the only two values Gemini keeps: consent and the optional judge code. */
object AiPreferences {
    const val FILE_NAME: String = "ai_copilot"
    const val KEY_CONSENT: String = "consent_v1"
    const val KEY_JUDGE_CODE: String = "judge_code"

    fun loadConsent(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CONSENT, false)

    fun saveConsent(context: Context, granted: Boolean) {
        prefs(context).edit().putBoolean(KEY_CONSENT, granted).apply()
    }

    fun loadJudgeCode(context: Context): String? =
        prefs(context).getString(KEY_JUDGE_CODE, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun saveJudgeCode(context: Context, code: String?) {
        val editor = prefs(context).edit()
        val normalized = code?.trim()?.takeIf { it.isNotEmpty() }
        if (normalized == null) {
            editor.remove(KEY_JUDGE_CODE)
        } else {
            editor.putString(KEY_JUDGE_CODE, normalized)
        }
        editor.apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
}
