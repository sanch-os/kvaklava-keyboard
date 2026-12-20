// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * A speech model that runs on the phone. It is not part of the app: the user downloads the archive of the
 * official release, and it is used only if it matches [sha256], the checksum published with that release.
 */
data class SpeechModel(
    val id: String,
    val url: String,
    val sha256: String,
    val archiveBytes: Long,
    val encoder: String,
    val decoder: String,
    val joiner: String,
    val tokens: String,
    /** a short recording that comes with the model: lets the settings show that the model really works */
    val testWav: String,
    /** the languages it understands, as two-letter codes */
    val languages: List<String> = emptyList(),
    /** words appear while the user speaks, not only after the recording */
    val live: Boolean = true,
) {
    /** The only files taken out of the archive; everything else in it is ignored. */
    val files: List<String> get() = listOf(encoder, decoder, joiner, tokens, testWav)
}

/** Folder under the app's files where downloaded speech models live. */
const val SPEECH_MODELS_DIR = "speech"

object SpeechModels {
    /** Alpha Cephei's small streaming Russian model (Vosk), as published in the sherpa-onnx releases. */
    val RUSSIAN_SMALL = SpeechModel(
        id = "ru-small-vosk-2025-08-16",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/" +
            "sherpa-onnx-streaming-zipformer-small-ru-vosk-int8-2025-08-16.tar.bz2",
        sha256 = "6ba68a01ff3c5445aaf2d61e9b97b026f1149dcc9049d11af3f44f55176341d8",
        archiveBytes = 24_110_855,
        encoder = "encoder.int8.onnx",
        decoder = "decoder.onnx",
        joiner = "joiner.int8.onnx",
        tokens = "tokens.txt",
        testWav = "0.wav",
        languages = listOf("ru"),
    )

    /** Banafo's streaming English model (Kroko), as published in the sherpa-onnx releases. */
    val ENGLISH = SpeechModel(
        id = "en-kroko-2025-08-06",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/" +
            "sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06.tar.bz2",
        sha256 = "c8676e5ff9ac2a85296e53ee0fd4d5fb1db6770e7a7647166eeafe349ade6834",
        archiveBytes = 57_267_600,
        encoder = "encoder.onnx",
        decoder = "decoder.onnx",
        joiner = "joiner.onnx",
        tokens = "tokens.txt",
        testWav = "0.wav",
        languages = listOf("en"),
    )

    /** Every model the app can download. */
    val all = listOf(RUSSIAN_SMALL, ENGLISH)

    /**
     * The model to record with while the keyboard is in [language]: an installed one that understands it,
     * else any installed one (the user may speak another language than the layout), else none.
     */
    fun forLanguage(language: String, isInstalled: (SpeechModel) -> Boolean, models: List<SpeechModel> = all): SpeechModel? {
        val installed = models.filter(isInstalled)
        return installed.firstOrNull { language in it.languages } ?: installed.firstOrNull()
    }
}

/** A model worth having and the keyboard languages it is suggested for. */
data class SpeechPick(val model: SpeechModel, val languages: List<String>)

/** [picks] cover as many keyboard languages as possible with as few downloads as possible; [uncovered] have no model. */
data class SpeechAdvice(val picks: List<SpeechPick>, val uncovered: List<String>)

/**
 * Chooses models for the languages of the keyboard. A model that understands several of them is taken once
 * instead of one model per language; among equals the model with live text wins, then the smaller download.
 */
fun adviseSpeechModels(languages: List<String>, models: List<SpeechModel>): SpeechAdvice {
    val left = languages.distinct().toMutableList()
    val picks = mutableListOf<SpeechPick>()
    while (left.isNotEmpty()) {
        val best = models
            .filter { model -> picks.none { it.model == model } }
            .maxWithOrNull(compareBy<SpeechModel> { model -> left.count { it in model.languages } }
                .thenBy { it.live }
                .thenByDescending { it.archiveBytes })
            ?: break
        val covered = left.filter { it in best.languages }
        if (covered.isEmpty()) break
        picks += SpeechPick(best, covered)
        left -= covered
    }
    return SpeechAdvice(picks, left)
}

/** The downloaded file is not the one that was published: it is thrown away, never unpacked. */
class ChecksumMismatch(expected: String, actual: String) : IOException("checksum mismatch: expected $expected, got $actual")

/** Keeps downloaded speech models under [root], one folder per model. */
class SpeechModelStore(private val root: File) {
    fun dir(model: SpeechModel) = File(root, model.id)

    fun isInstalled(model: SpeechModel): Boolean = model.files.all { File(dir(model), it).length() > 0 }

    fun delete(model: SpeechModel) {
        dir(model).deleteRecursively()
    }

