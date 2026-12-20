// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

/** Everything that can go wrong in an AI action, in terms the panel can explain to the user. */
sealed class AiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NoApiKey : AiException("no API key")
    class Network(cause: Throwable) : AiException("network error: ${cause.message}", cause)
    class Timeout : AiException("timeout")
    class Unauthorized : AiException("key rejected")
    class RateLimited : AiException("rate limited")
    class Server(val code: Int, val detail: String) : AiException("server error $code: $detail")
    class BadResponse(val detail: String) : AiException("unexpected response: $detail")
    class TextTooLong : AiException("text too long")
    class NothingToEdit : AiException("nothing to edit")
    class EditorChanged : AiException("text changed while waiting")
    class NoSpeech : AiException("no speech recognized")
    /** the address chosen for voice has no transcription endpoint (Anthropic, OpenRouter, ...) */
    class NoTranscription : AiException("this provider does not transcribe speech")
    /** recognition on the phone is chosen, but its model has not been downloaded */
    class NoSpeechModel : AiException("the speech model is not downloaded")
    class Speech(val detail: String) : AiException("speech recognition failed: $detail")
    class MicPermission : AiException("microphone permission missing")
    /** Something nobody foresaw. Only its kind is kept in the text: the message may quote an address or the user's words. */
    class Unexpected(cause: Throwable) : AiException("unexpected ${cause.javaClass.simpleName}", cause)
}

/**
 * Whatever went wrong, as an error that can be shown. A keyboard that closes itself is far worse than a line
 * of text, so nothing unforeseen is let through. A cancelled coroutine is not an error and goes on its way.
 */
fun Throwable.asAiException(): AiException = when (this) {
    is kotlinx.coroutines.CancellationException -> throw this
    is AiException -> this
    else -> AiException.Unexpected(this)
}
