// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class FrogSkinTest {
    @Test fun `stored name picks the look`() = assertEquals(FrogSkin.LINES, FrogSkin.byName("LINES"))

    @Test fun `a stored pixel look stays pixel`() = assertEquals(FrogSkin.PIXEL, FrogSkin.byName("PIXEL"))

    @Test fun `nothing stored or a look that no longer exists gives the line frog`() {
        assertEquals(FrogSkin.LINES, FrogSkin.byName(null))
        assertEquals(FrogSkin.LINES, FrogSkin.byName("WATERCOLOUR"))
    }

    @Test fun `every look can blink`() {
        for (skin in FrogSkin.entries) assertNotEquals(skin.name, skin.closed, skin.blink)
    }
}
