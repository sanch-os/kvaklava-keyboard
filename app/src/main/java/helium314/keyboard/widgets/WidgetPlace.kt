// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: «📍 Я тут» — the person's place as a map link in the message
package helium314.keyboard.widgets

import java.util.Locale

/** The rules of the place a widget's button puts into the message; the phone part is in [WidgetPickActivity]. */
object WidgetPlace {
    /** a place the phone already knows is used when it is younger than this */
    const val FRESH_MS = 120_000L
    /** how long a new place is waited for */
    const val WAIT_MS = 15_000L

    /** An OpenStreetMap link: it opens in any browser and tells no ad company where the person is. Null for no place. */
    fun link(latitude: Double, longitude: Double): String? {
        if (latitude.isNaN() || longitude.isNaN() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        val lat = String.format(Locale.ROOT, "%.5f", latitude)
        val lon = String.format(Locale.ROOT, "%.5f", longitude)
        return "📍 https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=17/$lat/$lon"
    }

    fun usable(ageMs: Long): Boolean = ageMs in 0 until FRESH_MS
}
