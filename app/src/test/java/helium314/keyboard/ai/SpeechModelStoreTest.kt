// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest

class SpeechModelStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private val files = mapOf(
        "model/encoder.onnx" to "ENCODER".repeat(300), // longer than one tar block
        "model/decoder.onnx" to "DECODER",
        "model/joiner.onnx" to "JOINER",
        "model/tokens.txt" to "a 1",
        "model/test_wavs/0.wav" to "WAV",
    )

    private fun archive(entries: Map<String, String> = files): ByteArray {
        val bytes = ByteArrayOutputStream()
        TarArchiveOutputStream(BZip2CompressorOutputStream(bytes)).use { tar ->
            for ((name, content) in entries) {
                val data = content.toByteArray()
                tar.putArchiveEntry(TarArchiveEntry(name).apply { size = data.size.toLong() })
                tar.write(data)
                tar.closeArchiveEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun model(archive: ByteArray, sha256: String = sha256(archive)) = SpeechModel(
        id = "test", url = "https://example.invalid/model.tar.bz2", sha256 = sha256, archiveBytes = archive.size.toLong(),
        encoder = "encoder.onnx", decoder = "decoder.onnx", joiner = "joiner.onnx", tokens = "tokens.txt", testWav = "0.wav",
    )

    @Test fun `a matching archive is unpacked into the model's folder`() {
        val archive = archive()
        val store = SpeechModelStore(folder.root)
        val model = model(archive)
        assertFalse(store.isInstalled(model))
        var last = 0f
        store.install(model, open = { ByteArrayInputStream(archive) }, onProgress = { last = it })
        assertTrue(store.isInstalled(model))
        assertEquals(1f, last)
        assertEquals("ENCODER".repeat(300), store.dir(model).resolve("encoder.onnx").readText())
        assertEquals("WAV", store.dir(model).resolve("0.wav").readText())
        // nothing is left behind next to the model
        assertEquals(listOf("test"), folder.root.list()!!.toList())
    }

    @Test fun `an archive that differs from the published one is never unpacked`() {
        val archive = archive()
        val store = SpeechModelStore(folder.root)
        val model = model(archive, sha256 = "0".repeat(64))
        assertThrows(ChecksumMismatch::class.java) { store.install(model, open = { ByteArrayInputStream(archive) }) }
        assertFalse(store.isInstalled(model))
        assertTrue(folder.root.list()!!.isEmpty())
    }

    @Test fun `a download larger than the published file is refused`() {
        val archive = archive()
        val model = model(archive).copy(archiveBytes = 10)
        assertThrows(IOException::class.java) { SpeechModelStore(folder.root).install(model, open = { ByteArrayInputStream(archive) }) }
        assertTrue(folder.root.list()!!.isEmpty())
    }

    @Test fun `an archive without one of the files installs nothing`() {
        val archive = archive(files - "model/tokens.txt")
        val store = SpeechModelStore(folder.root)
        assertThrows(IOException::class.java) { store.install(model(archive), open = { ByteArrayInputStream(archive) }) }
        assertFalse(store.isInstalled(model(archive)))
    }

    @Test fun `paths inside the archive cannot place a file outside the folder`() {
        val archive = archive(mapOf("../../evil.txt" to "EVIL", "/abs/tokens.txt" to "ok", "../encoder.onnx" to "E"))
        val target = folder.newFolder("target")
        val written = org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(ByteArrayInputStream(archive)).use {
            extractTar(it, setOf("tokens.txt", "encoder.onnx"), target)
        }
        assertEquals(setOf("tokens.txt", "encoder.onnx"), written)
        assertEquals(setOf("tokens.txt", "encoder.onnx"), target.list()!!.toSet())
        assertEquals(listOf("target"), folder.root.list()!!.toList())
    }

    @Test fun `stopping in the middle leaves nothing behind`() {
        val archive = archive()
        val store = SpeechModelStore(folder.root)
        assertThrows(IOException::class.java) {
            store.install(model(archive), open = { ByteArrayInputStream(archive) }, keepGoing = { false })
        }
        assertTrue(folder.root.list()!!.isEmpty())
    }
}
