// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException

/** What the controller needs from a model provider. */
interface AiBackend {
    suspend fun complete(model: String, system: String, user: String): String
    suspend fun transcribe(model: String, wav: ByteArray, language: String?): String
    /** [complete] with a picture the model is shown beside the words; a backend that cannot show one says so */
    suspend fun completeWithImage(model: String, system: String, user: String, image: ByteArray, type: String): String =
        throw AiException.BadResponse("this backend sends no pictures")
}

/**
 * Talks to any service that implements the OpenAI REST shape:
 * OpenAI, OpenRouter, Groq, Gemini and Anthropic compatibility endpoints, Ollama, LM Studio.
 */
class OpenAiCompatibleClient(
    baseUrl: String,
    private val apiKey: String,
    private val transport: HttpTransport,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** called after every answered chat request with the tokens the provider reports (0 when it reports none) */
    private val onUsage: (inputTokens: Int, outputTokens: Int) -> Unit = { _, _ -> },
) : AiBackend {

    // people paste the address of one endpoint as often as the base address
    private val baseUrl = baseUrl.trim().trimEnd('/')
        .removeSuffix("/chat/completions").removeSuffix("/models").trimEnd('/')

    override suspend fun complete(model: String, system: String, user: String): String = chat(model, system, JsonPrimitive(user))

    // the shape every OpenAI-compatible service with pictures takes: the words and the picture as parts of one message
    override suspend fun completeWithImage(model: String, system: String, user: String, image: ByteArray, type: String): String =
        chat(model, system, buildJsonArray {
            add(buildJsonObject { put("type", "text"); put("text", user) })
            add(buildJsonObject {
                put("type", "image_url")
                put("image_url", buildJsonObject { put("url", "data:$type;base64," + java.util.Base64.getEncoder().encodeToString(image)) })
            })
        })

    private suspend fun chat(model: String, system: String, user: kotlinx.serialization.json.JsonElement): String {
        val body = buildJsonObject {
            put("model", model)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", system) })
                add(buildJsonObject { put("role", "user"); put("content", user) })
            })
        }
        val json = request { transport.post("$baseUrl/chat/completions", authHeaders(), "application/json", body.toString().toByteArray()) }
        val usage = json["usage"] as? JsonObject
        onUsage(
            (usage?.get("prompt_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
            (usage?.get("completion_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
        )
        val content = (json["choices"] as? JsonArray)?.firstOrNull()
            ?.let { (it as? JsonObject)?.get("message") as? JsonObject }
            ?.get("content")
        return contentText(content)?.takeIf { it.isNotBlank() }
            ?: throw AiException.BadResponse("no text in the answer")
    }

    override suspend fun transcribe(model: String, wav: ByteArray, language: String?): String {
        val boundary = "aiklava-${System.nanoTime()}"
        val body = ByteArrayOutputStream().apply {
            fun field(name: String, value: String) =
                write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray())
            field("model", model)
            field("response_format", "json")
            if (!language.isNullOrBlank()) field("language", language)
            write(("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\n" +
                    "Content-Type: audio/wav\r\n\r\n").toByteArray())
            write(wav)
            write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()
        val json = request {
            transport.post("$baseUrl/audio/transcriptions", authHeaders(), "multipart/form-data; boundary=$boundary", body)
        }
        return (json["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            ?: throw AiException.BadResponse("no text in the transcription")
    }

    /** Models that can answer a chat request, by name; speech, image and embedding models are left out. */
    suspend fun listModels(): List<String> {
        val response = requestRaw { transport.get("$baseUrl/models", authHeaders() + modelListHeaders()) }
        // OpenAI and most others: {"data":[{"id":…}]}; some send {"models":[{"name":…}]} or a bare list
        val root = try { json.parseToJsonElement(response) } catch (e: SerializationException) { null }
        val list = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["data"] ?: root["models"]) as? JsonArray
            else -> null
        } ?: throw AiException.BadResponse(response.take(MAX_DETAIL))
        return list.mapNotNull { entry ->
            when (entry) {
                is JsonPrimitive -> entry.content
                is JsonObject -> ((entry["id"] ?: entry["name"]) as? JsonPrimitive)?.content
                else -> null
            }
        }.map { it.removePrefix("models/") }.filter(::isChatModel).distinct().sorted()
    }

    // Anthropic's model list wants its own headers, although its chat endpoint takes the usual ones
    private fun modelListHeaders(): Map<String, String> =
        if (apiKey.isNotBlank() && baseUrl.startsWith("https://api.anthropic.com/"))
            mapOf("x-api-key" to apiKey.trim(), "anthropic-version" to "2023-06-01")
        else emptyMap()

    private fun authHeaders(): Map<String, String> =
        if (apiKey.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer ${apiKey.trim()}")

    private suspend fun request(call: () -> HttpResponse): JsonObject {
        val body = requestRaw(call)
        return parseObject(body) ?: throw AiException.BadResponse(body.take(MAX_DETAIL))
    }

    private suspend fun requestRaw(call: () -> HttpResponse): String {
        // local servers (Ollama, LM Studio) run without a key; cleartext is only allowed for local hosts anyway
        if (apiKey.isBlank() && !baseUrl.startsWith("http://")) throw AiException.NoApiKey()
        val response = withContext(io) {
            try {
                call()
            } catch (e: SocketTimeoutException) {
                throw AiException.Timeout()
            } catch (e: IOException) {
                throw AiException.Network(e)
            } catch (e: RuntimeException) {
                // the network code of a phone also fails in ways no documentation lists
                throw e.asAiException()
            }
        }
        if (response.code !in 200..299) throw errorFor(response)
        return response.body
    }

    private fun errorFor(response: HttpResponse): AiException = when (response.code) {
        401, 403 -> AiException.Unauthorized()
        429 -> AiException.RateLimited()
        else -> AiException.Server(response.code, errorDetail(response.body))
    }

    private fun errorDetail(body: String): String {
        val error = parseObject(body)?.get("error")
        val message = when (error) {
            is JsonObject -> (error["message"] as? JsonPrimitive)?.content
            is JsonPrimitive -> error.content
            else -> null
        }
        return (message ?: body).take(MAX_DETAIL)
    }

    private fun parseObject(body: String): JsonObject? = try {
        json.parseToJsonElement(body) as? JsonObject
    } catch (e: SerializationException) {
        null
    }

    /** Providers send content either as a plain string or as a list of typed parts. */
    private fun contentText(content: JsonElement?): String? = when (content) {
        is JsonPrimitive -> content.content.takeIf { content.isString }
        is JsonArray -> content.mapNotNull { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.content }
            .joinToString("").takeIf { it.isNotEmpty() }
        else -> null
    }

    private companion object {
        const val MAX_DETAIL = 200
        val json = Json { ignoreUnknownKeys = true }
    }
}

private val NOT_CHAT = listOf(
    "whisper", "tts", "embed", "dall-e", "imagen", "image", "moderation", "rerank", "transcribe", "speech", "veo", "sora", "aqa", "guard",
)

/** Picking one of these as the chat model can only end in an error, so the list does not offer them. */
internal fun isChatModel(id: String): Boolean = NOT_CHAT.none { id.contains(it, ignoreCase = true) }
