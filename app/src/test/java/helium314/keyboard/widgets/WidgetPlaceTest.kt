// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPlaceTest {
    @Test fun `the place goes as an OpenStreetMap link with five decimals`() {
        assertEquals("📍 https://www.openstreetmap.org/?mlat=52.52000&mlon=13.40500#map=17/52.52000/13.40500",
            WidgetPlace.link(52.52, 13.405))
        assertEquals("📍 https://www.openstreetmap.org/?mlat=-33.86882&mlon=151.20930#map=17/-33.86882/151.20930",
            WidgetPlace.link(-33.868820, 151.209295))
    }

    @Test fun `a place that cannot be is no link`() {
        assertNull(WidgetPlace.link(Double.NaN, 1.0))
        assertNull(WidgetPlace.link(91.0, 1.0))
        assertNull(WidgetPlace.link(10.0, 181.0))
    }

    @Test fun `only a fresh place is used`() {
        assertTrue(WidgetPlace.usable(60_000))
        assertFalse(WidgetPlace.usable(121_000))
        assertFalse(WidgetPlace.usable(-5))
    }
}
