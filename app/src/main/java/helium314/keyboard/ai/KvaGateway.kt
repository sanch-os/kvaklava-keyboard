// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.SocketTimeoutException

// The subscription's server ("the gateway") as the keyboard sees it. The contract is the server's contract/ folder;
// KvaContractTest replays a copy of it against this file.

const val KVA_TEXT_MODEL = "kva-fast"
const val KVA_VOICE_MODEL = "kva-voice"

private const val MAX_REPORT_TEXT = 20_000
private const val MAX_REPORT_COMMENT = 2_000
private val ERROR_CODE = Regex("[a-z0-9_]{1,40}")

private fun parseObject(body: String): JsonObject? = try {
    Json.parseToJsonElement(body) as? JsonObject
} catch (e: SerializationException) {
    null
}

private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.number(name: String): Long? = (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull()

/**
 * A refusal of the gateway as an error the panel can explain. Only `error.code` is read: the message is English
 * prose for a developer. A code this version does not know, or an answer that is not the gateway's at all
 * (a proxy's HTML page, an empty body), is a server error with nothing of the body shown.
 */
fun kvaError(response: HttpResponse): AiException {
    val code = parseObject(response.body)?.obj("error")?.text("code").orEmpty()
    val problem = kvaProblem(code)
        ?: return AiException.Server(response.code, code.takeIf(ERROR_CODE::matches).orEmpty())
    return AiException.Subscription(problem, response.headers["x-kva-reset"]?.toLongOrNull() ?: 0)
}

/**
 * Everything the gateway needs on top of an ordinary request, added to any transport:
 * the app's version, the number of the press, and on the way back the count of croaks and the refusals.
 * A refusal is thrown from here, so the client that speaks to any provider needs to know nothing of subscriptions.
 */
class KvaTransport(
    private val inner: HttpTransport,
    private val appVersion: Int,
    /** the same for every request of one press; null for requests that are not a press */
    private val action: String? = null,
    private val onKva: (Kva) -> Unit = {},
    private val onProblem: (KvaProblem) -> Unit = {},
) : HttpTransport {
    override fun post(url: String, headers: Map<String, String>, contentType: String, body: ByteArray): HttpResponse =
        read(inner.post(url, with(headers), contentType, body))

    override fun get(url: String, headers: Map<String, String>): HttpResponse = read(inner.get(url, with(headers)))

    override fun delete(url: String, headers: Map<String, String>): HttpResponse = read(inner.delete(url, with(headers)))

    private fun with(headers: Map<String, String>): Map<String, String> = buildMap {
        putAll(headers)
        put("X-Kva-App", appVersion.toString())
        if (action != null) put("X-Kva-Action", action)
    }

    private fun read(response: HttpResponse): HttpResponse {
        val left = response.headers["x-kva-left"]?.toIntOrNull()
        val limit = response.headers["x-kva-limit"]?.toIntOrNull()
        val reset = response.headers["x-kva-reset"]?.toLongOrNull()
        if (left != null && limit != null && reset != null) onKva(Kva(left, limit, reset))
        if (response.code in 200..299) return response
        val error = kvaError(response)
        if (error is AiException.Subscription) onProblem(error.problem)
        throw error
    }
}

data class KvaConfig(val minApp: Int, val limit: Int, val low: Int, val site: String, val manage: String, val privacy: String, val terms: String)
data class KvaActivation(val token: String, val licence: KvaLicence, val kva: Kva)
data class KvaAccount(val licence: KvaLicence, val kva: Kva)

/**
 * The requests about the subscription itself: switching a device on and off, how it stands, a complaint.
 * [gateway]: the address without "/v1"; empty in a build that has no subscription, and then nobody is asked.
 */
class KvaGateway(
    gateway: String,
    appVersion: Int,
    transport: HttpTransport,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val base = gateway.trim().trimEnd('/')
    private val transport = KvaTransport(transport, appVersion)

    suspend fun config(): KvaConfig {
        val json = read(ask { transport.get(url("config"), emptyMap()) })
        val kva = json.obj("kva")
        val urls = json.obj("urls")
        return KvaConfig(
            minApp = json.number("min_app")?.toInt() ?: 0,
            limit = kva?.number("limit")?.toInt() ?: throw bad(json),
            low = kva.number("low")?.toInt() ?: throw bad(json),
            site = urls?.text("site").orEmpty(),
            manage = urls?.text("manage").orEmpty(),
            privacy = urls?.text("privacy").orEmpty(),
            terms = urls?.text("terms").orEmpty(),
        )
    }

    /** [replace]: the person agreed to switch every other device of the subscription off to make room for this one. */
    suspend fun switchOn(code: String, device: String, replace: Boolean = false): KvaActivation {
        val body = buildJsonObject {
            put("code", code)
            put("device", device)
            if (replace) put("replace", true)
        }
        return activation(read(ask { transport.post(url("devices"), emptyMap(), JSON, body.toString().toByteArray()) }))
    }

    /** Null while the purchase behind [claim] has not been paid for yet: ask again in a few seconds. */
    suspend fun redeem(claim: String, device: String): KvaActivation? {
        val body = buildJsonObject { put("claim", claim); put("device", device) }
        val response = ask { transport.post(url("claims/redeem"), emptyMap(), JSON, body.toString().toByteArray()) }
        return if (response.code == 202) null else activation(read(response))
    }

    suspend fun me(token: String): KvaAccount {
        val json = read(ask { transport.get(url("me"), auth(token)) })
        return KvaAccount(licence(json) ?: throw bad(json), kva(json) ?: throw bad(json))
    }

    suspend fun switchOff(token: String) {
        ask { transport.delete(url("devices/current"), auth(token)) }
    }

    suspend fun switchOffOthers(token: String) {
        ask { transport.post(url("devices/revoke-others"), auth(token), JSON, ByteArray(0)) }
    }

    /** "Delete my data": the server forgets the devices and the purchase numbers of this subscription. */
    suspend fun forget(token: String) {
        ask { transport.delete(url("licence"), auth(token)) }
    }

    /** A complaint about an answer. It carries no key: the server does not learn whose it is. */
    suspend fun report(category: String, comment: String? = null, request: String? = null, answer: String? = null) {
        val body = buildJsonObject {
            put("category", category)
            if (comment != null) put("comment", comment.take(MAX_REPORT_COMMENT))
            if (request != null || answer != null) put("texts", buildJsonObject {
                if (request != null) put("request", request.take(MAX_REPORT_TEXT))
                if (answer != null) put("answer", answer.take(MAX_REPORT_TEXT))
            })
        }
        ask { transport.post(url("reports"), emptyMap(), JSON, body.toString().toByteArray()) }
    }

    private fun url(path: String): String {
        if (base.isEmpty()) throw AiException.Unexpected(IllegalStateException("no gateway in this build"))
        return "$base/v1/$path"
    }

    private fun auth(token: String) = mapOf("Authorization" to "Bearer $token")

    private suspend fun ask(call: () -> HttpResponse): HttpResponse = withContext(io) {
        try {
            call()
        } catch (e: SocketTimeoutException) {
            throw AiException.Timeout()
        } catch (e: IOException) {
            throw AiException.Network(e)
        } catch (e: RuntimeException) {
            throw e.asAiException()
        }
    }

    private fun read(response: HttpResponse): JsonObject =
        parseObject(response.body) ?: throw AiException.BadResponse("not the gateway's answer")

    // nothing of the body goes into the error: it may hold the device key
    private fun bad(json: JsonObject) = AiException.BadResponse("fields missing: ${json.keys.joinToString(",").take(80)}")

    private fun licence(json: JsonObject): KvaLicence? {
        val licence = json.obj("licence") ?: return null
        return KvaLicence(licence.text("status") ?: return null, licence.text("plan").orEmpty(), licence.number("period_end") ?: 0)
    }

    private fun kva(json: JsonObject): Kva? {
        val kva = json.obj("kva") ?: return null
        return Kva(kva.number("left")?.toInt() ?: return null, kva.number("limit")?.toInt() ?: return null, kva.number("reset") ?: return null)
    }

    private fun activation(json: JsonObject): KvaActivation = KvaActivation(
        json.text("token")?.takeIf { it.isNotEmpty() } ?: throw bad(json),
        licence(json) ?: throw bad(json),
        kva(json) ?: throw bad(json),
    )

    private companion object {
        const val JSON = "application/json"
    }
}

/**
 * A press done by the subscription: the same two requests as to any provider, sent to the gateway with the device key.
 * The models are the subscription's own, whatever the settings name. [action]: see [newActionId].
 */
class KvaBackend(
    gateway: String,
    token: String,
    appVersion: Int,
    action: String,
    transport: HttpTransport,
    io: CoroutineDispatcher = Dispatchers.IO,
    onKva: (Kva) -> Unit = {},
    onProblem: (KvaProblem) -> Unit = {},
) : AiBackend {
    private val client = OpenAiCompatibleClient(
        gateway.trim().trimEnd('/') + "/v1", token, KvaTransport(transport, appVersion, action, onKva, onProblem), io)

    override suspend fun complete(model: String, system: String, user: String): String = client.complete(KVA_TEXT_MODEL, system, user)

    override suspend fun transcribe(model: String, wav: ByteArray, language: String?): String =
        client.transcribe(KVA_VOICE_MODEL, wav, language)
}
