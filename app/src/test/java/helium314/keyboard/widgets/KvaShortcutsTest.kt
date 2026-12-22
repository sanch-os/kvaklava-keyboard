// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KvaShortcutsTest {
    @Test fun `a colon at a word's start makes a shortcut`() {
        assertTrue(KvaShortcuts.colonWord(":адрес", "адрес"))
        assertTrue(KvaShortcuts.colonWord("Привет :адрес", "адрес"))
        assertTrue(KvaShortcuts.colonWord("строка\n:адрес", "адрес"))
    }

    @Test fun `a colon inside a time, a link or a word is no shortcut`() {
        assertFalse(KvaShortcuts.colonWord("10:30", "30"))
        assertFalse(KvaShortcuts.colonWord("https:x", "x"))
        assertFalse(KvaShortcuts.colonWord("a:b", "b"))
        assertFalse(KvaShortcuts.colonWord("адрес", "адрес"))
        assertFalse(KvaShortcuts.colonWord("::адрес", "адрес"))
    }

    @Test fun `a set file is read line by line`() {
        val text = "# КваКлава: сокращения\n\n# мой адрес\nадрес = Берлин, Hauptstr. 1\n  тел=+49 170 1234567  \nбез знака\n= пусто\n"
        assertEquals(listOf("адрес" to "Берлин, Hauptstr. 1", "тел" to "+49 170 1234567"), KvaShortcuts.parse(text))
    }

    @Test fun `long names, long texts and long files are cut`() {
        val pairs = KvaShortcuts.parse("${"н".repeat(60)} = ${"т".repeat(900)}\n" + (1..700).joinToString("\n") { "w$it = x" })
        assertEquals(40, pairs.first().first.length)
        assertEquals(500, pairs.first().second.length)
        assertEquals(KvaShortcuts.MAX_LINES, pairs.size)
    }

    @Test fun `a written set reads back the same`() {
        val pairs = listOf("адрес" to "Берлин, Hauptstr. 1", "почта" to "a@b.de")
        val text = KvaShortcuts.format(pairs)
        assertTrue(text.startsWith(KvaShortcuts.MARKER))
        assertEquals(pairs, KvaShortcuts.parse(text))
    }

    @Test fun `a shortcut is found whatever its case`() {
        KvaShortcuts.setForTest(mapOf("адрес" to "Берлин"))
        assertEquals("Берлин", KvaShortcuts.expansion("Адрес"))
        assertEquals(null, KvaShortcuts.expansion("почта"))
    }
}
