// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * "No such address" from the transcription endpoint means the provider does not transcribe at all (Anthropic,
 * Gemini): say that in words instead of "404". A 404 that talks about the model is a wrong model name at a
 * provider that does transcribe, and is passed on as it is.
 */
fun asTranscriptionError(e: AiException): AiException = when {
    e !is AiException.Server -> e
    e.code == 405 -> AiException.NoTranscription()
    e.code == 404 && !e.detail.contains("model", ignoreCase = true) -> AiException.NoTranscription()
    else -> e
}

/** Fails at once: for a setup that is known not to work, so nobody speaks for a minute into nothing. */
class FailingSpeechToText(private val error: AiException) : SpeechToText {
    override fun start(languageTag: String?, listener: SpeechToText.Listener) = listener.onError(error)
    override fun stop() = Unit
    override fun cancel() = Unit
}

/**
 * How loud a piece of 16-bit sound is, from 0 (silence) to 1 (loud speech):
 * -50 dB and quieter is 0, -10 dB and louder is 1.
 */
fun loudness(sumOfSquares: Double, samples: Int): Float {
    if (samples <= 0 || sumOfSquares <= 0.0) return 0f
    val rms = kotlin.math.sqrt(sumOfSquares / samples) / 32768.0
    return ((20 * kotlin.math.log10(rms) + 50) / 40).toFloat().coerceIn(0f, 1f)
}

fun loudnessOf(samples: ShortArray, length: Int): Float {
    var sum = 0.0
    for (i in 0 until length) sum += samples[i].toDouble() * samples[i]
    return loudness(sum, length)
}

/** The same for little-endian bytes, as the recorder gives them. */
fun loudnessOfPcm16(bytes: ByteArray, length: Int): Float {
    var sum = 0.0
    val count = length / 2
    for (i in 0 until count) {
        val sample = (bytes[2 * i].toInt() and 0xFF) or (bytes[2 * i + 1].toInt() shl 8)
        sum += sample.toDouble() * sample
    }
    return loudness(sum, count)
}

/** One utterance: start, then either the recognizer or [stop] ends it. Callbacks arrive on the main thread. */
interface SpeechToText {
    interface Listener {
        fun onPartial(text: String)
        /** recording is over, the final text is still being worked out */
        fun onProcessing()
        fun onFinal(text: String)
        fun onError(error: AiException)
        /** how loud the sound is right now, 0..1; only for showing it, may never be called */
        fun onLevel(level: Float) = Unit
    }

    fun start(languageTag: String?, listener: Listener)
    fun stop()
    fun cancel()
}

/**
 * Uses the recognition service installed on the device (usually Google's): free, shows text while speaking.
 * That service ends at every pause, so it is started again and the pieces glued until the user finishes
 * or stays quiet for [ContinuousTranscript.SILENCE_LIMIT_MS]. One recognizer is kept for the whole recording:
 * making a new one at every pause is slow and makes the service answer "busy" or "client error".
 */
