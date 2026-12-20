// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

/**
 * Glues the pieces of one long recording together. The system recognizer stops at every pause;
 * the keyboard restarts it until the user finishes or stays silent for [silenceLimitMs].
 */
/**
 * How long the recording waits in silence before it ends by itself.
 * Before the first word it always waits the long limit: a person who tapped the frog and is still thinking
 * must not be cut off. [pauseSeconds] 0 means "only the Done button", which leaves the long limit as a safety net.
 */
fun silenceLimitMs(pauseSeconds: Int, heardSpeech: Boolean): Long =
    if (!heardSpeech || pauseSeconds <= 0) ContinuousTranscript.SILENCE_LIMIT_MS else pauseSeconds * 1000L

class ContinuousTranscript(private val pauseSeconds: Int = 0, now: Long) {
    private val pieces = mutableListOf<String>()
    private var lastSpeechAt = now

    val text: String get() = join(pieces)

    /** What to show while a piece is still being spoken. */
    fun withPartial(partial: String): String = join(pieces + partial)

    fun add(piece: String?, now: Long) {
        val clean = piece?.trim().orEmpty()
        if (clean.isEmpty()) return
        pieces += clean
        lastSpeechAt = now
    }

    fun heardSpeech(now: Long) {
        lastSpeechAt = now
    }

    /** Listen again after a pause, unless the user finished or has been quiet too long. */
    fun shouldContinue(stopping: Boolean, now: Long): Boolean =
        !stopping && now - lastSpeechAt < silenceLimitMs(pauseSeconds, pieces.isNotEmpty())

    private fun join(parts: List<String>) = parts.filter { it.isNotBlank() }.joinToString(" ") { it.trim() }

    companion object {
        const val SILENCE_LIMIT_MS = 30_000L
    }
}
