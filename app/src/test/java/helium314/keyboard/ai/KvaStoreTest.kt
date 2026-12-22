// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import android.content.SharedPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The test phone cannot encrypt (see AiPrefsStorageTest), so the store is given a stand-in for the key storage. */
@RunWith(RobolectricTestRunner::class)
class KvaStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs: SharedPreferences = context.getSharedPreferences("kva_store_test", Context.MODE_PRIVATE)
    private fun store(
        seal: (String) -> String? = { "sealed:" + it.reversed() },
        unseal: (String) -> String? = { it.removePrefix("sealed:").reversed() },
    ) = KvaStore(prefs, seal, unseal)

    private val store = store()
    private val activation = KvaActivation("kvd_SAMPLEsample", KvaLicence("active", "gift", 1_800_187_200), Kva(200, 200, 1_797_638_400))

    @After fun tearDown() { KvaStore.onChanged = null }

    @Test fun `a phone that was never switched on knows nothing`() {
        assertEquals(KvaState(), store.state())
        assertEquals("", store.site())
        assertFalse(store.voiceOffered)
        assertEquals(SttMode.SYSTEM, store.voiceBefore)
    }

    @Test fun `a switched-on phone keeps the key sealed and remembers what the server said`() {
        assertTrue(store.switchOn(activation))
        assertTrue(prefs.all.values.none { it.toString().contains("kvd_") })
        assertEquals(KvaState(activation.token, activation.licence, activation.kva, low = 20), store.state())
        // another reader of the same file sees the same
        assertEquals(store.state(), store().state())
    }

    @Test fun `a phone that cannot seal the key is not switched on`() {
        assertFalse(store(seal = { null }).switchOn(activation))
        assertEquals(KvaState(), store.state())
        assertTrue(prefs.all.values.none { it.toString().contains("SAMPLE") })
    }

    @Test fun `a key that cannot be unsealed reads as no subscription`() {
        store.switchOn(activation)
        val state = store(unseal = { null }).state()
        assertFalse(state.on)
        assertNull(state.licence)
    }

    @Test fun `a phone whose storage is locked reads as no subscription and is not switched on`() {
        val locked = KvaStore(null, { it }, { it })
        assertEquals(KvaState(), locked.state())
        assertFalse(locked.switchOn(activation))
        assertTrue(Regex("[A-Za-z0-9_-]{22}").matches(locked.installId()))
    }

    @Test fun `the install number is made once and fits the server's pattern`() {
        val id = store.installId()
        assertTrue(id, Regex("[A-Za-z0-9_-]{16,64}").matches(id))
        assertEquals(id, store.installId())
        assertEquals(id, store().installId())
    }

    @Test fun `the low mark and the site come from the server's config`() {
        store.switchOn(activation)
        store.saveConfig(KvaConfig(0, 200, 5, "https://kvaklava.example/buy", "", "", ""))
        assertEquals(5, store.state().low)
        assertEquals("https://kvaklava.example/buy", store.site())
    }

    @Test fun `the day's count the screen promises comes from the server's config`() {
        assertEquals(200, store.dayLimit())
        store.saveConfig(KvaConfig(0, 300, 20, "", "", "", ""))
        assertEquals(300, store().dayLimit())
        // a config that makes no sense does not make the screen promise nothing
        store.saveConfig(KvaConfig(0, 0, 20, "", "", "", ""))
        assertEquals(200, store().dayLimit())
    }

    @Test fun `an address that is not https is not a site to open`() {
        for (address in listOf("http://kvaklava.example", "intent://x#Intent;end", "javascript:alert(1)", "file:///sdcard/x", " https://x", "https://")) {
            store.saveConfig(KvaConfig(0, 200, 20, address, "", "", ""))
            assertEquals(address, "", store.site())
        }
    }

    @Test fun `the count from an answer replaces the old one`() {
        store.switchOn(activation)
        store.update(kva = Kva(7, 200, 1_797_724_800))
        assertEquals(Kva(7, 200, 1_797_724_800), store.state().kva)
        assertEquals(activation.licence, store.state().licence)
        store.update(licence = KvaLicence("grace", "monthly", 5))
        assertEquals(KvaLicence("grace", "monthly", 5), store.state().licence)
        assertEquals(Kva(7, 200, 1_797_724_800), store.state().kva)
    }

    @Test fun `the number by the frog is read without asking the key storage`() {
        store.switchOn(activation)
        store.update(kva = Kva(3, 200, 1_797_638_400))
        // the top row is drawn again and again, and the key storage is slow
        val drawing = store(unseal = { throw AssertionError("the key storage was asked") })
        assertEquals(3, drawing.countToShow(now = 1_797_600_000))
        assertNull(drawing.countToShow(now = 1_797_638_400)) // a new day
        store.update(kva = Kva(150, 200, 1_797_638_400))
        assertNull(drawing.countToShow(now = 1_797_600_000))
        store.forget()
        assertNull(drawing.countToShow(now = 1_797_600_000))
    }

    @Test fun `an ended subscription stays on the phone as ended`() {
        store.switchOn(activation)
        store.note(KvaProblem.ENDED)
        val state = store.state()
        assertTrue(state.on)
        assertFalse(state.works)
        assertEquals(KvaLicence("ended", "gift", 1_800_187_200), state.licence)
    }

    @Test fun `a device switched off elsewhere forgets its key`() {
        val id = store.installId()
        store.switchOn(activation)
        store.note(KvaProblem.DEVICE_OFF)
        assertEquals(KvaState(), store.state())
        assertTrue(prefs.all.values.none { it.toString().contains("sealed:") })
        assertEquals(id, store.installId())
    }

    @Test fun `other problems change nothing`() {
        store.switchOn(activation)
        val before = store.state()
        for (problem in KvaProblem.entries - setOf(KvaProblem.ENDED, KvaProblem.DEVICE_OFF)) store.note(problem)
        assertEquals(before, store.state())
    }

    @Test fun `forgetting keeps the install number and the choices`() {
        val id = store.installId()
        store.switchOn(activation)
        store.voiceBefore = SttMode.DEVICE
        store.voiceOffered = true
        store.saveConfig(KvaConfig(0, 200, 5, "https://kvaklava.example", "", "", ""))
        store.forget()
        assertEquals(KvaState(low = 5), store.state())
        assertEquals(id, store.installId())
        assertEquals(SttMode.DEVICE, store.voiceBefore)
        assertTrue(store.voiceOffered)
    }

    @Test fun `each situation is said once`() {
        assertTrue(store.shouldSay("ended:1"))
        assertFalse(store.shouldSay("ended:1"))
        assertTrue(store.shouldSay("out:2"))
        assertFalse(store.shouldSay("out:2"))
        assertFalse(store().shouldSay("out:2"))
    }

    @Test fun `every change is announced`() {
        var changes = 0
        KvaStore.onChanged = { changes++ }
        store.switchOn(activation)
        assertEquals(1, changes)
        store.update(kva = Kva(1, 200, 5))
        assertEquals(2, changes)
        store.note(KvaProblem.ENDED)
        assertEquals(3, changes)
        store.saveConfig(KvaConfig(0, 200, 5, "", "", "", ""))
        assertEquals(4, changes)
        store.forget()
        assertEquals(5, changes)
        store.note(KvaProblem.PAUSED)
        assertEquals("nothing changed, nothing announced", 5, changes)
    }

    @Test fun `the store lives in the frog's own file, which backups leave out`() {
        kvaStore(context).installId()
        assertTrue(context.getSharedPreferences(AiPrefs.FILE, Context.MODE_PRIVATE).contains("kva_install"))
    }

    @Test fun `on the test phone, which cannot encrypt, the real store refuses to switch on`() {
        assertFalse(kvaStore(context).switchOn(activation))
        assertFalse(kvaStore(context).state().on)
    }
}
