// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyHintsTest {
    @Test fun `the first hint is how to start`() {
        assertEquals(KeyHint.TAP, nextHint(emptyMap()) { true })
    }

    @Test fun `a hint shown enough gives way to the next one`() {
        assertEquals(KeyHint.FROGS, nextHint(mapOf(KeyHint.TAP to HINT_TIMES)) { true })
    }

    @Test fun `a hint that does not fit now is skipped, not dropped`() {
        assertEquals(KeyHint.SIDE, nextHint(mapOf(KeyHint.TAP to HINT_TIMES)) { it != KeyHint.FROGS })
        assertEquals(KeyHint.FROGS, nextHint(mapOf(KeyHint.TAP to HINT_TIMES)) { true })
    }

    @Test fun `when all are shown enough there is nothing to show`() {
        assertNull(nextHint(KeyHint.entries.associateWith { HINT_TIMES }) { true })
    }

    @Test fun `nothing fits, nothing shows`() {
        assertNull(nextHint(emptyMap()) { false })
    }
}
