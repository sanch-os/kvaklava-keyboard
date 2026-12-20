// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Cuts a continuous recording into phrases at the speaker's pauses, so each phrase can be sent for
 * transcription while the recording goes on. Judges loudness alone; fed with 16-bit little-endian mono PCM.
 */
class PhraseSegmenter(
    private val sampleRate: Int,
    private val gapMs: Int = 800,
    private val maxPhraseMs: Int = 25_000,
) {
    enum class Event { NONE, PHRASE_END }

    private var phraseMs = 0.0
    private var gap = 0.0
    private var quiet = 0.0
    // the quietest stretch so far stands for the room's background noise
    private var noiseFloor = Double.MAX_VALUE

    /** Speech was heard in the phrase being collected. */
    var phraseHasSpeech = false
        private set

    /** How long nothing but silence was heard: since the last speech, or since the start. */
    val quietMs: Double get() = quiet

    fun feed(pcm: ByteArray, length: Int): Event {
        val samples = length / 2
        if (samples == 0) return Event.NONE
        var sumOfSquares = 0.0
        for (i in 0 until samples) {
            val sample = (pcm[2 * i].toInt() and 0xff) or (pcm[2 * i + 1].toInt() shl 8)
            sumOfSquares += sample.toDouble() * sample
        }
        val loudness = sqrt(sumOfSquares / samples)
        val durationMs = samples * 1000.0 / sampleRate
        noiseFloor = minOf(noiseFloor, loudness)
        phraseMs += durationMs

        // capped: someone who talks from the very first moment must not be taken for the room's noise
        if (loudness > max(MIN_SPEECH_LOUDNESS, minOf(noiseFloor, MAX_NOISE_FLOOR) * SPEECH_TO_NOISE)) {
            phraseHasSpeech = true
            gap = 0.0
            quiet = 0.0
        } else {
            gap += durationMs
            quiet += durationMs
        }
        return if (phraseHasSpeech && (gap >= gapMs || phraseMs >= maxPhraseMs)) Event.PHRASE_END else Event.NONE
    }

    /** Call after taking a phrase; the noise floor and the quiet time carry over. */
    fun startNextPhrase() {
        phraseMs = 0.0
        gap = 0.0
        phraseHasSpeech = false
    }

    private companion object {
        /** RMS of 16-bit samples; quiet speech close to a phone is several times above this. */
        const val MIN_SPEECH_LOUDNESS = 500.0
        const val SPEECH_TO_NOISE = 3.0
        const val MAX_NOISE_FLOOR = 1000.0
    }
}
