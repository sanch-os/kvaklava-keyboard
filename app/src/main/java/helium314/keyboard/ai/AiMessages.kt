// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import helium314.keyboard.latin.R

/** [now]: seconds; only the subscription's "croaks come back in N h" needs it. */
fun AiException.userMessage(context: Context, now: Long = System.currentTimeMillis() / 1000): String = when (this) {
    is AiException.NoApiKey -> context.getString(R.string.ai_error_no_key)
    is AiException.Network -> context.getString(R.string.ai_error_network)
    is AiException.Timeout -> context.getString(R.string.ai_error_timeout)
    is AiException.Unauthorized -> context.getString(R.string.ai_error_unauthorized)
    is AiException.RateLimited -> context.getString(R.string.ai_error_rate_limited)
    is AiException.Server -> context.getString(R.string.ai_error_server, code, detail)
    is AiException.BadResponse -> context.getString(R.string.ai_error_bad_response)
    is AiException.TextTooLong -> context.getString(R.string.ai_error_too_long)
    is AiException.NothingToEdit -> context.getString(R.string.ai_error_nothing)
    is AiException.EditorChanged -> context.getString(R.string.ai_error_changed)
    is AiException.NoTranscription -> context.getString(R.string.ai_error_no_transcription)
    is AiException.NoSpeechModel -> context.getString(R.string.ai_error_no_speech_model)
    is AiException.NoSpeech -> context.getString(R.string.ai_error_no_speech)
    is AiException.Speech -> context.getString(R.string.ai_error_speech, detail)
    is AiException.MicPermission -> context.getString(R.string.ai_error_mic)
    is AiException.NoWidget -> context.getString(R.string.widgets_none_to_change)
    is AiException.NoOlderWidget -> context.getString(R.string.widgets_no_older)
    is AiException.WidgetCannot -> words
    is AiException.NoPictures -> context.getString(R.string.widgets_no_pictures)
    is AiException.NeedsPlan -> context.getString(if (usedUp) R.string.widgets_plan_used_up else R.string.widgets_plan_needed)
    is AiException.Subscription -> when (problem) {
        KvaProblem.ENDED -> context.getString(R.string.kva_error_ended)
        // a refusal that did not say the hour: the count starts again at the next midnight UTC
        KvaProblem.KVA_OUT -> context.getString(R.string.kva_error_out, hoursUntil(resetAt.takeIf { it > 0 } ?: Kva(0, 0, 0).at(now).reset, now))
        KvaProblem.DEVICE_OFF -> context.getString(R.string.kva_error_device_off)
        KvaProblem.NO_SUCH_CODE -> context.getString(R.string.kva_error_no_code)
        KvaProblem.DEVICE_LIMIT -> context.getString(R.string.kva_error_limit)
        KvaProblem.TOO_LONG -> context.getString(R.string.kva_error_too_long)
        KvaProblem.UPDATE -> context.getString(R.string.kva_error_update)
        KvaProblem.FAIR_USE -> context.getString(R.string.kva_error_fair_use)
        KvaProblem.TOO_OFTEN -> context.getString(R.string.kva_error_too_often)
        KvaProblem.PAUSED -> context.getString(R.string.kva_error_paused)
        KvaProblem.MODEL_DOWN -> context.getString(R.string.kva_error_model_down)
    }
    is AiException.Unexpected -> context.getString(R.string.ai_error_unexpected)
}
