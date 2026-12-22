// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class FakeTransport(var response: HttpResponse = HttpResponse(200, "{}")) : HttpTransport {
    var failure: Exception? = null
    var lastMethod = ""
    var lastUrl = ""
    var lastHeaders = emptyMap<String, String>()
    var lastContentType = ""
    var lastBody = ""
    var calls = 0

    override fun post(url: String, headers: Map<String, String>, contentType: String, body: ByteArray): HttpResponse {
        record("POST", url, headers)
        lastContentType = contentType
        lastBody = body.toString(Charsets.ISO_8859_1)
        return response
    }

    override fun get(url: String, headers: Map<String, String>): HttpResponse {
        record("GET", url, headers)
        return response
    }

    override fun delete(url: String, headers: Map<String, String>): HttpResponse {
        record("DELETE", url, headers)
        return response
    }

    private fun record(method: String, url: String, headers: Map<String, String>) {
        calls++
        lastMethod = method
        lastUrl = url
        lastHeaders = headers
        failure?.let { throw it }
    }
}

class OpenAiCompatibleClientTest {
    private val transport = FakeTransport()

    private fun client(baseUrl: String = "https://api.example.com/v1/", key: String = "sk-test") =
        OpenAiCompatibleClient(baseUrl, key, transport, Dispatchers.Unconfined)

    private fun answer(content: String) = HttpResponse(200, """{"choices":[{"message":{"role":"assistant","content":$content}}]}""")

    private inline fun <reified T : AiException> assertFails(block: () -> Unit): T {
        try {
            block()
        } catch (e: AiException) {
            assertTrue("expected ${T::class.simpleName}, got $e", e is T)
            return e as T
        }
        fail("expected ${T::class.simpleName}")
        throw AssertionError()
    }

    @Test fun `complete posts to chat completions with bearer key`() = runBlocking {
        transport.response = answer("\"Привет\"")
        val result = client().complete("model-x", "sys", "usr")
        assertEquals("Привет", result)
        assertEquals("https://api.example.com/v1/chat/completions", transport.lastUrl)
        assertEquals("Bearer sk-test", transport.lastHeaders["Authorization"])
        assertEquals("application/json", transport.lastContentType)
        assertTrue(transport.lastBody.contains("\"model\":\"model-x\""))
        assertTrue(transport.lastBody.contains("\"role\":\"system\""))
        assertTrue(transport.lastBody.contains("\"role\":\"user\""))
        assertFalse(transport.lastBody.contains("temperature"))
    }

    @Test fun `a picture goes with the words as an image part`() = runBlocking {
        transport.response = answer("\"ok\"")
        assertEquals("ok", client().completeWithImage("m", "sys", "usr", byteArrayOf(1, 2, 3), "image/jpeg"))
        assertTrue(transport.lastBody.contains("\"type\":\"image_url\""))
        assertTrue(transport.lastBody.contains("data:image/jpeg;base64,AQID"))
        assertTrue(transport.lastBody.contains("\"text\":\"usr\""))
    }

    @Test fun `content given as parts is joined`() = runBlocking {
        transport.response = answer("""[{"type":"text","text":"Hel"},{"type":"text","text":"lo"}]""")
        assertEquals("Hello", client().complete("m", "s", "u"))
    }

    @Test fun `empty choices is a bad response`() {
        transport.response = HttpResponse(200, """{"choices":[]}""")
        assertFails<AiException.BadResponse> { runBlocking { client().complete("m", "s", "u") } }
    }

    @Test fun `html instead of json is a bad response`() {
        transport.response = HttpResponse(200, "<html>captive portal</html>")
        assertFails<AiException.BadResponse> { runBlocking { client().complete("m", "s", "u") } }
    }

    @Test fun `status codes map to errors`() {
        transport.response = HttpResponse(401, "")
        assertFails<AiException.Unauthorized> { runBlocking { client().complete("m", "s", "u") } }
        transport.response = HttpResponse(403, "")
        assertFails<AiException.Unauthorized> { runBlocking { client().complete("m", "s", "u") } }
        transport.response = HttpResponse(429, "")
        assertFails<AiException.RateLimited> { runBlocking { client().complete("m", "s", "u") } }
        transport.response = HttpResponse(500, """{"error":{"message":"model overloaded"}}""")
        val server = assertFails<AiException.Server> { runBlocking { client().complete("m", "s", "u") } }
        assertEquals(500, server.code)
        assertEquals("model overloaded", server.detail)
    }

