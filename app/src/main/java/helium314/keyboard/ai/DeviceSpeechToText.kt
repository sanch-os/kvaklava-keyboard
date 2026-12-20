// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.WaveReader
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The speech engine with a model loaded. Loading takes about a second and tens of megabytes, so the engine
 * is kept between recordings and let go once nobody has used it for a while.
 */
object DeviceRecognizer {
    /** The engine is shipped for 64-bit ARM only. */
    val isSupported: Boolean get() = Build.SUPPORTED_ABIS.contains("arm64-v8a")

    private const val KEEP_LOADED_MS = 120_000L
    private val main = Handler(Looper.getMainLooper())
    private val letGo = Runnable { release() }
    private var loadedFrom: String? = null
    private var recognizer: OnlineRecognizer? = null
    private var users = 0

    /** Pair every call with [done]. Throws when the engine or the model cannot be loaded. */
    @Synchronized
    fun acquire(dir: File, model: SpeechModel): OnlineRecognizer {
        main.removeCallbacks(letGo)
        val loaded = recognizer
        if (loaded != null && loadedFrom == dir.path) {
            users++
            return loaded
        }
        loaded?.release()
        recognizer = null
        val config = OnlineRecognizerConfig().apply {
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80)
            modelConfig = OnlineModelConfig().apply {
                transducer = OnlineTransducerModelConfig().apply {
                    encoder = File(dir, model.encoder).path
                    decoder = File(dir, model.decoder).path
                    joiner = File(dir, model.joiner).path
                }
                tokens = File(dir, model.tokens).path
                numThreads = 2
            }
            enableEndpoint = true
        }
        // no asset manager: the model lies in the app's own files, not inside the APK
        return OnlineRecognizer(null, config).also {
            recognizer = it
            loadedFrom = dir.path
            users++
        }
    }

    @Synchronized
    fun done() {
        users = maxOf(0, users - 1)
        if (users == 0) main.postDelayed(letGo, KEEP_LOADED_MS)
    }

    /** Frees the memory unless a recording is using the engine right now. */
    @Synchronized
    fun release() {
        main.removeCallbacks(letGo)
        if (users > 0) return
        recognizer?.release()
        recognizer = null
        loadedFrom = null
    }

    /** Recognizes a WAV file: the settings use it on the model's own sample to show that everything works. */
    fun transcribeWav(dir: File, model: SpeechModel, wav: File): String {
        val recognizer = acquire(dir, model)
        try {
            val wave = WaveReader.readWave(wav.path)
            val stream = recognizer.createStream()
            try {
                stream.acceptWaveform(wave.samples, wave.sampleRate)
                return finish(recognizer, stream, wave.sampleRate)
            } finally {
                stream.release()
            }
        } finally {
            done()
        }
    }

    /**
     * Feeds a little silence so the last word comes out, then reads what is left. The silence must have the
     * rate of the sound before it: the engine stops the whole app when the rate changes within one stream.
     */
    internal fun finish(recognizer: OnlineRecognizer, stream: OnlineStream, sampleRate: Int = SAMPLE_RATE): String {
        stream.acceptWaveform(FloatArray(sampleRate / 2), sampleRate)
        stream.inputFinished()
        while (recognizer.isReady(stream)) recognizer.decode(stream)
        return recognizer.getResult(stream).text.trim()
    }

    const val SAMPLE_RATE = 16_000
}

/**
 * Speech recognition on the phone itself: nothing is sent anywhere and no network is needed.
 * Text appears while the user speaks; the recording ends by the button or after the chosen pause.
 */
class DeviceSpeechToText(
    private val modelDir: File,
    private val model: SpeechModel,
    private val pauseSeconds: Int = 0,
) : SpeechToText {
    private val recording = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())

    @SuppressLint("MissingPermission") // the controller checks the permission before starting
    override fun start(languageTag: String?, listener: SpeechToText.Listener) {
        if (!DeviceRecognizer.isSupported) {
            listener.onError(AiException.Speech("recognition on the phone needs a 64-bit ARM processor"))
            return
        }
        val rate = DeviceRecognizer.SAMPLE_RATE
        val minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // room for the seconds the model takes to load: the first words are spoken during them
        val recorder = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum * 2, rate * 2 * LOAD_ROOM_SECONDS))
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
        recorder.startRecording()
        Thread({ run(recorder, listener) }, "kva-device-speech").start()
    }

    private fun run(recorder: AudioRecord, listener: SpeechToText.Listener) {
        var text = ""
        var failure: AiException? = null
        try {
            val recognizer = DeviceRecognizer.acquire(modelDir, model)
            try {
                val stream = recognizer.createStream()
                try {
                    text = listen(recorder, recognizer, stream, listener)
                } finally {
                    stream.release()
                }
            } finally {
                DeviceRecognizer.done()
            }
        } catch (e: Throwable) { // also a missing native library or a broken model file
            failure = AiException.Speech("recognition on the phone failed: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            try { recorder.stop() } catch (e: IllegalStateException) { /* was never recording */ }
            recorder.release()
            recording.set(false)
        }
        main.post {
            if (cancelled.get()) return@post
            when {
                failure != null -> listener.onError(failure)
                text.isBlank() -> listener.onError(AiException.NoSpeech())
                else -> listener.onFinal(text)
            }
        }
    }

    private fun listen(recorder: AudioRecord, recognizer: OnlineRecognizer, stream: OnlineStream, listener: SpeechToText.Listener): String {
        val buffer = ShortArray(DeviceRecognizer.SAMPLE_RATE / 10) // a tenth of a second
        val finished = StringBuilder() // the sentences the engine has closed
        var shown = ""
        var lastChangeAt = SystemClock.elapsedRealtime()
        val startedAt = lastChangeAt
        while (recording.get() && !cancelled.get()) {
            val read = recorder.read(buffer, 0, buffer.size)
            if (read <= 0) break
            val level = loudnessOf(buffer, read)
            main.post { if (!cancelled.get() && recording.get()) listener.onLevel(level) }
            stream.acceptWaveform(FloatArray(read) { buffer[it] / 32768f }, DeviceRecognizer.SAMPLE_RATE)
            while (recognizer.isReady(stream)) recognizer.decode(stream)
            val sentence = recognizer.getResult(stream).text.trim()
            val now = SystemClock.elapsedRealtime()
            val all = joined(finished, sentence)
            if (all != shown) {
                shown = all
                lastChangeAt = now
                main.post { if (!cancelled.get() && recording.get()) listener.onPartial(all) }
            }
            // a pause closes the sentence; the engine starts the next one from a clean state
            if (recognizer.isEndpoint(stream)) {
                if (sentence.isNotEmpty()) finished.append(if (finished.isEmpty()) "" else " ").append(sentence)
                recognizer.reset(stream)
            }
            // new words stopped coming: the same rule as for the other ways of recognizing
            if (now - lastChangeAt >= silenceLimitMs(pauseSeconds, shown.isNotEmpty())) break
            if (now - startedAt >= MAX_RECORDING_MS) break
        }
        if (cancelled.get()) return ""
        return joined(finished, DeviceRecognizer.finish(recognizer, stream))
    }

    private fun joined(finished: CharSequence, sentence: String): String = when {
        sentence.isEmpty() -> finished.toString()
        finished.isEmpty() -> sentence
        else -> "$finished $sentence"
    }

    override fun stop() {
        recording.set(false)
    }

    override fun cancel() {
        cancelled.set(true)
        recording.set(false)
    }

    private companion object {
        const val LOAD_ROOM_SECONDS = 4
        const val MAX_RECORDING_MS = 600_000L // ten minutes, as with the provider's recognition
    }
}
