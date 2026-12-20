// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorialSceneTest {
    @Test fun fieldKeepsTheOldTextUntilWritingStarts() {
        assertEquals("Привет", demoText("Привет", "Hi", written = 0f))
    }

    @Test fun newTextComesLetterByLetterAndEndsWhole() {
        assertEquals("H", demoText("Привет", "Hi", written = 0.2f))
        assertEquals("Hi", demoText("Привет", "Hi", written = 1f))
    }

    @Test fun aStepWithoutNewTextShowsTheOldOne() {
        assertEquals("Привет", demoText("Привет", "", written = 1f))
    }

    @Test fun progressIsClampedToTheRange() {
        assertEquals(0f, progress(0.1f, 0.2f..0.4f))
        assertEquals(0.5f, progress(0.3f, 0.2f..0.4f), 0.001f)
        assertEquals(1f, progress(0.9f, 0.2f..0.4f))
    }

    @Test fun everyStepPressesItsKeyWithinTheLoop() {
        SceneKey.entries.forEach { key ->
            val press = beatOf(key).press
            assertTrue("$key", press.start > 0f && press.endInclusive < 1f && press.start < press.endInclusive)
        }
    }

    @Test fun holdingLastsWhileTheWordsAreWritten() {
        val beat = beatOf(SceneKey.FROG_HOLD)
        assertTrue(beat.press.start <= beat.write.start && beat.write.endInclusive <= beat.press.endInclusive)
    }

    @Test fun aTapEndsBeforeTheWordsAreWritten() {
        val beat = beatOf(SceneKey.FROG_TAP)
        assertTrue(beat.press.endInclusive < beat.speak.start && beat.speak.endInclusive < beat.write.start)
    }
}
