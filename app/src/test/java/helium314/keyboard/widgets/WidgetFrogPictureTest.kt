// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WidgetFrogPictureTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private fun picked(bytes: ByteArray) = File(context.cacheDir, "picked.jpg").apply { writeBytes(bytes) }

    @Test fun `a picture waits for the frog and is taken once`() {
        WidgetFrogPicture.set(context, picked(byteArrayOf(1, 2)))
        assertTrue(WidgetFrogPicture.isWaiting(context))
        assertEquals(listOf<Byte>(1, 2), WidgetFrogPicture.take(context)?.first?.toList())
        assertNull(WidgetFrogPicture.take(context))
        assertFalse(WidgetFrogPicture.isWaiting(context))
    }

    @Test fun `a picture older than ten minutes is forgotten`() {
        WidgetFrogPicture.set(context, picked(byteArrayOf(3)))
        File(context.cacheDir, "frog_picture.jpg").setLastModified(System.currentTimeMillis() - WidgetRules.PICTURE_WAIT_MS - 1000)
        assertNull(WidgetFrogPicture.take(context))
        assertFalse(File(context.cacheDir, "frog_picture.jpg").exists())
    }
}
