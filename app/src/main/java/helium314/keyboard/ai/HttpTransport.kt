// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** [headers]: the names in lower case, the first value of each. */
data class HttpResponse(val code: Int, val body: String, val headers: Map<String, String> = emptyMap())

/** The only place the keyboard touches the network; faked in tests. */
interface HttpTransport {
    fun post(url: String, headers: Map<String, String>, contentType: String, body: ByteArray): HttpResponse
    fun get(url: String, headers: Map<String, String>): HttpResponse
    fun delete(url: String, headers: Map<String, String>): HttpResponse
}

class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 60_000,
) : HttpTransport {

    override fun post(url: String, headers: Map<String, String>, contentType: String, body: ByteArray): HttpResponse {
        val connection = open(url, headers)
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", contentType)
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            return read(connection)
        } finally {
            connection.disconnect()
        }
    }

    override fun get(url: String, headers: Map<String, String>): HttpResponse = bodiless("GET", url, headers)

    override fun delete(url: String, headers: Map<String, String>): HttpResponse = bodiless("DELETE", url, headers)

    private fun bodiless(method: String, url: String, headers: Map<String, String>): HttpResponse {
        val connection = open(url, headers)
        try {
            connection.requestMethod = method
            return read(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String, headers: Map<String, String>): HttpURLConnection {
        // ftp:, file: and the like open a connection of another kind; nothing has been sent at this point
        val connection = URL(url).openConnection() as? HttpURLConnection ?: throw IOException("not an http(s) address")
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.setRequestProperty("Accept", "application/json")
        headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        return connection
    }

    private fun read(connection: HttpURLConnection): HttpResponse {
        val code = connection.responseCode
        // errorStream is null when the server sent an error status without a body
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        // the status line comes in this map too, under no name
        val headers = buildMap {
            connection.headerFields.forEach { (name, values) ->
                if (name != null && values.isNotEmpty()) putIfAbsent(name.lowercase(), values.first())
            }
        }
        return HttpResponse(code, body, headers)
    }
}
