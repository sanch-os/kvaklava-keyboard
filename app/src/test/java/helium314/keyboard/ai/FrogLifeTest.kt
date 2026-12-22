// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FrogLifeTest {

    // the numbers the design of 18 December 2026 settled; a change here is a change of that design
    @Test fun `the beats of the spec`() {
        assertTrue(Motion.SHORT < Motion.MEDIUM && Motion.MEDIUM < Motion.LONG)
        assertTrue("a big move takes half a second at most", Motion.LONG <= 500)
        assertEquals(200L, Motion.Frog.SQUASH)
        assertEquals(120L, Motion.Frog.TONGUE)
        assertEquals(210L, Motion.Frog.BLINK_CLOSE + Motion.Frog.BLINK_OPEN)
        assertEquals(30_000L, Motion.Frog.HELLO_GAP)
    }

    @Test fun `the frog blinks every three to six seconds, never on a beat`() {
        val delays = (1..300).map { FrogBlink.nextDelay(Random(it)) }
        assertTrue(delays.all { it in 3000L..6000L })
        assertTrue("the waits differ, so the blinks do not tick", delays.toSet().size > 50)
    }

    @Test fun `the strip's frog says hello at most once in thirty seconds`() {
        assertTrue(FrogHello.isDue(now = 100_000, last = null, passwordField = false, animations = true))
        assertFalse(FrogHello.isDue(now = 110_000, last = 100_000, passwordField = false, animations = true))
        assertTrue(FrogHello.isDue(now = 130_000, last = 100_000, passwordField = false, animations = true))
    }

    @Test fun `no hello in a password field or with animations off`() {
        assertFalse(FrogHello.isDue(now = 100_000, last = null, passwordField = true, animations = true))
        assertFalse(FrogHello.isDue(now = 100_000, last = null, passwordField = false, animations = false))
    }
}
