// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FrogIconTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test fun `each look turns its own entry on and the other off`() {
        assertEquals(FrogIcon.LINES_ENTRY to FrogIcon.PIXEL_ENTRY, FrogIcon.entries(FrogSkin.LINES))
        assertEquals(FrogIcon.PIXEL_ENTRY to FrogIcon.LINES_ENTRY, FrogIcon.entries(FrogSkin.PIXEL))
    }

    private fun on(name: String) = context.packageManager.getComponentEnabledSetting(ComponentName(context.packageName, name)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    @Test fun `a pick waits until the settings are left`() {
        FrogIcon.choose(context, FrogSkin.LINES)
        assertEquals(false, on(FrogIcon.LINES_ENTRY)) // switching now would close the open settings screen
        FrogIcon.applyChosen(context)
        assertEquals(listOf(true, false), listOf(on(FrogIcon.LINES_ENTRY), on(FrogIcon.PIXEL_ENTRY)))
    }

    @Test fun `leaving the settings without a pick moves nothing`() {
        FrogIcon.applyChosen(context)
        assertEquals(false, on(FrogIcon.LINES_ENTRY))
        FrogIcon.choose(context, FrogSkin.LINES)
        FrogIcon.applyChosen(context)
        FrogIcon.apply(context, FrogSkin.PIXEL)
        FrogIcon.applyChosen(context) // the pick was used once
        assertEquals(false, on(FrogIcon.LINES_ENTRY))
    }

    @Test fun `after a pick exactly one launcher entry is on`() {
        val pm = context.packageManager
        fun on(name: String) = pm.getComponentEnabledSetting(ComponentName(context.packageName, name)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        FrogIcon.apply(context, FrogSkin.LINES)
        assertEquals(listOf(true, false), listOf(on(FrogIcon.LINES_ENTRY), on(FrogIcon.PIXEL_ENTRY)))
        FrogIcon.apply(context, FrogSkin.PIXEL)
        assertEquals(listOf(false, true), listOf(on(FrogIcon.LINES_ENTRY), on(FrogIcon.PIXEL_ENTRY)))
    }
}
