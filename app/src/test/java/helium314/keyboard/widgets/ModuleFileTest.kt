// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import kotlin.test.Test
import kotlin.test.assertEquals

class ModuleFileTest {
    private val layoutOk = { text: String -> text.trimStart().startsWith("[") || text.startsWith("q w e") }
    private fun kind(name: String, text: String) = ModuleFile.kindOf(name, text, text.toByteArray().size, layoutOk)

    @Test fun `a page is a widget`() {
        assertEquals(ModuleFile.Kind.WIDGET, kind("calc.html", "<!doctype html><html></html>"))
        assertEquals(ModuleFile.Kind.WIDGET, kind("x.bin", "  <html><body></body></html>"))
    }

    @Test fun `the first line names a set`() {
        assertEquals(ModuleFile.Kind.SHORTCUTS, kind("a.txt", KvaShortcuts.MARKER + "\nадрес = Берлин"))
        assertEquals(ModuleFile.Kind.COMMANDS, kind("b.txt", "﻿" + FrogCommands.MARKER + "\nx = y"))
    }

    @Test fun `a shared layout or a json layout the base reads is a layout`() {
        assertEquals(ModuleFile.Kind.LAYOUT, kind("my.txt", ModuleFile.LAYOUT_MARKER + " «Моя»\nq w e r t y"))
        assertEquals("Моя", ModuleFile.layoutName(ModuleFile.LAYOUT_MARKER + " «Моя»\nq w e", "my.txt"))
        assertEquals("q w e", ModuleFile.layoutBody(ModuleFile.LAYOUT_MARKER + " «Моя»\nq w e"))
        assertEquals(ModuleFile.Kind.LAYOUT, kind("de.json", "[[{\"label\": \"q\"}]]"))
        assertEquals("de", ModuleFile.layoutName("[[]]", "de.json"))
    }

    @Test fun `plain text is never taken for a simple layout`() {
        assertEquals(ModuleFile.Kind.UNKNOWN, kind("a.txt", "q w e r t y"))
        assertEquals(ModuleFile.Kind.UNKNOWN, kind("my.txt", ModuleFile.LAYOUT_MARKER + " «Моя»\nне раскладка"))
    }

    @Test fun `anything else, or anything too big, is unknown`() {
        assertEquals(ModuleFile.Kind.UNKNOWN, kind("a.txt", "просто текст"))
        assertEquals(ModuleFile.Kind.UNKNOWN, ModuleFile.kindOf("a.txt", KvaShortcuts.MARKER, ModuleFile.MAX_BYTES + 1, layoutOk))
    }
}
