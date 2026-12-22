// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Who answers a press, and whose key goes where. */
@RunWith(RobolectricTestRunner::class)
class KvaSourcesTest {
    private val day = 86_400L
    private val gateway = "http://gateway.test"
    private val transport = FakeTransport()
    private val works = KvaState("kvd_x", KvaLicence("active", "gift", 1_800_187_200), Kva(199, 200, 20 * day))
    private val ended = works.copy(licence = KvaLicence("ended", "gift", 1))
    private val ownKey = AiConfig("https://api.example.com/v1", "sk-own", "gpt-own", SttMode.API, "whisper-1", "English", false)
    private val noKey = ownKey.copy(apiKey = "")
    private val usage = mutableListOf<Pair<Int, Int>>()

    private val chat = HttpResponse(200, """{"choices":[{"message":{"content":"ok"}}],"usage":{"prompt_tokens":3,"completion_tokens":2}}""")
    private val words = HttpResponse(200, """{"text":"hi"}""")

    private fun sources(config: AiConfig, state: KvaState, now: Long = 0, gateway: String = this.gateway, frog: Frog = Frog.KVA) =
        frogSources(config, state, now, gateway, 4219, transport, frog, Dispatchers.Unconfined, onUsage = { i, o -> usage += i to o })

    private fun complete(backend: AiBackend) { transport.response = chat; runBlocking { backend.complete("gpt-own", "sys", "usr") } }
    private fun transcribe(backend: AiBackend) { transport.response = words; runBlocking { backend.transcribe("whisper-1", ByteArray(100), "ru") } }

    @Test fun `each key goes only to its own server`() {
        val press = sources(ownKey, works)
        assertEquals(TextSource.SUBSCRIPTION, press.source)
        complete(press.text)
        assertEquals("http://gateway.test/v1/chat/completions", transport.lastUrl)
        assertEquals("Bearer kvd_x", transport.lastHeaders["Authorization"])
        assertFalse(transport.lastBody.contains("gpt-own"))
        assertFalse(transport.lastHeaders.values.any { it.contains("sk-own") })
        assertEquals("the person's own counter counts only their own requests", emptyList<Pair<Int, Int>>(), usage)

        // voice was set to "provider API" by the person: it goes to their provider, with their key, and nothing of the subscription
        transcribe(press.providerVoice)
        assertEquals("https://api.example.com/v1/audio/transcriptions", transport.lastUrl)
        assertEquals("Bearer sk-own", transport.lastHeaders["Authorization"])
        assertNull(transport.lastHeaders["X-Kva-Action"])
        assertNull(transport.lastHeaders["X-Kva-App"])
        assertFalse(transport.lastHeaders.values.any { it.contains("kvd_") })
    }

    @Test fun `a voice provider of its own gets its own key, whoever does the text`() {
        val config = ownKey.copy(sttBaseUrl = "https://voice.example.com/v1", sttApiKey = "gsk-voice")
        for (state in listOf(works, KvaState())) {
            transcribe(sources(config, state, frog = Frog.OWN_KEY).providerVoice)
            assertEquals("https://voice.example.com/v1/audio/transcriptions", transport.lastUrl)
            assertEquals("Bearer gsk-voice", transport.lastHeaders["Authorization"])
        }
    }

    @Test fun `a build without a gateway never uses the subscription`() {
        assertEquals(TextSource.NONE, sources(ownKey, works, gateway = "").source)
        val press = sources(ownKey, works, gateway = "", frog = Frog.OWN_KEY)
        assertEquals(TextSource.OWN_KEY, press.source)
        complete(press.text)
        assertEquals("https://api.example.com/v1/chat/completions", transport.lastUrl)
        assertEquals(TextSource.NONE, sources(noKey, works, gateway = "").source)
    }

    @Test fun `one press carries one number, the next press another`() {
        val press = sources(noKey, works)
        transcribe(press.text)
        val first = transport.lastHeaders["X-Kva-Action"]
        assertEquals("http://gateway.test/v1/audio/transcriptions", transport.lastUrl)
        assertTrue(transport.lastBody.contains("kva-voice"))
        complete(press.text)
        assertEquals(first, transport.lastHeaders["X-Kva-Action"])
        assertEquals("4219", transport.lastHeaders["X-Kva-App"])
        complete(sources(noKey, works).text)
        assertNotEquals(first, transport.lastHeaders["X-Kva-Action"])
    }

    @Test fun `when the subscription cannot, the subscription frog does not touch the key`() {
        for (state in listOf(ended, works.copy(kva = Kva(0, 200, 20 * day)), KvaState()))
            assertEquals(TextSource.NONE, sources(ownKey, state).source)
    }

