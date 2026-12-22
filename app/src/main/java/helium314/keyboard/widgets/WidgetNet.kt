// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: what goes out of the phone for a widget: a web address read, a picture fetched, a question to the model

package helium314.keyboard.widgets

import android.content.ClipDescription
import android.content.Context
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import helium314.keyboard.ai.AiBackend
import helium314.keyboard.ai.AiConfig
import helium314.keyboard.ai.AiPrefs
import helium314.keyboard.ai.Frog
import helium314.keyboard.ai.KvaBackend
import helium314.keyboard.ai.KvaBuild
import helium314.keyboard.ai.KvaState
import helium314.keyboard.ai.OpenAiCompatibleClient
import helium314.keyboard.ai.TextSource
import helium314.keyboard.ai.UrlConnectionTransport
import helium314.keyboard.ai.asAiException
import helium314.keyboard.ai.hasOwnModel
import helium314.keyboard.ai.kvaNow
import helium314.keyboard.ai.kvaStore
import helium314.keyboard.ai.newActionId
import helium314.keyboard.ai.pickedFrog
import helium314.keyboard.ai.widgetTextSource
import helium314.keyboard.latin.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Everything here leaves the phone or costs the person something, so each call is counted: so many reads a
 * minute, so many questions a minute and a day. The keyboard does the reading, not the page, so a widget
 * without the person's "yes" has no network at all.
 */
internal object WidgetNet {
    private const val MAX_FETCH = 500_000
    private const val MAX_IMAGE = 8_000_000

    /** how often each widget called out lately; kept past closing, so reopening is no way round it */
    private val limits = mutableMapOf<KeyboardWidget, RateLimit>()

    private fun limit(widget: KeyboardWidget) = synchronized(limits) { limits.getOrPut(widget) { RateLimit(WidgetRules.FETCHES_PER_MINUTE) } }

    /** requests to the model in the last minute, per widget; the day's count is kept by [WidgetAccess] */
    private val askLimits = mutableMapOf<KeyboardWidget, RateLimit>()

    private fun askLimit(widget: KeyboardWidget) = askLimits.getOrPut(widget) { RateLimit(WidgetRules.ASKS_PER_MINUTE) }

    /** requests to the model run here; an answer for a widget closed meanwhile finds no page and is dropped */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Reads a web address for an allowed widget and hands the text to the page's function [callback] as
     * {ok, status, text, error}. Only https, only reading (GET), only out in the internet ([openPublic]), at most
     * [MAX_FETCH] bytes. Called on the page's thread.
     */
    fun fetch(widget: KeyboardWidget, url: String, callback: String) {
        fun answer(ok: Boolean, status: Int, text: String, error: String? = null) =
            WidgetHost.call(widget, callback, JSONObject().put("ok", ok).put("status", status).put("text", text).put("error", error ?: JSONObject.NULL).toString())
        val context = WidgetHost.ime ?: return
        if (!WidgetAccess.online(context, widget)) return answer(false, 0, "", "no internet permission")
        if (!WidgetRules.mayFetch(url)) return answer(false, 0, "", "only https addresses")
        if (!limit(widget).allow()) return answer(false, 429, "", "too many requests")
        Thread {
            try {
                val connection = openPublic(url.trim(), 15_000) ?: return@Thread answer(false, 0, "", "only public addresses")
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.use { String(it.readUpTo(MAX_FETCH), Charsets.UTF_8) } ?: ""
                answer(status in 200..299, status, text)
            } catch (e: Exception) {
                answer(false, 0, "", e.javaClass.simpleName)
            }
        }.start()
    }

    /**
     * Opens [url] for reading when it and every address it sends the keyboard on to is an https address out in the
     * internet ([WidgetRules.isPublicAddress]); null otherwise. The keyboard follows the redirects itself, one by
     * one, so that none of them leads into the phone or the home network unseen. Called off the main thread.
     */
    private fun openPublic(url: String, readTimeoutMs: Int): HttpURLConnection? {
        var address = url
        repeat(WidgetRules.MAX_REDIRECTS + 1) {
            if (!WidgetRules.mayFetch(address)) return null
            val target = URL(address)
            if (InetAddress.getAllByName(target.host).any { !WidgetRules.isPublicAddress(it.address) }) return null
            val connection = target.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = readTimeoutMs
            connection.setRequestProperty("User-Agent", "KvaKlava-widget")
            if (connection.responseCode !in setOf(301, 302, 303, 307, 308)) return connection
            val next = connection.getHeaderField("Location")
            connection.disconnect()
            address = URL(target, next ?: return null).toString()
        }
        return null
    }

    /**
     * Who answers a widget's question: the subscription or the person's own model, as [widgetTextSource] decides;
     * null when nobody can. Each with its own key and nothing else, as for the frog's own presses.
     */
    private fun askBackend(context: Context, config: AiConfig): AiBackend? {
        val store = kvaStore(context)
        val state = if (KvaBuild.available) store.state() else KvaState()
        return when (widgetTextSource(pickedFrog(context), state, config.hasOwnModel, kvaNow())) {
            // one question is one action, so the server counts it as one kva
            TextSource.SUBSCRIPTION -> KvaBackend(KvaBuild.gateway, state.token, KvaBuild.appVersion, newActionId(), UrlConnectionTransport(),
                onKva = { store.update(kva = it) }, onProblem = store::note)
            TextSource.OWN_KEY -> OpenAiCompatibleClient(config.baseUrl, config.apiKey, UrlConnectionTransport()) { input, output ->
                AiPrefs.addUsage(context, input, output)
            }
            TextSource.NONE -> null
        }
    }

