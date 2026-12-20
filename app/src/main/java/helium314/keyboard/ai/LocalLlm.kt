// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * A language model that runs on the phone. It is not part of the app: the user downloads the published file,
 * and it is used only if it matches [sha256].
 */
data class LlmModel(val id: String, val url: String, val sha256: String, val bytes: Long)

const val LLM_MODELS_DIR = "llm"

object LlmModels {
    /** Alibaba's Qwen 2.5 1.5B Instruct (Apache-2.0), as converted and published by Google's LiteRT community. */
    val QWEN_1_5B = LlmModel(
        id = "qwen2.5-1.5b-instruct-q8",
        url = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/" +
            "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
        sha256 = "8d867a7c93a6acf2892f08e0174e2f6f351ad256b7e3cfb6d6cd9c89794b42e0",
        bytes = 1_597_913_616,
    )
}

/** Keeps the downloaded language models under [root], one file per model. */
class LlmModelStore(private val root: File) {
    fun file(model: LlmModel) = File(root, "${model.id}.task")
    private fun part(model: LlmModel) = File(root, "${model.id}.part")

    fun isInstalled(model: LlmModel): Boolean = file(model).length() == model.bytes

    /** The share of the file that an interrupted download has left behind, 0..1. */
    fun downloadedShare(model: LlmModel): Float = part(model).length().toFloat() / model.bytes

    fun delete(model: LlmModel) {
        file(model).delete()
        part(model).delete()
    }

    /**
     * Downloads the file, continuing an interrupted download from where it stopped, and puts it into place
     * only if the whole file matches the published checksum. [open] gets the address and the byte to start from
     * and says from which byte the stream it returns really starts.
     */
    @Throws(IOException::class)
    fun install(
        model: LlmModel,
        open: (String, Long) -> Pair<Long, InputStream> = ::openHttpsFrom,
        onProgress: (Float) -> Unit = {},
        keepGoing: () -> Boolean = { true },
    ) {
        root.mkdirs()
        val part = part(model)
        if (part.length() > model.bytes) part.delete()
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1 shl 16)
        var done = 0L
        if (part.length() < model.bytes) {
            val (from, input) = open(model.url, part.length())
            input.use {
                if (from != part.length()) part.delete() // the server started over
                // what is already on disk counts towards the checksum
                if (part.exists()) part.inputStream().use { old ->
                    while (true) {
                        val read = old.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                        done += read
                    }
                }
                java.io.FileOutputStream(part, true).use { output ->
                    while (true) {
                        if (!keepGoing()) throw InterruptedIOException("cancelled")
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (done + read > model.bytes) {
                            part.delete()
                            throw IOException("the download is larger than the published file")
                        }
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        done += read
                        onProgress(done.toFloat() / model.bytes)
                    }
                }
            }
        } else part.inputStream().use { old ->
            while (true) {
                val read = old.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        if (part.length() < model.bytes) throw IOException("the download stopped early") // the part stays for the next try
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != model.sha256) {
            part.delete()
            throw ChecksumMismatch(model.sha256, actual)
        }
        file(model).delete()
        if (!part.renameTo(file(model))) throw IOException("could not move the model into place")
    }
}

/** Only https; asks for the file from byte [from] and reports where the answer really starts. */
private fun openHttpsFrom(address: String, from: Long): Pair<Long, InputStream> {
    require(address.startsWith("https://")) { "models are downloaded over https only" }
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 30_000
    connection.instanceFollowRedirects = true
    if (from > 0) connection.setRequestProperty("Range", "bytes=$from-")
    return when (connection.responseCode) {
        HttpURLConnection.HTTP_PARTIAL -> from to connection.inputStream
        HttpURLConnection.HTTP_OK -> 0L to connection.inputStream
        else -> {
            val code = connection.responseCode
            connection.disconnect()
            throw IOException("the server answered $code")
        }
    }
}

private fun words(text: String): List<String> =
    text.lowercase().replace('ё', 'е').split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

/** True when [b] has exactly the words of [a] in the same order: only punctuation, capitals and spacing may differ. */
fun sameWords(a: String, b: String): Boolean = words(a) == words(b)

/** For each whitespace-separated piece of [answer]: is it one of the words that were said? */
fun wordsKept(said: String, answer: String): List<Pair<String, Boolean>> {
    val known = words(said).toSet()
    return answer.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { piece -> piece to words(piece).all { it in known } }
}

object LocalPunctuation {
    const val SYSTEM = "Ты расставляешь знаки препинания и заглавные буквы в продиктованном тексте. " +
        "Слова не меняй, не добавляй и не убирай. Ответь только исправленным текстом."