    @Test fun `the key frog does the press with the person's key, whatever the subscription, and is counted`() {
        for (state in listOf(works, ended, works.copy(kva = Kva(0, 200, 20 * day)), KvaState())) {
            usage.clear()
            val press = sources(ownKey, state, frog = Frog.OWN_KEY)
            assertEquals(TextSource.OWN_KEY, press.source)
            assertSame(press.text, press.providerVoice)
            complete(press.text)
            assertEquals("https://api.example.com/v1/chat/completions", transport.lastUrl)
            assertEquals("Bearer sk-own", transport.lastHeaders["Authorization"])
            assertTrue(transport.lastBody.contains("gpt-own"))
            assertEquals(listOf(3 to 2), usage)
        }
    }

    @Test fun `the croaks of a new day are used again`() {
        val out = works.copy(kva = Kva(0, 200, 20 * day))
        assertEquals(TextSource.NONE, sources(noKey, out, now = 20 * day - 1).source)
        assertEquals(TextSource.SUBSCRIPTION, sources(noKey, out, now = 20 * day).source)
    }

    @Test fun `no key and no subscription - nobody to ask`() {
        assertEquals(TextSource.NONE, sources(noKey, KvaState()).source)
        assertEquals(TextSource.NONE, sources(noKey, ended).source)
        assertEquals(TextSource.OWN_KEY, sources(noKey.copy(baseUrl = "http://localhost:11434/v1"), ended, frog = Frog.OWN_KEY).source)
        assertEquals(TextSource.NONE, sources(ownKey, works, frog = Frog.DICTATION).source)
    }

    // --- with the phone's memory behind it ---

    private val context: Context = RuntimeEnvironment.getApplication()
    private val store = KvaStore(context.getSharedPreferences("kva_sources_test", Context.MODE_PRIVATE), { "sealed:$it" }, { it.removePrefix("sealed:") })
    private fun press(config: AiConfig, now: Long = 0, frog: Frog = Frog.KVA) = store.sources(config, now, transport, frog, gateway, 4219, Dispatchers.Unconfined)
    private fun switchedOn() = store.switchOn(KvaActivation("kvd_x", works.licence!!, works.kva!!))

    @Test fun `the count from the answer reaches the phone's memory`() {
        switchedOn()
        transport.response = chat.copy(headers = mapOf("x-kva-left" to "17", "x-kva-limit" to "200", "x-kva-reset" to "1797638400"))
        runBlocking { press(noKey).text.complete("m", "sys", "usr") }
        assertEquals(Kva(17, 200, 1_797_638_400), store.state().kva)
    }

    @Test fun `a refusal is written down, so the next press goes another way`() {
        switchedOn()
        transport.response = HttpResponse(402, """{"error":{"code":"subscription_inactive","message":"m"}}""")
        val error = runCatching { runBlocking { press(ownKey).text.complete("m", "sys", "usr") } }.exceptionOrNull()
        assertEquals(KvaProblem.ENDED, (error as AiException.Subscription).problem)
        assertEquals(TextSource.NONE, press(ownKey).source)
        assertEquals(TextSource.NONE, press(noKey).source)
    }

    @Test fun `the last croak of the day - the next press does not knock on a closed door`() {
        switchedOn()
        transport.response = HttpResponse(429, """{"error":{"code":"quota_exhausted","message":"m"}}""",
            mapOf("x-kva-left" to "0", "x-kva-limit" to "200", "x-kva-reset" to "${20 * day}"))
        runCatching { runBlocking { press(noKey).text.complete("m", "sys", "usr") } }
        assertEquals(TextSource.NONE, press(noKey, now = 19 * day).source)
        assertEquals(TextSource.SUBSCRIPTION, press(noKey, now = 20 * day + 1).source)
    }

    @Test fun `a device switched off from another one stops sending its key at once`() {
        switchedOn()
        transport.response = HttpResponse(401, """{"error":{"code":"invalid_token","message":"m"}}""")
        runCatching { runBlocking { press(noKey).text.transcribe("m", ByteArray(10), "ru") } }
        assertFalse(store.state().on)
        val calls = transport.calls
        assertEquals(TextSource.NONE, press(noKey).source)
        assertEquals(calls, transport.calls)
    }

    @Test fun `a phone that believes the subscription ended asks the server again, but not at every press`() {
        assertFalse(needsCheck(KvaState()))
        assertFalse(needsCheck(works))
        assertTrue(needsCheck(ended))
        assertFalse("out of croaks: the day's count comes back by itself", needsCheck(works.copy(kva = Kva(0, 200, 20 * day))))
        assertTrue(store.dueForCheck(now = 10_000))
        assertFalse(store.dueForCheck(now = 10_000 + 3599))
        assertTrue(store.dueForCheck(now = 10_000 + 3600))
        // a clock that was set back does not stop the checks for good
        assertTrue(store.dueForCheck(now = 5))
    }
}
