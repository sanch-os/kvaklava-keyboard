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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * The samples in src/test/resources/kva-contract are copies of the server's contract/ folder: what the two sides
 * agreed to say to each other. Each is replayed here: the keyboard must ask exactly what the sample asks,
 * and must read the sample's answer.
 */
class KvaContractTest {
    private val gatewayUrl = "http://gateway.test"

    private class Sample(val name: String) {
        val root: JsonObject = Json.parseToJsonElement(File(FOLDER, "$name.json").readText()).jsonObject
        val request: JsonObject get() = root["request"]!!.jsonObject
        val response: JsonObject get() = root["response"]!!.jsonObject
        fun requestHeader(name: String): String? = (request["headers"] as? JsonObject)?.get(name)?.jsonPrimitive?.content
        val appVersion: Int get() = requestHeader("x-kva-app")!!.toInt()
        val token: String get() = requestHeader("authorization")!!.removePrefix("Bearer ")
        val action: String get() = requestHeader("x-kva-action")!!
        fun asked(vararg path: String): String =
            path.fold(request["json"]!!) { at, key -> at.jsonObject[key]!! }.jsonPrimitive.content
    }

    /** Answers with the sample's answer and keeps what it was asked. */
    private class Replay(val sample: Sample) : HttpTransport {
        var method = ""
        var url = ""
        var headers = emptyMap<String, String>()
        var body = ""
        var calls = 0

        override fun post(url: String, headers: Map<String, String>, contentType: String, body: ByteArray): HttpResponse {
            this.body = body.toString(Charsets.ISO_8859_1)
            return answer("POST", url, headers + ("content-type" to contentType))
        }

        override fun get(url: String, headers: Map<String, String>) = answer("GET", url, headers)
        override fun delete(url: String, headers: Map<String, String>) = answer("DELETE", url, headers)

        private fun answer(method: String, url: String, headers: Map<String, String>): HttpResponse {
            calls++
            this.method = method
            this.url = url
            this.headers = headers.mapKeys { it.key.lowercase() }
            val response = sample.response
            return HttpResponse(
                response["status"]!!.jsonPrimitive.content.toInt(),
                response["json"]?.toString().orEmpty(),
                (response["headers"] as? JsonObject).orEmpty().mapValues { it.value.jsonPrimitive.content },
            )
        }

        /** The keyboard asked what the sample asks: the same address, every header of the sample, the same body. */
        fun assertAsked() {
            val request = sample.request
            assertEquals(sample.name, 1, calls)
            assertEquals(sample.name, request["method"]!!.jsonPrimitive.content, method)
            assertEquals(sample.name, "http://gateway.test" + request["path"]!!.jsonPrimitive.content, url)
            (request["headers"] as? JsonObject).orEmpty().forEach { (name, value) ->
                val sent = headers[name]
                if (name == "content-type") assertTrue("${sample.name}: $sent", sent!!.startsWith(value.jsonPrimitive.content))
                else assertEquals("${sample.name}: $name", value.jsonPrimitive.content, sent)
            }
            // a header the sample does not have must not carry the device key by another door
            if (sample.requestHeader("authorization") == null) assertNull(sample.name, headers["authorization"])
            if (sample.requestHeader("x-kva-action") == null) assertNull(sample.name, headers["x-kva-action"])
            request["json"]?.let { assertEquals(sample.name, it, Json.parseToJsonElement(body.toByteArray(Charsets.ISO_8859_1).toString(Charsets.UTF_8))) }
            (request["form"] as? JsonObject)?.forEach { (name, value) ->
                assertTrue("${sample.name}: form field $name", body.contains("name=\"$name\"\r\n\r\n${value.jsonPrimitive.content}\r\n"))
            }
            if (request["form"] != null) {
                assertTrue(sample.name, headers["content-type"]!!.startsWith("multipart/form-data; boundary="))
                assertTrue(sample.name, body.contains("name=\"file\"; filename=\""))
            }
        }
    }

    private fun gateway(replay: Replay) = KvaGateway(gatewayUrl, replay.sample.appVersion, replay, Dispatchers.Unconfined)

