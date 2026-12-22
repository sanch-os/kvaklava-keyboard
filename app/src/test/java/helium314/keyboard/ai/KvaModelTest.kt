// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import helium314.keyboard.ai.KvaProblem.DEVICE_LIMIT
import helium314.keyboard.ai.KvaProblem.DEVICE_OFF
import helium314.keyboard.ai.KvaProblem.ENDED
import helium314.keyboard.ai.KvaProblem.FAIR_USE
import helium314.keyboard.ai.KvaProblem.KVA_OUT
import helium314.keyboard.ai.KvaProblem.MODEL_DOWN
import helium314.keyboard.ai.KvaProblem.NO_SUCH_CODE
import helium314.keyboard.ai.KvaProblem.PAUSED
import helium314.keyboard.ai.KvaProblem.TOO_LONG
import helium314.keyboard.ai.KvaProblem.TOO_OFTEN
import helium314.keyboard.ai.KvaProblem.UPDATE
import helium314.keyboard.ai.TextSource.NONE
import helium314.keyboard.ai.TextSource.OWN_KEY
import helium314.keyboard.ai.TextSource.SUBSCRIPTION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KvaModelTest {
    private val day = 86_400L
    private val works = KvaState("kvd_x", KvaLicence("active", "gift", 1_800_187_200), Kva(199, 200, 20 * day))
    private val out = works.copy(kva = Kva(0, 200, 20 * day))
    private val ended = works.copy(licence = KvaLicence("ended", "gift", 1))

    @Test fun `every code of the contract has its problem`() {
        val table = mapOf(
            "subscription_inactive" to ENDED, "quota_exhausted" to KVA_OUT, "invalid_token" to DEVICE_OFF,
            "invalid_code" to NO_SUCH_CODE, "device_limit" to DEVICE_LIMIT, "too_large" to TOO_LONG, "update_required" to UPDATE,
            "fair_use" to FAIR_USE, "rate_limited" to TOO_OFTEN, "paused" to PAUSED, "upstream_unavailable" to MODEL_DOWN,
        )
        table.forEach { (code, problem) -> assertEquals(problem, kvaProblem(code)) }
        assertEquals("every problem has a code", KvaProblem.entries.toSet(), table.values.toSet())
        // these are errors of the keyboard or of the server itself: nothing the person can do about them
        listOf("invalid_request", "not_found", "internal", "bad_signature", "", "brand_new").forEach { assertNull(kvaProblem(it)) }
    }

    @Test fun `hours are rounded up and never zero`() {
        assertEquals(5, hoursUntil(5 * 3600, 0))
        assertEquals(5, hoursUntil(5 * 3600, 1))
        assertEquals(1, hoursUntil(60, 0))
        assertEquals(1, hoursUntil(0, 100))
        assertEquals(24, hoursUntil(day, 0))
    }

    @Test fun `yesterday's count is full again after the reset`() {
        assertEquals(Kva(3, 200, 20 * day), Kva(3, 200, 20 * day).at(20 * day - 1))
        assertEquals(Kva(200, 200, 21 * day), Kva(3, 200, 20 * day).at(20 * day))
        assertEquals(Kva(200, 200, 23 * day), Kva(0, 200, 20 * day).at(22 * day + 5))
    }

    @Test fun `grace works, everything else does not`() {
        assertTrue(KvaLicence("active", "monthly", 1).works)
        assertTrue(KvaLicence("grace", "monthly", 1).works)
        listOf("ended", "refunded", "", "ACTIVE").forEach { assertFalse(it, KvaLicence(it, "monthly", 1).works) }
    }

    @Test fun `a phone is on with a key and works with a live licence`() {
        assertTrue(works.on)
        assertTrue(works.works)
        assertTrue(ended.on)
        assertFalse(ended.works)
        assertFalse(KvaState().on)
        assertFalse(KvaState(licence = KvaLicence("active", "gift", 1)).works) // no key: what the server once said is not enough
        assertFalse(KvaState("kvd_x").works) // a key the server has said nothing about
    }

    @Test fun `the subscription can be used while it works and a croak is left`() {
        assertTrue(works.usable(0))
        assertTrue(works.copy(kva = null).usable(0)) // nothing known about the count: the server will say
        assertFalse(out.usable(0))
        assertTrue(out.usable(20 * day))
        assertFalse(ended.usable(0))
        assertFalse(KvaState().usable(0))
    }

    @Test fun `the number by the frog shows only when few are left`() {
        assertNull(works.countToShow(0)) // 199 is more than the mark of 20
        assertEquals(20, works.copy(kva = Kva(20, 200, 20 * day)).countToShow(0))
        assertNull(works.copy(kva = Kva(21, 200, 20 * day)).countToShow(0))
        assertEquals(0, out.countToShow(0))
        assertNull(out.countToShow(20 * day)) // a new day
        assertNull(ended.copy(kva = Kva(3, 200, 20 * day)).countToShow(0))
        assertNull(KvaState().countToShow(0))
        assertEquals(4, works.copy(kva = Kva(4, 200, 20 * day), low = 5).countToShow(0))
        assertNull(works.copy(kva = Kva(6, 200, 20 * day), low = 5).countToShow(0))
    }

    @Test fun `who changes the text is the frog the person picked, never another one`() {
        assertEquals(SUBSCRIPTION, textSource(Frog.KVA, works, ownKey = true, now = 0))
        assertEquals(SUBSCRIPTION, textSource(Frog.KVA, works.copy(kva = null), ownKey = false, now = 0))
        // the croaks ran out or the subscription ended: the key is not spent behind the person's back
        assertEquals(NONE, textSource(Frog.KVA, out, true, 0))
        assertEquals(SUBSCRIPTION, textSource(Frog.KVA, out, false, 20 * day))
        assertEquals(NONE, textSource(Frog.KVA, ended, true, 0))
        assertEquals(NONE, textSource(Frog.KVA, KvaState(), true, 0))
        // the key frog uses the key even while the subscription works
        assertEquals(OWN_KEY, textSource(Frog.OWN_KEY, works, true, 0))
        assertEquals(NONE, textSource(Frog.OWN_KEY, works, false, 0))
        assertEquals(NONE, textSource(Frog.DICTATION, works, true, 0))
    }

    @Test fun `the note says why the subscription did not do the press`() {
        assertNull(kvaNote(works, 0))
        assertNull(kvaNote(KvaState(), 0))
        assertEquals(KvaNote.OUT, kvaNote(out, 0))
        assertNull(kvaNote(out, 20 * day))
        assertEquals(KvaNote.ENDED, kvaNote(ended, 0))
        assertEquals(KvaNote.ENDED, kvaNote(ended.copy(kva = Kva(0, 200, 20 * day)), 0))
    }

    @Test fun `voice by subscription falls back to the earlier choice only`() {
        assertEquals(SttMode.SUBSCRIPTION, voiceMode(SttMode.SUBSCRIPTION, subscription = true, before = SttMode.DEVICE))
        assertEquals(SttMode.DEVICE, voiceMode(SttMode.SUBSCRIPTION, subscription = false, before = SttMode.DEVICE))
        assertEquals(SttMode.API, voiceMode(SttMode.SUBSCRIPTION, subscription = false, before = SttMode.API))
        // nothing sensible was written down as the earlier choice: what a fresh install starts with
        assertEquals(SttMode.SYSTEM, voiceMode(SttMode.SUBSCRIPTION, subscription = false, before = SttMode.SUBSCRIPTION))
        assertEquals(SttMode.API, voiceMode(SttMode.API, subscription = true, before = SttMode.SYSTEM))
        assertEquals(SttMode.DEVICE, voiceMode(SttMode.DEVICE, subscription = false, before = SttMode.SYSTEM))
    }

    @Test fun `a link gives a code or a purchase number and nothing else`() {
        assertEquals(KvaLink.Code("KVA-SAMP-1E00-C0DE-0000"), parseKvaLink("kvaklava://on?code=KVA-SAMP-1E00-C0DE-0000"))
        assertEquals(KvaLink.Code("ква 7м2к"), parseKvaLink("kvaklava://on?code=%D0%BA%D0%B2%D0%B0%207%D0%BC2%D0%BA"))
        assertEquals(KvaLink.Claim("claim-0123456789abcdefghij"), parseKvaLink("KVAKLAVA://on?claim=claim-0123456789abcdefghij"))
        val bad = listOf(
            null, "", "https://on?code=KVA-1", "kvaklava://off?code=KVA-1", "kvaklava://on", "kvaklava://on?code=",
            "kvaklava://on?code=<script>", "kvaklava://on?code=%3Cb%3E", "kvaklava://on?claim=short",
            "kvaklava://on?code=" + "A".repeat(65), "kvaklava://on?code=KVA-1&claim=claim-0123456789abcdefghij",
            "kvaklava://on?code=" + "A".repeat(300), "kvaklava:// on?code=1", "%%%", "kvaklava://on?code=%",
            "kvaklava://on?other=1", "kvaklava://on?code=A&code=B", "kvaklava://user@on?code=KVA-1", "kvaklava://on:80?code=KVA-1",
            "kvaklava://on/path?code=KVA-1", "kvaklava://on?claim=claim-0123456789abcdefghi%0A",
        )
        for (link in bad) assertNull(link, parseKvaLink(link))
    }

    @Test fun `the install number and the press number fit the server's patterns`() {
        assertTrue(Regex("^[A-Za-z0-9_-]{22}$").matches(newInstallId()))
        assertNotEquals(newInstallId(), newInstallId())
        assertTrue(Regex("^[A-Za-z0-9_-]{8,64}$").matches(newActionId()))
        assertNotEquals(newActionId(), newActionId())
    }

    @Test fun `a model of one's own is a key, or a model on this machine`() {
        val config = AiConfig("https://api.example.com/v1", "", "m", SttMode.SYSTEM, "", "English", false)
        assertFalse(config.hasOwnModel)
        assertTrue(config.copy(apiKey = "sk-1").hasOwnModel)
        assertTrue(config.copy(baseUrl = "http://localhost:11434/v1").hasOwnModel)
    }

    @Test fun `a refusal of the subscription carries its problem and when the count starts again`() {
        val error = AiException.Subscription(KVA_OUT, resetAt = 1_797_638_400)
        assertEquals(KVA_OUT, error.problem)
        assertEquals(1_797_638_400, error.resetAt)
        assertEquals(0, AiException.Subscription(ENDED).resetAt)
    }


    // ---- who answers a widget's own question ----

    @Test fun `a widget's question goes where the picked frog goes`() {
        for (frog in listOf(Frog.KVA, Frog.OWN_KEY)) for (key in listOf(true, false)) for (state in listOf(works, KvaState()))
            assertEquals(textSource(frog, state, key, 0), widgetTextSource(frog, state, key, 0))
    }

    @Test fun `with the dictation frog the person's own model answers a widget, then the subscription`() {
        assertEquals(TextSource.OWN_KEY, widgetTextSource(Frog.DICTATION, works, ownKey = true, now = 0))
        assertEquals(TextSource.SUBSCRIPTION, widgetTextSource(Frog.DICTATION, works, ownKey = false, now = 0))
        assertEquals(TextSource.NONE, widgetTextSource(Frog.DICTATION, KvaState(), ownKey = false, now = 0))
    }
}