    /**
     * Downloads the archive, checks it against the published checksum and only then unpacks it.
     * [onProgress] gets 0..1; [keepGoing] turning false stops the work and leaves nothing behind.
     */
    @Throws(IOException::class)
    fun install(
        model: SpeechModel,
        open: (String) -> InputStream = ::openHttps,
        onProgress: (Float) -> Unit = {},
        keepGoing: () -> Boolean = { true },
    ) {
        root.mkdirs()
        val archive = File(root, "${model.id}.part")
        val unpacked = File(root, "${model.id}.tmp")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            open(model.url).use { input ->
                archive.outputStream().use { output ->
                    val buffer = ByteArray(1 shl 16)
                    var done = 0L
                    while (true) {
                        if (!keepGoing()) throw InterruptedIOException("cancelled")
                        val read = input.read(buffer)
                        if (read < 0) break
                        // a server that sends more than the published size is not sending the published file
                        if (done + read > model.archiveBytes) throw IOException("the download is larger than the published file")
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        done += read
                        onProgress(DOWNLOAD_SHARE * done / model.archiveBytes)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != model.sha256) throw ChecksumMismatch(model.sha256, actual)

            unpacked.deleteRecursively()
            unpacked.mkdirs()
            val written = BZip2CompressorInputStream(BufferedInputStream(archive.inputStream())).use {
                extractTar(it, model.files.toSet(), unpacked, keepGoing)
            }
            if (!written.containsAll(model.files)) throw IOException("the archive lacks ${model.files - written}")
            onProgress(1f)
            dir(model).deleteRecursively()
            if (!unpacked.renameTo(dir(model))) throw IOException("could not move the model into place")
        } finally {
            archive.delete()
            unpacked.deleteRecursively()
        }
    }

    private companion object {
        const val DOWNLOAD_SHARE = 0.9f // the rest of the progress bar is unpacking
    }
}

/**
 * Takes the [wanted] files out of a tar stream and writes them straight into [target] under their own bare names.
 * Paths inside the archive are never used to build a file name, so nothing in an archive can make a file
 * appear outside [target]; links, folders and unknown entries are skipped. Returns the names written.
 */
@Throws(IOException::class)
internal fun extractTar(
    tar: InputStream,
    wanted: Set<String>,
    target: File,
    keepGoing: () -> Boolean = { true },
    maxFileBytes: Long = 512L shl 20,
): Set<String> {
    val header = ByteArray(TAR_BLOCK)
    val buffer = ByteArray(1 shl 16)
    val written = mutableSetOf<String>()
    while (readFully(tar, header)) {
        if (header.all { it == 0.toByte() }) break // the end marker
        val name = header.decodeToString(0, 100).substringBefore('\u0000')
        val size = header.decodeToString(124, 136).trim('\u0000', ' ').ifEmpty { "0" }.toLongOrNull(8)
            ?: throw IOException("unreadable size in the archive")
        val isPlainFile = header[156] == '0'.code.toByte() || header[156] == 0.toByte()
        val bareName = name.substringAfterLast('/')
        val output = if (isPlainFile && bareName in wanted && bareName !in written) {
            if (size > maxFileBytes) throw IOException("$bareName is larger than a speech model can be")
            written += bareName
            File(target, bareName).outputStream()
        } else null
        output.use {
            var left = size
            while (left > 0) {
                if (!keepGoing()) throw InterruptedIOException("cancelled")
                val read = tar.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                if (read < 0) throw IOException("the archive ends in the middle of a file")
                output?.write(buffer, 0, read)
                left -= read
            }
        }
        // every entry is padded to a whole block
        val padding = ((TAR_BLOCK - size % TAR_BLOCK) % TAR_BLOCK).toInt()
        if (padding > 0 && !readFully(tar, ByteArray(padding))) break
    }
    return written
}

private const val TAR_BLOCK = 512

/** False at a clean end of the stream; an end in the middle of [into] is an error. */
private fun readFully(input: InputStream, into: ByteArray): Boolean {
    var done = 0
    while (done < into.size) {
        val read = input.read(into, done, into.size - done)
        if (read < 0) {
            if (done == 0) return false
            throw IOException("the archive is cut short")
        }
        done += read
    }
    return true
}

/** Only https, and only an answer that is the file itself. */
private fun openHttps(address: String): InputStream {
    require(address.startsWith("https://")) { "speech models are downloaded over https only" }
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 30_000
    connection.instanceFollowRedirects = true
    if (connection.responseCode != HttpURLConnection.HTTP_OK) {
        connection.disconnect()
        throw IOException("the server answered ${connection.responseCode}")
    }
    return connection.inputStream
}