    @Test fun `missing key fails without touching the network`() {
        assertFails<AiException.NoApiKey> { runBlocking { client(key = " ").complete("m", "s", "u") } }
        assertEquals(0, transport.calls)
    }

    @Test fun `local server works without a key`() = runBlocking {
        transport.response = answer("\"ok\"")
        assertEquals("ok", client(baseUrl = "http://10.0.2.2:11434/v1", key = "").complete("m", "s", "u"))
        assertFalse(transport.lastHeaders.containsKey("Authorization"))
    }

    @Test fun `transport failures map to errors`() {
        transport.failure = SocketTimeoutException("slow")
        assertFails<AiException.Timeout> { runBlocking { client().complete("m", "s", "u") } }
        transport.failure = IOException("no route")
        assertFails<AiException.Network> { runBlocking { client().complete("m", "s", "u") } }
    }

    @Test fun `a transport failure nobody foresaw is an error to show, never a crash`() {
        transport.failure = IllegalStateException("broken network stack")
        assertFails<AiException.Unexpected> { runBlocking { client().complete("m", "s", "u") } }
        assertFails<AiException.Unexpected> { runBlocking { client().listModels() } }
        assertFails<AiException.Unexpected> { runBlocking { client().transcribe("m", ByteArray(4), "ru") } }
    }

    @Test fun `listModels reads ids`() = runBlocking {
        transport.response = HttpResponse(200, """{"data":[{"id":"b-model"},{"id":"a-model"}]}""")
        assertEquals(listOf("a-model", "b-model"), client().listModels())
        assertEquals("https://api.example.com/v1/models", transport.lastUrl)
    }

    @Test fun `listModels leaves out models that cannot chat`() = runBlocking {
        transport.response = HttpResponse(200, """{"data":[{"id":"gpt-4o"},{"id":"whisper-1"},{"id":"text-embedding-3-small"},{"id":"tts-1"},{"id":"dall-e-3"}]}""")
        assertEquals(listOf("gpt-4o"), client().listModels())
    }

    @Test fun `listModels reads other shapes`() = runBlocking {
        transport.response = HttpResponse(200, """{"models":[{"name":"models/gemini-2.5-flash"}]}""")
        assertEquals(listOf("gemini-2.5-flash"), client().listModels())
        transport.response = HttpResponse(200, """["one","two"]""")
        assertEquals(listOf("one", "two"), client().listModels())
    }

    @Test fun `listModels says so when the answer is not a list`() {
        transport.response = HttpResponse(200, "<html>not json</html>")
        assertFails<AiException.BadResponse> { runBlocking { client().listModels() } }
    }

    @Test fun `a pasted endpoint address still works`() = runBlocking {
        transport.response = HttpResponse(200, """{"data":[{"id":"m"}]}""")
        OpenAiCompatibleClient("https://api.example.com/v1/chat/completions/", "key", transport, Dispatchers.Unconfined).listModels()
        assertEquals("https://api.example.com/v1/models", transport.lastUrl)
    }

    @Test fun `anthropic model list gets its own headers`() = runBlocking {
        transport.response = HttpResponse(200, """{"data":[{"id":"claude-haiku-5-5"}]}""")
        OpenAiCompatibleClient("https://api.anthropic.com/v1", "key", transport, Dispatchers.Unconfined).listModels()
        assertEquals("key", transport.lastHeaders["x-api-key"])
        assertEquals("2023-06-01", transport.lastHeaders["anthropic-version"])
    }

    @Test fun `transcribe sends multipart audio`() = runBlocking {
        transport.response = HttpResponse(200, """{"text":" привет мир "}""")
        val text = client().transcribe("whisper-x", byteArrayOf(1, 2, 3), "ru")
        assertEquals("привет мир", text)
        assertEquals("https://api.example.com/v1/audio/transcriptions", transport.lastUrl)
        assertTrue(transport.lastContentType.startsWith("multipart/form-data; boundary="))
        assertTrue(transport.lastBody.contains("name=\"model\"\r\n\r\nwhisper-x"))
        assertTrue(transport.lastBody.contains("name=\"language\"\r\n\r\nru"))
        assertTrue(transport.lastBody.contains("filename=\"audio.wav\""))
    }
}
