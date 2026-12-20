// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.settings.screens.KVA_LICENSES
import helium314.keyboard.settings.screens.KVA_PRIVACY
import org.junit.Assert.assertEquals
import org.junit.Test

class SimpleSettingsTest {
    private val items = listOf(
        1, Settings.PREF_VIBRATE_ON, Settings.PREF_VIBRATION_DURATION_SETTINGS, null,
        2, Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, null,
        3, Settings.PREF_SOUND_ON,
    )

    @Test fun `the simple view drops hidden settings and titles left empty`() {
        assertEquals(
            listOf(1, Settings.PREF_VIBRATE_ON, null, null, 3, Settings.PREF_SOUND_ON),
            SimpleSettings.visibleItems(items, advanced = false)
        )
    }

    @Test fun `the advanced view shows everything`() {
        assertEquals(items, SimpleSettings.visibleItems(items, advanced = true))
    }

    @Test fun `what happens to your data and whose work is inside are shown in the simple view too`() {
        val legal = listOf(KVA_PRIVACY, SettingsWithoutKey.LICENSE, KVA_LICENSES)
        assertEquals(legal, SimpleSettings.visibleItems(legal, advanced = false))
    }
}
