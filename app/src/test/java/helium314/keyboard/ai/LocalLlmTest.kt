// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

class LocalLlmTest {
    @get:Rule val folder = TemporaryFolder()

    private val bytes = ByteArray(200_000) { (it * 31 % 251).toByte() }
    private fun sha(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    private val model = LlmModel("m", "https://example.org/m", sha(bytes), bytes.size.toLong())

    /** A server that honours the start byte and can break the connection after [failAfter] bytes. */
    private fun server(data: ByteArray = bytes, failAfter: Int = Int.MAX_VALUE, asked: MutableList<Long> = mutableListOf()) =
        { _: String, from: Long ->
            asked += from
            val rest = ByteArrayInputStream(data, from.toInt(), data.size - from.toInt())
            from to object : InputStream() {
                var sent = 0
                override fun read(): Int = throw UnsupportedOperationException()
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (sent >= failAfter) throw IOException("connection lost")
                    return rest.read(b, off, minOf(len, 4096)).also { if (it > 0) sent += it }
                }
            } as InputStream
        }

    @Test fun `a good download is put into place`() {
        val store = LlmModelStore(folder.root)
        store.install(model, server())
        assertTrue(store.isInstalled(model))
        assertEquals(sha(bytes), sha(store.file(model).readBytes()))
    }

    @Test fun `an interrupted download continues from where it stopped`() {
        val store = LlmModelStore(folder.root)
        assertThrows(IOException::class.java) { store.install(model, server(failAfter = 50_000)) }
        assertFalse(store.isInstalled(model))
        assertTrue(store.downloadedShare(model) > 0.2f)
        val asked = mutableListOf<Long>()
        store.install(model, server(asked = asked))
        assertTrue(asked.single() >= 50_000)
        assertEquals(sha(bytes), sha(store.file(model).readBytes()))
    }

    @Test fun `a server that starts over is handled`() {
        val store = LlmModelStore(folder.root)
        assertThrows(IOException::class.java) { store.install(model, server(failAfter = 50_000)) }
        store.install(model, { _, _ -> 0L to ByteArrayInputStream(bytes) })
        assertEquals(sha(bytes), sha(store.file(model).readBytes()))
    }

    @Test fun `a file that is not the published one is thrown away`() {
        val store = LlmModelStore(folder.root)
        val other = bytes.copyOf().also { it[7] = 0 }
        assertThrows(ChecksumMismatch::class.java) { store.install(model, server(other)) }
        assertFalse(store.isInstalled(model))
        assertEquals(0f, store.downloadedShare(model))
        assertThrows(IOException::class.java) { store.install(model, server(bytes + bytes)) }
        assertEquals(emptyList<String>(), File(folder.root.path).list()!!.toList())
    }

    @Test fun `Cyrillic speech gets the instruction in Russian, other scripts the one in English`() {
        assertTrue(LocalPunctuation.systemFor("привет как дела").startsWith("Ты расставляешь"))
        assertTrue(LocalPunctuation.systemFor("ok давай").startsWith("Ты расставляешь"))
        assertTrue(LocalPunctuation.systemFor("қазақша сөйле").startsWith("Ты расставляешь"))
        assertTrue(LocalPunctuation.systemFor("hello there").startsWith("You add punctuation"))
        assertTrue(LocalPunctuation.systemFor("こんにちは").startsWith("You add punctuation"))
    }

    @Test fun `same words whatever the punctuation and capitals`() {
        assertTrue(sameWords("привет как дела", "Привет! Как дела?"))
        assertTrue(sameWords("отчет за ноябрь", "Отчёт за ноябрь."))
        assertFalse(sameWords("слушай а ты не знаешь", "Любишь? А ты не знаешь"))
        assertFalse(sameWords("я сегодня приду", "Я приду."))
        assertFalse(sameWords("привет", "Вот текст: Привет."))
    }

    @Test fun `punctuation is taken only when no word changed`() {
        assertEquals("Привет! Как дела?", LocalPunctuation.punctuate("привет как дела") { "Привет! Как дела?\\n" })
        assertEquals("слушай где ключи", LocalPunctuation.punctuate("слушай где ключи") { "Любишь? Где ключи?" })
        assertEquals("привет", LocalPunctuation.punctuate("привет") { throw IllegalStateException("no memory") })
    }

    @Test fun `text that has punctuation already is left alone`() {
        var asked = false
        assertEquals("Hello, world.", LocalPunctuation.punctuate("Hello, world.") { asked = true; "x" })
        assertFalse(asked)
    }

    @Test fun `words that were not said are marked`() {
        assertEquals(listOf("Любишь?" to false, "Где" to true, "ключи?" to true), wordsKept("слушай где ключи", "Любишь? Где ключи?"))
    }
}
