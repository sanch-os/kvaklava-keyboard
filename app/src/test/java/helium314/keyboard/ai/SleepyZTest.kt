// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertTrue
import org.junit.Test

class SleepyZTest {
    @Test fun `the letters float up beside the frog's head and never reach the label over it`() {
        val cx = 200f
        val top = 100f
        val size = 96f
        val at = FloatArray(3)
        var lastY = Float.MAX_VALUE
        for (step in 0..100) {
            SleepyZ.place(step / 100f, cx, top, size, at)
            val (x, baseline, letter) = Triple(at[0], at[1], at[2])
            assertTrue("rises at $step", baseline <= lastY)
            lastY = baseline
            // right of the eyes, which end a third of a frog from its middle
            assertTrue("x at $step", x - letter / 2 >= cx + 0.35f * size)
            // a small z is about six tenths of its size tall: its top stays below the frog's top edge,
            // under which the label row ends
            assertTrue("y at $step", baseline - 0.6f * letter >= top - 0.04f * size)
            // the letters grow with the frog, not with the reading font
            assertTrue("size at $step", letter in 0.1f * size..0.25f * size)
        }
    }
}
