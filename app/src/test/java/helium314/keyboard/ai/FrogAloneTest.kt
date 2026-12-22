// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import helium314.keyboard.latin.utils.defaultPinnedToolbarPref
import helium314.keyboard.latin.utils.unpinBesideFrog
import org.junit.Assert.assertEquals
import org.junit.Test

/** The frog key turns into the gear and the plus with a swipe, so the strip keeps only the frog (user, 2026-12-20). */
class FrogAloneTest {
    private fun pinned(pref: String) = pref.split("|").filter { it.endsWith(":true") }.map { it.substringBefore(":") }

    @Test fun `a new keyboard pins only the frog`() {
        assertEquals(listOf("AI"), pinned(defaultPinnedToolbarPref))
    }

    @Test fun `an older keyboard loses the gear and the plus beside the frog, nothing else`() {
        val old = "VOICE:false|CLIPBOARD:true|SETTINGS:true|WIDGETS:true|UNDO:false|AI:true"
        assertEquals("VOICE:false|CLIPBOARD:true|SETTINGS:false|WIDGETS:false|UNDO:false|AI:true", unpinBesideFrog(old))
    }

    @Test fun `keys already unpinned stay as they are`() {
        val pref = "SETTINGS:false|WIDGETS:false|AI:true"
        assertEquals(pref, unpinBesideFrog(pref))
    }
}
