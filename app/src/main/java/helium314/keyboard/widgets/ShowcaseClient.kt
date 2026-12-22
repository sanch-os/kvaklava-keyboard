// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the showcase's server, as the keyboard talks to it
package helium314.keyboard.widgets

import helium314.keyboard.ai.HttpTransport
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

/** What became of a widget sent to the showcase. */
sealed interface SendResult {
    /** In the owner's queue. */
    data object Sent : SendResult
    /** The queue is full, or the server is not well: tomorrow. */
    data object Busy : SendResult
    /** This phone, or this network, sent enough for today. */
    data object TooMany : SendResult
    /** The file itself was not taken; [reason] is for the log, never shown as it is. */
    data class Refused(val reason: String) : SendResult
    data object Offline : SendResult

    companion object {
        const val TOO_LARGE = "too_large"
    }
}

/** Sends a widget's file to [base]; called off the main thread, as any network call. */
class ShowcaseClient(private val transport: HttpTransport, private val base: String) {
    fun send(file: String, sender: String): SendResult {
        val body = buildJsonObject { put("sender", sender); put("file", file) }.toString().toByteArray(Charsets.UTF_8)
        val response = try {
            transport.post("$base/v1/showcase", emptyMap(), "application/json", body)
        } catch (e: IOException) {
            return SendResult.Offline
        } catch (e: SecurityException) {
            return SendResult.Offline // no internet permission granted to this build
        }
        return when (response.code) {
            in 200..299 -> SendResult.Sent
            413 -> SendResult.Refused(SendResult.TOO_LARGE)
            429 -> SendResult.TooMany
            in 500..599 -> SendResult.Busy
            else -> SendResult.Refused("http_${response.code}")
        }
    }

    /** The showcase's list as text; null when the server could not be reached or did not give it. */
    fun index(): String? = get("$base/v1/showcase/index.json")

    /** The approved file of widget [id]; null when it is not there or is larger than any file the showcase takes. */
    fun file(id: Int): String? = get("$base/v1/showcase/$id.html")
        ?.takeIf { it.toByteArray(Charsets.UTF_8).size <= Showcase.MAX_FILE_BYTES }

    /** A complaint about widget [id]; true when the server took it. */
    fun report(id: Int, sender: String): Boolean {
        val body = buildJsonObject { put("sender", sender) }.toString().toByteArray(Charsets.UTF_8)
        return try {
            transport.post("$base/v1/showcase/$id/report", emptyMap(), "application/json", body).code in 200..299
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    private fun get(url: String): String? = try {
        transport.get(url, emptyMap()).takeIf { it.code == 200 }?.body
    } catch (e: IOException) {
        null
    } catch (e: SecurityException) {
        null
    }
}