    private fun backend(replay: Replay, seen: MutableList<Kva> = mutableListOf(), problems: MutableList<KvaProblem> = mutableListOf()) =
        KvaBackend(gatewayUrl, replay.sample.token, replay.sample.appVersion, replay.sample.action, replay, Dispatchers.Unconfined,
            onKva = { seen += it }, onProblem = { problems += it })

    private fun wav(seconds: Int) = ByteArray(44 + seconds * 32_000)

    private val activation = KvaActivation(
        "kvd_SAMPLEsampleSAMPLEsampleSAMPLEsampleSAMPLEs", KvaLicence("active", "gift", 1_800_187_200), Kva(200, 200, 1_797_638_400))

    /** Asks what the sample asks, through the keyboard's own client; whatever comes back is the caller's to judge. */
    private fun replay(name: String, seen: MutableList<Kva> = mutableListOf(), problems: MutableList<KvaProblem> = mutableListOf()): Pair<Replay, Result<Any?>> {
        val sample = Sample(name)
        val replay = Replay(sample)
        val request = sample.request
        val path = request["path"]!!.jsonPrimitive.content
        val method = request["method"]!!.jsonPrimitive.content
        val result = runCatching<Any?> {
            runBlocking {
                when ("$method $path") {
                    "GET /v1/config" -> gateway(replay).config()
                    "POST /v1/devices" -> gateway(replay).switchOn(sample.asked("code"), sample.asked("device"),
                        replace = (request["json"]!!.jsonObject["replace"] as? JsonPrimitive)?.content == "true")
                    "POST /v1/claims/redeem" -> gateway(replay).redeem(sample.asked("claim"), sample.asked("device"))
                    "GET /v1/me" -> gateway(replay).me(sample.token)
                    "DELETE /v1/devices/current" -> gateway(replay).switchOff(sample.token)
                    "POST /v1/devices/revoke-others" -> gateway(replay).switchOffOthers(sample.token)
                    "DELETE /v1/licence" -> gateway(replay).forget(sample.token)
                    "POST /v1/reports" -> gateway(replay).report(sample.asked("category"), sample.asked("comment"),
                        sample.asked("texts", "request"), sample.asked("texts", "answer"))
                    "POST /v1/audio/transcriptions" -> backend(replay, seen, problems).transcribe(
                        "whatever-the-settings-say", wav(request["wav_seconds"]!!.jsonPrimitive.content.toInt()), "ru")
                    "POST /v1/chat/completions" -> {
                        val messages = request["json"]!!.jsonObject["messages"] as JsonArray
                        // a malformed request cannot be asked through the client at all: it always sends both messages
                        if (messages.isEmpty()) return@runBlocking NOT_ASKABLE
                        backend(replay, seen, problems).complete("gpt-of-the-settings",
                            messages[0].jsonObject["content"]!!.jsonPrimitive.content, messages[1].jsonObject["content"]!!.jsonPrimitive.content)
                    }
                    "GET /v1/nothing" -> return@runBlocking NOT_ASKABLE // an address that does not exist
                    else -> fail("$name: nothing in the keyboard asks $method $path")
                }
            }
        }
        if (result.getOrNull() != NOT_ASKABLE) replay.assertAsked()
        return replay to result
    }

    private fun answer(name: String, seen: MutableList<Kva> = mutableListOf()): Any? = replay(name, seen).second.getOrThrow()
    private fun refusal(name: String, seen: MutableList<Kva> = mutableListOf(), problems: MutableList<KvaProblem> = mutableListOf()): Throwable =
        replay(name, seen, problems).second.exceptionOrNull() ?: throw AssertionError("$name was not refused")

    @Test fun `config`() = assertEquals(KvaConfig(0, 200, 20, "", "", "", ""), answer("config"))

    @Test fun `a code switches a device on`() = assertEquals(activation, answer("devices-created"))

    @Test fun `yes to switching the others off sends replace`() = assertEquals(activation, answer("devices-replaced"))

    @Test fun `a purchase number switches a device on`() =
        assertEquals(activation.copy(licence = KvaLicence("active", "monthly", 1_800_187_200)), answer("claim-device"))

    @Test fun `a purchase not paid yet is not an error`() = assertNull(answer("claim-pending"))

    @Test fun `me`() = assertEquals(KvaAccount(activation.licence, activation.kva), answer("me"))

