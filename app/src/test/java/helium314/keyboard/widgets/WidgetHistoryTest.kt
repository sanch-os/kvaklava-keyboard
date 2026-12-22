// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WidgetHistoryTest {
    private val dir = java.nio.file.Files.createTempDirectory("kva").toFile()
    private val file = File(dir, "w.html")
    private val history = WidgetHistory(file)

    /** writes each version in turn, keeping the one before it */
    private fun versions(vararg texts: String) {
        file.writeText(texts.first())
        texts.drop(1).forEach { history.push(); file.writeText(it) }
    }

    @Test fun `a fresh widget has nothing to go back to`() {
        file.writeText("v1")
        assertEquals(0, history.steps())
        assertFalse(history.pop())
        assertEquals("v1", file.readText())
    }

    @Test fun `going back brings the versions newest first`() {
        versions("v1", "v2", "v3")
        assertEquals(2, history.steps())
        assertTrue(history.pop()); assertEquals("v2", file.readText())
        assertTrue(history.pop()); assertEquals("v1", file.readText())
        assertFalse(history.pop()); assertEquals("v1", file.readText())
    }

    @Test fun `five steps are kept and the oldest is dropped`() {
        versions("v1", "v2", "v3", "v4", "v5", "v6", "v7")
        assertEquals(5, history.steps())
        repeat(5) { assertTrue(history.pop()) }
        assertEquals("v2", file.readText())
        assertFalse(history.pop())
    }

    @Test fun `the single step of an older version of the app counts`() {
        file.writeText("new")
        File(file.path + ".prev").writeText("old")
        assertEquals(1, history.steps())
        assertTrue(history.pop())
        assertEquals("old", file.readText())
    }

    @Test fun `clearing leaves only the widget`() {
        versions("v1", "v2", "v3")
        history.clear()
        assertEquals(listOf("w.html"), dir.list()!!.toList())
    }
}