    /**
     * Asks the model for a widget: [callback] gets {ok, text, error}. The subscription answers, or the person's
     * own key ([askBackend]). Only for a widget the person allowed it, only soon after they did something with
     * it, and only so many times a minute and a day: every answer costs them a request.
     */
    fun ask(widget: KeyboardWidget, words: String, system: String, callback: String) {
        fun answer(ok: Boolean, text: String, error: String? = null) =
            WidgetHost.call(widget, callback, JSONObject().put("ok", ok).put("text", text).put("error", error ?: JSONObject.NULL).toString())
        WidgetHost.main.post {
            val context = WidgetHost.ime ?: return@post answer(false, "", "keyboard closed")
            val refusal = WidgetRules.askRefusal(WidgetAccess.allowed(context, widget, WidgetPermission.AI), words.length, WidgetHost.sinceAct(widget))
            if (refusal != null) return@post answer(false, "", refusal)
            if (!WidgetAccess.aiBudget(context, widget).canSpend()) return@post answer(false, "", "daily limit")
            val config = AiPrefs.load(context)
            // nobody to ask: said before the minute's count, since nothing is spent
            val backend = askBackend(context, config) ?: return@post answer(false, "",
                WidgetRules.nobodyToAsk(pickedFrog(context) == Frog.OWN_KEY, KvaBuild.available && kvaStore(context).state().on))
            if (!askLimit(widget).allow()) return@post answer(false, "", "too many requests")
            scope.launch {
                try {
                    val text = backend.complete(config.model, WidgetRules.askSystem(system), words)
                    WidgetAccess.spendAi(context, widget)
                    answer(true, text)
                } catch (e: Throwable) {
                    val error = e.asAiException() // a cancelled request goes on its way from here
                    if (WidgetRules.countsAsSpent(error)) WidgetAccess.spendAi(context, widget)
                    answer(false, "", WidgetRules.askError(error))
                }
            }
        }
    }

    /**
     * Puts a picture or a GIF into the message, the way the clipboard's pictures go in. [src] is a data: address
     * (a drawing made in the widget) or, for an allowed widget, an https address. Only right after a tap.
     */
    fun insertImage(widget: KeyboardWidget, src: String) {
        val context = WidgetHost.ime ?: return
        if (!WidgetHost.justTapped()) return
        Thread {
            val image = try { readImage(context, widget, src.trim()) } catch (e: Exception) { null }
            WidgetHost.main.post { if (image == null) WidgetHost.say("Не получилось взять картинку") else commitImage(image.first, image.second) }
        }.start()
    }

    internal fun InputStream.readUpTo(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < max) {
            val read = read(buffer, 0, minOf(buffer.size, max - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /** The picture as a file the editor may be handed, with its type; null when [src] is not a picture we take. */
    private fun readImage(context: Context, widget: KeyboardWidget, src: String): Pair<File, String>? {
        val type: String
        val bytes: ByteArray
        if (src.startsWith("data:")) {
            val (kind, dataAt) = WidgetRules.imageType(src) ?: return null
            type = kind
            if (src.length > MAX_IMAGE * 4 / 3 + 100) return null
            bytes = Base64.decode(src.substring(dataAt), Base64.DEFAULT)
        } else {
            if (!src.startsWith("https://", ignoreCase = true) || !WidgetAccess.online(context, widget)) return null
            if (!limit(widget).allow()) return null
            val connection = openPublic(src, 20_000) ?: return null
            if (connection.responseCode !in 200..299) return null
            type = connection.contentType?.substringBefore(';')?.trim()?.lowercase() ?: return null
            bytes = connection.inputStream.use { it.readUpTo(MAX_IMAGE + 1) }
        }
        val ending = WidgetRules.imageEnding(type) ?: return null
        if (bytes.isEmpty() || bytes.size > MAX_IMAGE) return null
        // the folder the clipboard's pictures are shared from: its provider is already set up for this
        val dir = File(context.filesDir, "clipboard").apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith("widget_") && System.currentTimeMillis() - f.lastModified() > 3_600_000 }?.forEach { it.delete() }
        val file = File(dir, "widget_${System.currentTimeMillis()}.$ending")
        file.writeBytes(bytes)
        return file to type
    }

    internal fun commitImage(file: File, type: String) {
        val ime = WidgetHost.ime ?: return
        val accepted = EditorInfoCompat.getContentMimeTypes(ime.currentInputEditorInfo ?: return WidgetHost.say("Некуда вставить картинку"))
        val description = ClipDescription("image", arrayOf(type))
        // a field that names no kind of picture takes none: it would drop it without a word
        if (accepted.isEmpty()) return WidgetHost.say("Сюда нельзя вставить картинку")
        if (accepted.none { description.hasMimeType(it) }) return WidgetHost.say("Это поле не принимает такие картинки")
        val uri = FileProvider.getUriForFile(ime, ime.getString(R.string.clipboard_provider_authority), file)
        ime.mKeyboardActionListener.onContent(InputContentInfoCompat(uri, description, null))
    }
}
