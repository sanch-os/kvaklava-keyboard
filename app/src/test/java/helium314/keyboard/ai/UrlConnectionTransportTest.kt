// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class UrlConnectionTransportTest {
    // nothing is connected here: an address of another kind is refused before the network is touched
    @Test fun `an address that is not http is a network error`() {
        for (address in listOf("ftp://example.com/v1/models", "file:///etc/hosts")) {
            try {
                UrlConnectionTransport().get(address, emptyMap())
                fail("$address was accepted")
            } catch (e: IOException) {
                // the client turns it into "no connection", as for a mistyped address
            }
            try {
                UrlConnectionTransport().post(address, emptyMap(), "application/json", ByteArray(0))
                fail("$address was accepted")
            } catch (e: IOException) {
            }
            try {
                UrlConnectionTransport().delete(address, emptyMap())
                fail("$address was accepted")
            } catch (e: IOException) {
            }
        }
    }

    /** A server on this machine that answers one request with [answer], word for word, and remembers what it was asked. */
    private class OneAnswer(answer: String) {
        private val socket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        private val asked = CompletableFuture<String>()
        val port: Int get() = socket.localPort

        init {
            Thread {
                try {
                    socket.use { server ->
                        server.accept().use { client ->
                            val head = StringBuilder()
                            val input = client.getInputStream()
                            // the requests of these tests have no body: the head ends at the first empty line
                            while (!head.endsWith("\r\n\r\n")) {
                                val byte = input.read()
                                if (byte < 0) break
                                head.append(byte.toChar())
                            }
                            client.getOutputStream().apply { write(answer.toByteArray()); flush() }
                            asked.complete(head.toString())
                        }
                    }
                } catch (e: IOException) {
                    asked.completeExceptionally(e)
                }
            }.start()
        }

        fun request(): String = asked.get(5, TimeUnit.SECONDS)
        fun requestLine(): String = request().lineSequence().first()
    }

    @Test fun `the answer carries its headers under lower-case names`() {
        val server = OneAnswer("HTTP/1.1 200 OK\r\nX-Kva-Left: 199\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}")
        val response = UrlConnectionTransport().get("http://127.0.0.1:${server.port}/v1/me", mapOf("X-Kva-App" to "4219"))
        assertEquals(200, response.code)
        assertEquals("{}", response.body)
        assertEquals("199", response.headers["x-kva-left"])
        assertEquals("GET /v1/me HTTP/1.1", server.requestLine())
        assertTrue(server.request().contains("X-Kva-App: 4219"))
    }

    @Test fun `the headers of a refusal are read too`() {
        val body = """{"error":{"code":"quota_exhausted","message":"x"}}"""
        val server = OneAnswer("HTTP/1.1 429 Too Many Requests\r\nx-kva-reset: 1797638400\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body")
        val response = UrlConnectionTransport().get("http://127.0.0.1:${server.port}/v1/me", emptyMap())
        assertEquals(429, response.code)
        assertEquals(body, response.body)
        assertEquals("1797638400", response.headers["x-kva-reset"])
    }

    @Test fun `delete is sent as DELETE and an empty answer is an empty body`() {
        val server = OneAnswer("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n")
        val response = UrlConnectionTransport().delete("http://127.0.0.1:${server.port}/v1/devices/current", mapOf("Authorization" to "Bearer t"))
        assertEquals(204, response.code)
        assertEquals("", response.body)
        assertEquals("DELETE /v1/devices/current HTTP/1.1", server.requestLine())
        assertTrue(server.request().contains("Authorization: Bearer t"))
    }
}