    @Test fun `a device switches itself off`() = assertEquals(Unit, answer("device-off"))

    @Test fun `a device switches the others off`() = assertEquals(Unit, answer("devices-others-off"))

    @Test fun `delete my data`() = assertEquals(Unit, answer("licence-forgotten"))

    @Test fun `a piece of a recording becomes words, and the count comes with them`() {
        val seen = mutableListOf<Kva>()
        assertEquals("проба связи", answer("transcription", seen))
        assertEquals(listOf(Kva(199, 200, 1_797_638_400)), seen)
    }

    @Test fun `the text is changed by the subscription's model, whatever model the settings name`() {
        val seen = mutableListOf<Kva>()
        assertEquals("Проба: Исправь ошибки: превет мир", answer("completion", seen))
        assertEquals(listOf(Kva(199, 200, 1_797_638_400)), seen)
    }

    @Test fun `a complaint with the texts`() = assertEquals(Unit, answer("report"))

    @Test fun `a complaint without the texts carries only its kind`() {
        val replay = Replay(Sample("report"))
        runBlocking { gateway(replay).report("offensive") }
        assertEquals("""{"category":"offensive"}""", replay.body)
        assertNull(replay.headers["authorization"])
    }

    @Test fun `the texts of a complaint are cut to what the server takes`() {
        val replay = Replay(Sample("report"))
        runBlocking { gateway(replay).report("other", "c".repeat(3_000), "r".repeat(30_000), "a".repeat(20_001)) }
        val sent = Json.parseToJsonElement(replay.body).jsonObject
        assertEquals(2_000, sent["comment"]!!.jsonPrimitive.content.length)
        assertEquals(20_000, sent["texts"]!!.jsonObject["request"]!!.jsonPrimitive.content.length)
        assertEquals(20_000, sent["texts"]!!.jsonObject["answer"]!!.jsonPrimitive.content.length)
    }

    @Test fun `every refusal of the contract is an error in the keyboard's words`() {
        val expected = mapOf(
            "device_limit" to DEVICE_LIMIT, "fair_use" to FAIR_USE, "invalid_code" to NO_SUCH_CODE, "invalid_token" to DEVICE_OFF,
            "paused" to PAUSED, "quota_exhausted" to KVA_OUT, "rate_limited" to TOO_OFTEN, "subscription_inactive" to ENDED,
            "too_large" to TOO_LONG, "update_required" to UPDATE, "upstream_unavailable" to MODEL_DOWN,
        )
        expected.forEach { (name, problem) ->
            val problems = mutableListOf<KvaProblem>()
            val (replay, result) = replay("error-$name", problems = problems)
            assertEquals(name, problem, (result.exceptionOrNull() as AiException.Subscription).problem)
            // a press is refused in the middle of the keyboard's work: whoever keeps the state hears of it at once
            val press = replay.url.endsWith("/chat/completions") || replay.url.endsWith("/audio/transcriptions")
            assertEquals(name, if (press) listOf(problem) else emptyList(), problems)
        }
        val internal = refusal("error-internal") as AiException.Server
        assertEquals(500, internal.code)
        assertEquals("internal", internal.detail)
    }

    @Test fun `no croaks left says when they come back and sets the count to zero`() {
        val seen = mutableListOf<Kva>()
        val error = refusal("error-quota_exhausted", seen) as AiException.Subscription
        assertEquals(1_797_638_400, error.resetAt)
        assertEquals(listOf(Kva(0, 1, 1_797_638_400)), seen)
    }

    @Test fun `an answer that is not the gateway's is still an error in words`() {
        val html = kvaError(HttpResponse(502, "<html>Bad gateway</html>")) as AiException.Server
        assertEquals(502, html.code)
        assertEquals("", html.detail)
        // an unknown code is shown as it is, the message never: only the code is part of the contract
        assertEquals("brand_new", (kvaError(HttpResponse(418, """{"error":{"code":"brand_new","message":"secret words"}}""")) as AiException.Server).detail)
        assertEquals("", (kvaError(HttpResponse(500, "")) as AiException.Server).detail)
        assertEquals("", (kvaError(HttpResponse(500, """{"error":"plain"}""")) as AiException.Server).detail)
        assertEquals("", (kvaError(HttpResponse(500, """{"error":{"code":"<b>not a code</b>"}}""")) as AiException.Server).detail)
        assertEquals("invalid_request", (kvaError(HttpResponse(400, """{"error":{"code":"invalid_request","message":"m"}}""")) as AiException.Server).detail)
        assertEquals("not_found", (kvaError(HttpResponse(404, """{"error":{"code":"not_found","message":"m"}}""")) as AiException.Server).detail)
    }

