// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrogFlyTest {
    @Test fun `the fly circles around the frog's head and never over its face`() {
        val cx = 100f
        val top = 50f
        val size = 96f
        val at = FloatArray(2)
        for (step in 0..100) {
            FrogFly.orbit(step / 100f, cx, top, size, at)
            assertTrue("x at $step", at[0] in cx - 0.7f * size..cx + 0.7f * size)
            // its lowest point stays above the eyes, which start a fifth of the way down the frame
            assertTrue("y at $step", at[1] in top - 0.2f * size..top + 0.1f * size)
        }
    }

    @Test fun `the far half of the round passes behind the label, the near half in front of the frog`() {
        val top = 50f
        val size = 96f
        val middle = top - 0.02f * size // the line the round is drawn about
        val at = FloatArray(2)
        for (step in 1..99) {
            if (step == 50) continue // exactly at the side, neither
            val t = step / 100f
            FrogFly.orbit(t, 100f, top, size, at)
            // depth follows the drawing: the fly is behind exactly while it is above the middle of its round
            assertEquals("t $t", at[1] < middle, FrogFly.isBehind(t))
        }
    }
}
