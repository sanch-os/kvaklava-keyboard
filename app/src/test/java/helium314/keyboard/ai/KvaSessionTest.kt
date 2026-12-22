// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class KvaSessionTest {
    /** A gateway played by the test: each address answers what the test put there; an address without an answer is "no network". */
    private class Played : HttpTransport {
        val answers = mutableMapOf<String, HttpResponse>()
        val asked = mutableListOf<String>()
        var lastBody = ""
        private fun answer(method: String, url: String): HttpResponse {
            val request = "$method ${url.removePrefix("http://gateway.test/v1")}"
            asked += request
            return answers[request] ?: throw IOException("no route to host")
        }
        override fun post(url: String, headers: Map<String, String>, contentType: String, body: ByteArray): HttpResponse {
            lastBody = body.toString(Charsets.UTF_8)
            return answer("POST", url)
        }
        override fun get(url: String, headers: Map<String, String>) = answer("GET", url)
        override fun delete(url: String, headers: Map<String, String>) = answer("DELETE", url)
    }

    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("kva_session_test", Context.MODE_PRIVATE)
    private var canSeal = true
    private val store = KvaStore(prefs, { if (canSeal) "sealed:$it" else null }, { it.removePrefix("sealed:") })
    private val gateway = Played()
    private val session = KvaSession(KvaGateway("http://gateway.test", 4219, gateway, Dispatchers.Unconfined), store)

    private val on = """{"token":"kvd_one","licence":{"status":"active","plan":"gift","period_end":1800187200},"kva":{"left":200,"limit":200,"reset":1797638400}}"""
    private val works = KvaState("kvd_one", KvaLicence("active", "gift", 1_800_187_200), Kva(200, 200, 1_797_638_400))
    private fun refusal(status: Int, code: String) = HttpResponse(status, """{"error":{"code":"$code","message":"m"}}""")
    private fun problemOf(block: suspend () -> Unit): KvaProblem? =
        (runCatching { runBlocking { block() } }.exceptionOrNull() as? AiException.Subscription)?.problem

    private fun switchedOn() {
        gateway.answers["POST /devices"] = HttpResponse(201, on)
        runBlocking { session.switchOn("KVA-1") }
        gateway.asked.clear()
    }

    @Test fun `a code switches the phone on and the answer is written down`() {
        gateway.answers["POST /devices"] = HttpResponse(201, on)
        assertEquals(works, runBlocking { session.switchOn("  KVA-SAMP-1E00  ") })
        assertEquals(works, store.state())
        assertEquals("""{"code":"KVA-SAMP-1E00","device":"${store.installId()}"}""", gateway.lastBody)
    }

    @Test fun `five devices already - nothing is written, and a yes sends replace`() {
        gateway.answers["POST /devices"] = refusal(409, "device_limit")
        assertEquals(KvaProblem.DEVICE_LIMIT, problemOf { session.switchOn("KVA-1") })
        assertFalse(store.state().on)
        gateway.answers["POST /devices"] = HttpResponse(201, on)
        runBlocking { session.switchOn("KVA-1", replace = true) }
        assertTrue(gateway.lastBody.contains(""""replace":true"""))
        assertTrue(store.state().works)
    }

    @Test fun `a phone that cannot keep the key gives its place back to the server`() {
        canSeal = false
        gateway.answers["POST /devices"] = HttpResponse(201, on)
        gateway.answers["DELETE /devices/current"] = HttpResponse(204, "")
        val error = runCatching { runBlocking { session.switchOn("KVA-1") } }.exceptionOrNull()
        assertTrue(error is AiException.Unexpected && error.cause is KvaKeyNotKept)
        assertFalse(store.state().on)
        assertEquals(listOf("POST /devices", "DELETE /devices/current"), gateway.asked)
    }

    @Test fun `a purchase number switches the phone on, or says not yet`() {
        gateway.answers["POST /claims/redeem"] = HttpResponse(202, """{"status":"pending"}""")
        assertNull(runBlocking { session.redeem("claim-0123456789abcdefghij") })
        assertFalse(store.state().on)
        gateway.answers["POST /claims/redeem"] = HttpResponse(201, on)
        assertEquals(works, runBlocking { session.redeem("claim-0123456789abcdefghij") })
        assertEquals(works, store.state())
    }

    @Test fun `refreshing brings the low mark, the term and the count`() {
        switchedOn()
        gateway.answers["GET /config"] = HttpResponse(200, """{"min_app":0,"kva":{"limit":200,"low":7},"urls":{"site":"https://kvaklava.example","manage":"","privacy":"","terms":""}}""")
        gateway.answers["GET /me"] = HttpResponse(200, """{"licence":{"status":"grace","plan":"monthly","period_end":5},"kva":{"left":3,"limit":200,"reset":9}}""")
        val state = runBlocking { session.refresh() }
        assertEquals(KvaState("kvd_one", KvaLicence("grace", "monthly", 5), Kva(3, 200, 9), low = 7), state)
        assertEquals(state, store.state())
        assertEquals("https://kvaklava.example", store.site())
    }

    @Test fun `the server's settings failing does not stop the refresh`() {
        switchedOn()
        gateway.answers["GET /config"] = HttpResponse(500, "<html>")
        gateway.answers["GET /me"] = HttpResponse(200, """{"licence":{"status":"active","plan":"gift","period_end":5},"kva":{"left":3,"limit":200,"reset":9}}""")
        assertEquals(Kva(3, 200, 9), runBlocking { session.refresh() }.kva)
    }

    @Test fun `a phone that is not switched on asks only for the settings`() {
        gateway.answers["GET /config"] = HttpResponse(200, """{"min_app":0,"kva":{"limit":200,"low":7},"urls":{}}""")
        assertEquals(KvaState(low = 7), runBlocking { session.refresh() })
        assertEquals(listOf("GET /config"), gateway.asked)
    }

    @Test fun `refreshing a device switched off elsewhere forgets the key and is not an error`() {
        switchedOn()
        gateway.answers["GET /me"] = refusal(401, "invalid_token")
        assertFalse(runBlocking { session.refresh() }.on)
        assertFalse(store.state().on)
    }

    @Test fun `refreshing an ended subscription writes it down and is not an error`() {
        switchedOn()
        gateway.answers["GET /me"] = refusal(402, "subscription_inactive")
        val state = runBlocking { session.refresh() }
        assertTrue(state.on)
        assertFalse(state.works)
    }

    @Test fun `refreshing without a network is an error and changes nothing`() {
        switchedOn()
        val error = runCatching { runBlocking { session.refresh() } }.exceptionOrNull()
        assertTrue(error is AiException.Network)
        assertEquals(works, store.state())
    }

    @Test fun `switching off asks the server and forgets the key`() {
        switchedOn()
        gateway.answers["DELETE /devices/current"] = HttpResponse(204, "")
        runBlocking { session.switchOff() }
        assertFalse(store.state().on)
        assertEquals(listOf("DELETE /devices/current"), gateway.asked)
    }

    @Test fun `switching off a device the server has already dropped just forgets the key`() {
        switchedOn()
        gateway.answers["DELETE /devices/current"] = refusal(401, "invalid_token")
        runBlocking { session.switchOff() }
        assertFalse(store.state().on)
    }

    @Test fun `switching off without a network changes nothing, so the device does not stay counted unseen`() {
        switchedOn()
        val error = runCatching { runBlocking { session.switchOff() } }.exceptionOrNull()
        assertTrue(error is AiException.Network)
        assertEquals(works, store.state())
    }

    @Test fun `switching off a phone that is not on asks nobody`() {
        runBlocking { session.switchOff(); session.switchOffOthers(); session.forgetAll() }
        assertEquals(emptyList<String>(), gateway.asked)
    }

    @Test fun `the others are switched off and this phone stays on`() {
        switchedOn()
        gateway.answers["POST /devices/revoke-others"] = HttpResponse(204, "")
        runBlocking { session.switchOffOthers() }
        assertEquals(works, store.state())
        assertEquals(listOf("POST /devices/revoke-others"), gateway.asked)
    }

    @Test fun `deleting the data asks the server first and then forgets the key`() {
        switchedOn()
        assertTrue(runCatching { runBlocking { session.forgetAll() } }.exceptionOrNull() is AiException.Network)
        assertEquals(works, store.state())
        gateway.answers["DELETE /licence"] = HttpResponse(204, "")
        runBlocking { session.forgetAll() }
        assertFalse(store.state().on)
    }

    @Test fun `a device that is already off cannot delete the data and says so`() {
        switchedOn()
        gateway.answers["DELETE /licence"] = refusal(401, "invalid_token")
        assertEquals(KvaProblem.DEVICE_OFF, problemOf { session.forgetAll() })
        assertFalse(store.state().on)
    }
}