    private class Fixed(val response: HttpResponse? = null, val failure: Exception? = null) : HttpTransport {
        var calls = 0
        private fun answer(): HttpResponse { calls++; failure?.let { throw it }; return response!! }
        override fun post(url: String, headers: Map<String, String>, contentType: String, body: ByteArray) = answer()
        override fun get(url: String, headers: Map<String, String>) = answer()
        override fun delete(url: String, headers: Map<String, String>) = answer()
    }

    private fun failureOf(transport: HttpTransport, ask: suspend KvaGateway.() -> Any?): Throwable? =
        runCatching { runBlocking { KvaGateway(gatewayUrl, 4219, transport, Dispatchers.Unconfined).ask() } }.exceptionOrNull()

    @Test fun `a success the keyboard cannot read is a bad response`() {
        for (body in listOf("{}", "", "<html>", """{"token":"kvd_x"}""", """{"token":"","licence":{"status":"active","plan":"gift","period_end":1},"kva":{"left":1,"limit":1,"reset":1}}""")) {
            assertTrue(body, failureOf(Fixed(HttpResponse(201, body))) { switchOn("KVA-1", "install-0123456789abcdef") } is AiException.BadResponse)
            assertTrue(body, failureOf(Fixed(HttpResponse(201, body))) { redeem("claim-0123456789abcdefghij", "install-0123456789abcdef") } is AiException.BadResponse)
        }
        assertTrue(failureOf(Fixed(HttpResponse(200, "{}"))) { me("kvd_x") } is AiException.BadResponse)
        assertTrue(failureOf(Fixed(HttpResponse(200, "[]"))) { config() } is AiException.BadResponse)
    }

    @Test fun `no network is a network error, a slow one a timeout`() {
        assertTrue(failureOf(Fixed(failure = IOException("no route"))) { me("kvd_x") } is AiException.Network)
        assertTrue(failureOf(Fixed(failure = SocketTimeoutException())) { switchOff("kvd_x") } is AiException.Timeout)
        assertTrue(failureOf(Fixed(failure = IllegalStateException("odd"))) { config() } is AiException.Unexpected)
    }

    @Test fun `a build without a gateway asks nobody`() {
        val transport = Fixed(HttpResponse(200, "{}"))
        val error = runCatching { runBlocking { KvaGateway("", 4219, transport, Dispatchers.Unconfined).config() } }.exceptionOrNull()
        assertTrue(error is AiException.Unexpected)
        assertEquals(0, transport.calls)
    }

    @Test fun `every sample of the contract is either replayed here or named as not the keyboard's`() {
        // these three are asked by the web site, never by the keyboard
        val notOurs = setOf("claim-code", "models", "restore")
        val names = File(FOLDER).listFiles { file -> file.extension == "json" }!!.map { it.nameWithoutExtension }.toSet()
        assertTrue("the samples are missing", names.size >= 29)
        assertTrue(names.containsAll(notOurs))
        // a new sample in the folder is replayed too: if the keyboard has no way to ask it, replay() fails by name
        val notAskable = (names - notOurs).filter { replay(it).second.getOrNull() == NOT_ASKABLE }
        // two refusals the keyboard cannot bring about; their answers are still read
        assertEquals(listOf("error-invalid_request", "error-not_found"), notAskable.sorted())
        for (name in notAskable) {
            val response = Sample(name).response
            val error = kvaError(HttpResponse(response["status"]!!.jsonPrimitive.content.toInt(), response["json"].toString())) as AiException.Server
            assertEquals(name.removePrefix("error-"), error.detail)
        }
    }

    private companion object {
        const val FOLDER = "src/test/resources/kva-contract"
        const val NOT_ASKABLE = "not askable"
    }
}