class SystemSpeechToText(
    private val context: Context,
    private val pauseSeconds: Int = 0,
    private val quietRestarts: Boolean = false,
) : SpeechToText {
    private var recognizer: SpeechRecognizer? = null
    private var listener: SpeechToText.Listener? = null
    private var languageTag: String? = null
    private var transcript = ContinuousTranscript(now = 0)
    private var stopping = false
    private var firstReady = true
    /** failed starts in a row; any recognized word resets it */
    private var retries = 0
    private val main = Handler(Looper.getMainLooper())
    private val now get() = SystemClock.elapsedRealtime()

    override fun start(languageTag: String?, listener: SpeechToText.Listener) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onError(AiException.Speech("no speech recognition service on this device"))
            return
        }
        this.listener = listener
        this.languageTag = languageTag
        transcript = ContinuousTranscript(pauseSeconds, now = now)
        stopping = false
        retries = 0
        firstReady = true
        RecognizerBeeps.restore(context) // a mute left over from a recording that was killed
        listenOnce()
    }

    private fun listenOnce() {
        if (listener == null) return
        val recognizer = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(callbacks)
            this.recognizer = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // a hint only: many recognition services ignore it, hence the restarts
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
        languageTag?.let { intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        recognizer.startListening(intent)
    }

    private val callbacks = object : RecognitionListener {
        override fun onPartialResults(partialResults: Bundle?) {
            best(partialResults)?.let {
                retries = 0
                listener?.onPartial(transcript.withPartial(it))
            }
        }

        override fun onResults(results: Bundle?) {
            val piece = best(results)
            if (piece != null) retries = 0
            transcript.add(piece, now)
            if (transcript.text.isNotEmpty()) listener?.onPartial(transcript.text)
            continueOrFinish()
        }

        override fun onError(error: Int) {
            when (error) {
                // a pause, not the end: listen on
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> continueOrFinish()
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail(AiException.MicPermission())
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    if (transcript.text.isNotEmpty()) finish()
                    else fail(AiException.Speech("the recognition service needs a network connection"))
                // busy, client and the rest are hiccups of the service: a fresh recognizer usually works,
                // and giving up here is what used to cut the user off mid-sentence
                else -> retryOrGiveUp(error)
            }
        }

        override fun onBeginningOfSpeech() = transcript.heardSpeech(now)
        override fun onEndOfSpeech() = Unit // only a pause: the user decides when the recording is over
        override fun onReadyForSpeech(params: Bundle?) {
            if (firstReady && quietRestarts) RecognizerBeeps.muteAfterFirstBeep(context)
            firstReady = false
        }
        // the service reports roughly -2..10
        override fun onRmsChanged(rmsdB: Float) { listener?.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun retryOrGiveUp(error: Int) {
        release()
        when {
            stopping -> finish()
            retries++ < MAX_RETRIES -> main.postDelayed({ continueOrFinish() }, RETRY_DELAY_MS)
            transcript.text.isNotEmpty() -> finish()
            else -> fail(AiException.Speech("recognizer error $error"))
        }
    }

    private fun continueOrFinish() {
        if (transcript.shouldContinue(stopping, now)) listenOnce() else finish()
    }

    private fun finish() {
        val listener = listener ?: return
        this.listener = null
        release()
        val text = transcript.text
        if (text.isBlank()) listener.onError(AiException.NoSpeech()) else listener.onFinal(text)
    }

    private fun fail(error: AiException) {
        val listener = listener ?: return
        this.listener = null
        release()
        listener.onError(error)
    }

    override fun stop() {
        if (stopping) return
        stopping = true
        listener?.onProcessing()
        // the last piece arrives in onResults; with no recognizer running there is nothing to wait for
        recognizer?.stopListening() ?: finish()
    }

    override fun cancel() {
        listener = null
        main.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        release()
    }

    private fun release() {
        recognizer?.destroy()
        recognizer = null
        // every way a recording ends comes through here once no listener is left
        if (listener == null && quietRestarts) RecognizerBeeps.restoreAfterLastBeep(context)
    }

    private fun best(results: Bundle?): String? =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    private companion object {
        const val MAX_RETRIES = 5
        const val RETRY_DELAY_MS = 250L
    }
}

/**
 * Records without a break and sends the audio to the provider's transcription endpoint (Whisper and
 * compatible models) phrase by phrase: each pause closes a phrase, which is transcribed while the
 * recording goes on. So text appears during speech and only the last phrase is left to wait for.
 */
class ApiSpeechToText(
    private val backend: AiBackend,
    private val model: String,
    private val scope: CoroutineScope,
    private val pauseSeconds: Int = 0,
) : SpeechToText {
    private val recording = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private var job: Job? = null

    @SuppressLint("MissingPermission") // the controller checks the permission before starting
    override fun start(languageTag: String?, listener: SpeechToText.Listener) {
        val bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize * 2)
                .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: SecurityException) {
            null
        }
        if (recorder == null) {
            listener.onError(AiException.Speech("the microphone is not available"))
            return
        }
        recording.set(true)
        cancelled.set(false)
        val phrases = Channel<ByteArray>(Channel.UNLIMITED)
        job = scope.launch { transcribeAll(phrases, languageTag?.substringBefore('-'), listener) }
        Thread { record(recorder, bufferSize, phrases, listener) }.start()
    }

    private fun record(recorder: AudioRecord, bufferSize: Int, phrases: Channel<ByteArray>, listener: SpeechToText.Listener) {
        val phrase = ByteArrayOutputStream()
        val buffer = ByteArray(bufferSize)
        val segmenter = PhraseSegmenter(SAMPLE_RATE)
        var total = 0L
        var heardSpeech = false
        try {
            recorder.startRecording()
            // the user, or a pause as long as the settings allow, ends the recording
            while (recording.get() && total < MAX_BYTES && segmenter.quietMs < silenceLimitMs(pauseSeconds, heardSpeech)) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) break
                val level = loudnessOfPcm16(buffer, read)
                main.post { if (!cancelled.get() && recording.get()) listener.onLevel(level) }
                total += read
                phrase.write(buffer, 0, read)
                if (segmenter.phraseHasSpeech) heardSpeech = true
                if (segmenter.feed(buffer, read) == PhraseSegmenter.Event.PHRASE_END) {
                    phrases.trySend(phrase.toByteArray())
                    phrase.reset()
                    segmenter.startNextPhrase()
                } else if (!segmenter.phraseHasSpeech && total > MAX_QUIET_SEND_BYTES && phrase.size() > PRE_ROLL_BYTES * 2) {
                    // silence before a phrase: keep only its tail, so the first sound of the next word is not clipped
                    val all = phrase.toByteArray()
                    phrase.reset()
                    phrase.write(all, all.size - PRE_ROLL_BYTES, PRE_ROLL_BYTES)
                }
            }
        } finally {
            recording.set(false)
            recorder.release()
        }
        // a tap on "finish" sends what was said last even if it was quiet
        if (segmenter.phraseHasSpeech || (total < MAX_QUIET_SEND_BYTES && phrase.size() >= MIN_BYTES)) phrases.trySend(phrase.toByteArray())
        phrases.close()
        if (!cancelled.get()) main.post { if (!cancelled.get()) listener.onProcessing() }
    }

    private suspend fun transcribeAll(phrases: Channel<ByteArray>, language: String?, listener: SpeechToText.Listener) {
        val text = StringBuilder()
        var failure: AiException? = null
        for (pcm in phrases) {
            if (pcm.size < MIN_BYTES) continue
            try {
                val piece = transcribeWithRetry(WavEncoder.encode(pcm, SAMPLE_RATE), language).trim()
                if (piece.isEmpty()) continue
                if (text.isNotEmpty()) text.append(' ')
                text.append(piece)
                listener.onPartial(text.toString())
            } catch (e: AiException) {
                val error = asTranscriptionError(e)
                failure = failure ?: error
                if (endsRecognition(error)) break
            }
        }
        if (cancelled.get()) return
        recording.set(false)
        val error = failure
        when {
            // some phrases may be missing after a failure, but what was recognized is not thrown away
            text.isNotEmpty() -> listener.onFinal(text.toString())
            error != null -> listener.onError(error)
            else -> listener.onError(AiException.NoSpeech())
        }
    }

    private suspend fun transcribeWithRetry(wav: ByteArray, language: String?): String = try {
        backend.transcribe(model, wav, language)
    } catch (e: AiException.Network) {
        delay(RETRY_DELAY_MS)
        backend.transcribe(model, wav, language)
    } catch (e: AiException.Timeout) {
        delay(RETRY_DELAY_MS)
        backend.transcribe(model, wav, language)
    }

    override fun stop() {
        recording.set(false)
    }

    override fun cancel() {
        cancelled.set(true)
        recording.set(false)
        job?.cancel()
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val BYTES_PER_SECOND = SAMPLE_RATE * 2
        const val MAX_BYTES = BYTES_PER_SECOND * 600L // ten minutes
        const val MIN_BYTES = BYTES_PER_SECOND / 4 // a quarter of a second
        const val PRE_ROLL_BYTES = BYTES_PER_SECOND * 4 / 10 // 400 ms
        /** a very short, quiet recording is still sent once: the loudness test may be wrong about a whisper */
        const val MAX_QUIET_SEND_BYTES = BYTES_PER_SECOND * 5L
        const val RETRY_DELAY_MS = 500L
    }
}

/** Says [words] as if they were heard. For tests on an emulator, which has no voice; used in debug builds only. */
class ScriptedSpeechToText(private val words: String) : SpeechToText {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var listener: SpeechToText.Listener? = null

    override fun start(languageTag: String?, listener: SpeechToText.Listener) {
        this.listener = listener
        handler.postDelayed({ this.listener?.onPartial(words) }, 600)
        handler.postDelayed({ stop() }, 1500)
    }

    override fun stop() {
        handler.removeCallbacksAndMessages(null)
        listener?.onFinal(words)
        listener = null
    }

    override fun cancel() {
        handler.removeCallbacksAndMessages(null)
        listener = null
    }

    companion object { const val FILE = "test_speech.txt" }
}

/**
 * True when the next phrase would fail the same way, so sending it is pointless: a rejected key, a missing
 * address, any refusal of the subscription's server. A lost connection may be back for the next phrase.
 */
internal fun endsRecognition(error: AiException): Boolean =
    error is AiException.Unauthorized || error is AiException.NoApiKey || error is AiException.NoTranscription ||
        error is AiException.Subscription
