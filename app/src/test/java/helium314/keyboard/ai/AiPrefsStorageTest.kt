// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.security.ProviderException

/**
 * The test phone has no key storage at all, which is what a phone with a broken one looks like to the app:
 * every attempt to encrypt fails.
 */
@RunWith(RobolectricTestRunner::class)
class AiPrefsStorageTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test fun `a key that cannot be encrypted is not stored, the rest is, and the caller is told`() {
        val stored = AiPrefs.save(context, AiPrefs.load(context).copy(apiKey = "sk-test", model = "my-model"))
        assertFalse(stored)
        assertEquals("my-model", AiPrefs.load(context).model)
        assertEquals("", AiPrefs.load(context).apiKey)
    }

    @Test fun `a voice key that cannot be encrypted is reported the same way`() {
        assertFalse(AiPrefs.save(context, AiPrefs.load(context).copy(sttApiKey = "gsk-test")))
        assertEquals("", AiPrefs.load(context).sttApiKey)
    }

    @Test fun `settings without a key are simply saved`() {
        assertTrue(AiPrefs.save(context, AiPrefs.load(context).copy(apiKey = "", sttApiKey = "", model = "other")))
        assertEquals("other", AiPrefs.load(context).model)
    }

    @Test fun `voice by subscription survives saving and loading`() {
        AiPrefs.save(context, AiPrefs.load(context).copy(apiKey = "", sttApiKey = "", sttMode = SttMode.SUBSCRIPTION))
        assertEquals(SttMode.SUBSCRIPTION, AiPrefs.load(context).sttMode)
    }

    @Test fun `failures of the key storage that its documentation does not list count as failures too`() {
        assertNull(AiKeyStore.orNull { throw ProviderException("Keystore operation failed") })
        assertNull(AiKeyStore.orNull { throw IllegalStateException("keystore service died") })
        assertEquals("fine", AiKeyStore.orNull { "fine" })
    }
}
