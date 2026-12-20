// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import helium314.keyboard.latin.R

fun AiException.userMessage(context: Context): String = when (this) {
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
    is AiException.Unexpected -> context.getString(R.string.ai_error_unexpected)
}