    private const val SYSTEM_ANY = "You add punctuation marks and capital letters to dictated text. " +
        "Do not change, add or remove words, and do not translate. Answer with the corrected text only, in the same language."

    /** The Russian instruction is the one tried on the phone, so Cyrillic keeps it; other scripts get the English one. */
    fun systemFor(spoken: String): String = if (spoken.any { it in CYRILLIC }) SYSTEM else SYSTEM_ANY

    /** the Cyrillic block: Russian, Ukrainian, Kazakh and the other alphabets built on it */
    private val CYRILLIC = '\u0400'..'\u04FF'

    /** Longer dictations do not fit into what the small model can read and write at once. */
    const val MAX_CHARS = 600

    /** The request in the form Qwen was trained on. */
    fun prompt(spoken: String) =
        "<|im_start|>system\n${systemFor(spoken)}<|im_end|>\n<|im_start|>user\n$spoken<|im_end|>\n<|im_start|>assistant\n"

    /** What the model wrote, as one line of text. */
    fun clean(answer: String): String = answer.replace("\\n", " ").replace('\n', ' ').replace(Regex(" {2,}"), " ").trim()

    /**
     * [spoken] with punctuation and capitals by [generate]. The small model often changes words, so its answer
     * is taken only when every word is still there; otherwise the text stays exactly as it was said.
     */
    fun punctuate(spoken: String, generate: (String) -> String): String {
        if (spoken.isBlank() || spoken.length > MAX_CHARS || spoken.any { it in ".,!?" }) return spoken
        val answer = try { clean(generate(prompt(spoken))) } catch (e: Throwable) { return spoken }
        return if (sameWords(spoken, answer)) answer else spoken
    }
}

/**
 * The language model engine with a model loaded. Loading takes seconds and more than a gigabyte of memory,
 * so the model is let go soon after it was last used.
 */
object LocalLlm {
    /** The engine is shipped for 64-bit ARM and needs Android 7. */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= 24 && Build.SUPPORTED_ABIS.contains("arm64-v8a")

    private const val KEEP_LOADED_MS = 60_000L
    private const val SPARE_BYTES = 300L shl 20

    /** Free space needed to download [model] and start it for the first time: the file and its prepared copy. */
    fun spaceNeeded(model: LlmModel): Long = model.bytes * 2 + SPARE_BYTES

    /** The prepared copies the engine keeps in the cache folder; they are as large as the model itself. */
    fun deletePrepared(context: Context) {
        context.applicationContext.cacheDir.listFiles { file -> ".xnnpack_cache" in file.name }?.forEach { it.delete() }
    }
    private val main = Handler(Looper.getMainLooper())
    private val letGo = Runnable { release() }
    private var loaded: LlmInference? = null
    private var loadedFrom: String? = null

    /** Blocks for seconds: never call it on the main thread. Throws when the model cannot be loaded. */
    @Synchronized
    fun generate(context: Context, model: File, prompt: String): String {
        main.removeCallbacks(letGo)
        try {
            val llm = loaded?.takeIf { loadedFrom == model.path } ?: run {
                // on its first start the engine writes a prepared copy of the model into the cache folder;
                // with a full disk it does not fail, it stops the whole app, so the space is checked here
                val cache = context.applicationContext.cacheDir
                val prepared = cache.listFiles { file -> file.name.startsWith(model.name + ".xnnpack_cache") }?.any { it.length() > model.length() * 9 / 10 } == true
                if (!prepared && cache.usableSpace < model.length() + SPARE_BYTES) throw IOException("not enough free space")
                loaded?.close()
                loaded = null
                LlmInference.createFromOptions(context.applicationContext, LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(model.path).setMaxTokens(1024).build()).also {
                    loaded = it
                    loadedFrom = model.path
                }
            }
            return llm.generateResponse(prompt)
        } finally {
            main.postDelayed(letGo, KEEP_LOADED_MS)
        }
    }

    @Synchronized
    fun release() {
        main.removeCallbacks(letGo)
        loaded?.close()
        loaded = null
        loadedFrom = null
    }

    /** Left out of Android's backup: the name is repeated in res/xml/backup_rules.xml and data_extraction_rules.xml */
    internal const val SETTINGS_FILE = "kva_local_llm"
    private const val PUNCTUATE = "punctuate_after_hold"

    /** Whether dictation by holding the frog is punctuated by the model on the phone. */
    fun punctuatesAfterHold(context: Context): Boolean =
        context.getSharedPreferences(SETTINGS_FILE, Context.MODE_PRIVATE).getBoolean(PUNCTUATE, true)

    fun setPunctuatesAfterHold(context: Context, on: Boolean) {
        context.getSharedPreferences(SETTINGS_FILE, Context.MODE_PRIVATE).edit().putBoolean(PUNCTUATE, on).apply()
    }
}
