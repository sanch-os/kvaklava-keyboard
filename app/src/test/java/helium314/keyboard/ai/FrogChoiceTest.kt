// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrogChoiceTest {
    private val all = listOf(Frog.KVA, Frog.OWN_KEY, Frog.DICTATION)

    @Test fun `dictation is always there, the others only with a subscription or a key`() {
        assertEquals(all, availableFrogs(subscriptionOn = true, ownKey = true))
        assertEquals(listOf(Frog.OWN_KEY, Frog.DICTATION), availableFrogs(subscriptionOn = false, ownKey = true))
        assertEquals(listOf(Frog.KVA, Frog.DICTATION), availableFrogs(subscriptionOn = true, ownKey = false))
        assertEquals(listOf(Frog.DICTATION), availableFrogs(subscriptionOn = false, ownKey = false))
    }

    @Test fun `with nothing saved the subscription comes first, then the key, then dictation`() {
        assertEquals(Frog.KVA, currentFrog(null, all))
        assertEquals(Frog.OWN_KEY, currentFrog(null, listOf(Frog.OWN_KEY, Frog.DICTATION)))
        assertEquals(Frog.DICTATION, currentFrog(null, listOf(Frog.DICTATION)))
    }

    @Test fun `the saved frog stays while it can be used`() {
        assertEquals(Frog.OWN_KEY, currentFrog(Frog.OWN_KEY, all))
        assertEquals(Frog.DICTATION, currentFrog(Frog.DICTATION, all))
        // the subscription ended: the first frog that still works
        assertEquals(Frog.OWN_KEY, currentFrog(Frog.KVA, listOf(Frog.OWN_KEY, Frog.DICTATION)))
    }

    @Test fun `a swipe goes round in both directions`() {
        assertEquals(Frog.OWN_KEY, nextFrog(Frog.KVA, all, 1))
        assertEquals(Frog.KVA, nextFrog(Frog.DICTATION, all, 1))
        assertEquals(Frog.DICTATION, nextFrog(Frog.KVA, all, -1))
        assertEquals(Frog.KVA, nextFrog(Frog.OWN_KEY, all, -1))
        assertEquals(Frog.DICTATION, nextFrog(Frog.DICTATION, listOf(Frog.DICTATION), 1))
        // a frog that is gone counts as the first one
        assertEquals(Frog.DICTATION, nextFrog(Frog.KVA, listOf(Frog.OWN_KEY, Frog.DICTATION), 1))
    }

    @Test fun `a short move is a tap, a longer one goes the way the finger went furthest`() {
        assertNull(frogSwipe(10f, -10f, 24f))
        assertEquals(FrogSwipe.UP, frogSwipe(10f, -40f, 24f))
        assertEquals(FrogSwipe.DOWN, frogSwipe(-20f, 40f, 24f))
        assertEquals(FrogSwipe.LEFT, frogSwipe(-40f, 20f, 24f))
        assertEquals(FrogSwipe.RIGHT, frogSwipe(40f, 0f, 24f))
    }

    // --- sideways the key turns into the settings or the widgets' plus, and back ---

    @Test fun `left from the frog is the settings, right is the widgets' plus`() {
        assertEquals(FrogSpot.SETTINGS, nextSpot(FrogSpot.FROG, FrogSwipe.LEFT))
        assertEquals(FrogSpot.WIDGETS, nextSpot(FrogSpot.FROG, FrogSwipe.RIGHT))
    }

    @Test fun `the opposite swipe always brings the frog back`() {
        assertEquals(FrogSpot.FROG, nextSpot(FrogSpot.SETTINGS, FrogSwipe.RIGHT))
        assertEquals(FrogSpot.FROG, nextSpot(FrogSpot.WIDGETS, FrogSwipe.LEFT))
    }

    @Test fun `past the ends there is nothing, and up or down never moves sideways`() {
        assertNull(nextSpot(FrogSpot.SETTINGS, FrogSwipe.LEFT))
        assertNull(nextSpot(FrogSpot.WIDGETS, FrogSwipe.RIGHT))
        FrogSpot.entries.forEach { spot ->
            assertNull(nextSpot(spot, FrogSwipe.UP))
            assertNull(nextSpot(spot, FrogSwipe.DOWN))
        }
    }

    @Test fun `a saved place is read back, anything else is the frog`() {
        FrogSpot.entries.forEach { assertEquals(it, spotOf(it.name)) }
        assertEquals(FrogSpot.FROG, spotOf(null))
        assertEquals(FrogSpot.FROG, spotOf("PLUS"))
    }
}
