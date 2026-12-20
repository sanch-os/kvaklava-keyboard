// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
class AnimationsTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val realSdk = Build.VERSION.SDK_INT

    @After fun putBack() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", realSdk)
        phoneAnimations(1f)
    }

    /** what "Remove animations" in the phone's settings does; the call is not public, hence the detour */
    private fun phoneAnimations(scale: Float) = ReflectionHelpers.callStaticMethod<Unit>(
        ValueAnimator::class.java, "setDurationScale", ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, scale))

    private fun systemSetting(scale: Float) =
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)

    // The test phone knows the Android 8 call whatever version it claims to be, so making that call cannot fail
    // here. The two sources are therefore set to disagree, and the answer shows which one was asked.

    @Test fun `before Android 8 the system setting decides, because the newer call does not exist there`() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 25)
        systemSetting(0f)
        phoneAnimations(1f)
        assertFalse(animationsEnabled(context))
        systemSetting(1f)
        phoneAnimations(0f)
        assertTrue(animationsEnabled(context))
    }

    @Test fun `from Android 8 the phone's own answer is taken`() {
        systemSetting(1f)
        phoneAnimations(0f)
        assertFalse(animationsEnabled(context))
    }
}
