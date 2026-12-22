// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import helium314.keyboard.settings.SettingsActivity2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class KvaLinkIntentTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private fun view(uri: String) = Intent(Intent.ACTION_VIEW, Uri.parse(uri))

    @Test fun `a kvaklava link is taken by the settings activity`() {
        val takers = context.packageManager.queryIntentActivities(
            view("kvaklava://on?code=KVA-SAMP-1E00-C0DE-0000").addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName), 0)
        assertEquals(listOf(SettingsActivity2::class.java.name), takers.map { it.activityInfo.name })
    }

    @Test fun `the link in an intent is read as a code or a purchase number`() {
        assertEquals(KvaLink.Code("KVA-SAMP-1E00-C0DE-0000"), kvaLinkOf(view("kvaklava://on?code=KVA-SAMP-1E00-C0DE-0000")).link)
        assertEquals(KvaLink.Claim("claim-0123456789abcdefghij"), kvaLinkOf(view("kvaklava://on?claim=claim-0123456789abcdefghij")).link)
    }

    @Test fun `a link that makes no sense still opens the screen, with nothing in it`() {
        for (uri in listOf("kvaklava://on?code=<script>", "kvaklava://other", "kvaklava://on?code=" + "A".repeat(500), "KVAKLAVA:")) {
            val taken = kvaLinkOf(view(uri))
            assertTrue(uri, taken.ours)
            assertNull(uri, taken.link)
        }
    }

    @Test fun `a dictionary file, a plain start and other actions are not the subscription's`() {
        assertTrue(!kvaLinkOf(view("content://downloads/my.dict")).ours)
        assertTrue(!kvaLinkOf(Intent(Intent.ACTION_MAIN)).ours)
        assertTrue(!kvaLinkOf(null).ours)
        // only a VIEW is a link somebody followed
        assertTrue(!kvaLinkOf(Intent(Intent.ACTION_SEND, Uri.parse("kvaklava://on?code=KVA-1"))).ours)
    }
}
