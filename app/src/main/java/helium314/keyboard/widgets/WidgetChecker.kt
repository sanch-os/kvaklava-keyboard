// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: a widget the frog wrote is run once where nobody sees it, before the person gets it
package helium314.keyboard.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * The frog used to write blind: the first person to run a new widget was its owner. Now the keyboard loads the
 * page in a WebView that is never shown, presses every button once and listens for what the script throws.
 * The page gets a bridge with every call of the real one and nothing behind any of them ([DryBridge]): nothing
 * is typed, saved, opened, said or sent, and the network is shut.
 */
object WidgetChecker {
    // the first WebView of a process takes four seconds and more just to start on a slow phone,
    // and the run after the page has loaded needs its own second on top
    private const val LIMIT_MS = 12_000L
    private const val SETTLE_MS = 400L
    private const val AFTER_CLICKS_MS = 700L

    /** goes in before the page's own scripts: keeps what they throw */
    private const val CATCHER = "<script>window.__kvaErrors=[];" +
        "window.addEventListener('error',function(e){__kvaErrors.push(String(e.message||'error')+(e.lineno?' (line '+e.lineno+')':''))});" +
        "window.addEventListener('unhandledrejection',function(e){var r=e.reason;__kvaErrors.push('Unhandled promise rejection: '+String(r&&r.message||r))});" +
        "</script>"
    // every button once, and the press a button widget gets from its icon
    private const val CLICK_ALL = "(function(){var b=document.querySelectorAll('button,[onclick]');" +
        "for(var i=0;i<b.length&&i<40;i++){try{b[i].click()}catch(e){__kvaErrors.push(String(e&&e.message||e))}}" +
        "try{window.onKvaKlavaPress&&window.onKvaKlavaPress()}catch(e){__kvaErrors.push(String(e&&e.message||e))}})()"
    private const val REPORT = "JSON.stringify((window.__kvaErrors||[]).slice(0,5))"

    /** What is wrong with [html], as sentences for the model: what reading the file shows, then what running it threw. */
    suspend fun problems(context: Context, html: String): List<String> = withContext(Dispatchers.Main) {
        val read = WidgetCheck.problems(html)
        val thrown = try {
            withTimeoutOrNull(LIMIT_MS) { run(context, html) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // no WebView on this phone, or it would not start: the reading is all there is
        }
        (read + thrown.orEmpty().map { "When the page ran, it threw: $it" }).distinct().take(WidgetCheck.MAX)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun run(context: Context, html: String): List<String> = suspendCancellableCoroutine { done ->
        val main = Handler(Looper.getMainLooper())
        val web = WebView(context)
        var over = false
        fun finish(result: List<String>) {
            if (over) return
            over = true
            main.removeCallbacksAndMessages(null)
            web.stopLoading()
            web.destroy()
            if (done.isActive) done.resume(result)
        }
        done.invokeOnCancellation { main.post { finish(emptyList()) } }
        web.settings.javaScriptEnabled = true
        web.settings.blockNetworkLoads = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.addJavascriptInterface(DryBridge { callback, json ->
            main.post { if (!over) web.evaluateJavascript("window['$callback'] && window['$callback']($json)", null) }
        }, "KvaKlava")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun onPageFinished(view: WebView, url: String?) {
                main.postDelayed({
                    if (over) return@postDelayed
                    web.evaluateJavascript(CLICK_ALL, null)
                    main.postDelayed({
                        if (over) return@postDelayed
                        web.evaluateJavascript(REPORT) { value -> finish(parse(value)) }
                    }, AFTER_CLICKS_MS)
                }, SETTLE_MS)
            }
        }
        web.loadDataWithBaseURL(null, withCatcher(KeyboardWidget.withHelpers(html)), "text/html", "utf-8", null)
    }

    /** The catcher goes first in <head>, on the same line, so the line numbers in errors are the file's own. */
    private fun withCatcher(html: String): String {
        val ic = RegexOption.IGNORE_CASE
        val tag = Regex("<head\\b[^>]*>", ic).find(html) ?: Regex("<html\\b[^>]*>", ic).find(html)
        val at = tag?.range?.last?.plus(1) ?: return CATCHER + html
        return html.substring(0, at) + CATCHER + html.substring(at)
    }

    /** evaluateJavascript gives the string as JSON text of a string holding JSON text of a list */
    private fun parse(value: String?): List<String> = try {
        val inner = JSONTokener(value.orEmpty()).nextValue() as? String ?: "[]"
        JSONArray(inner).let { list -> (0 until list.length()).map { list.getString(it).take(200) } }
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * The keyboard's calls with nothing behind them. It is given one thing only: a way to answer a callback,
     * and it answers every one with the refusal a real widget gets when nobody has touched it.
     */
    internal class DryBridge(private val answer: (String, String) -> Unit) {
        private fun refuse(callback: String) {
            if (WidgetRules.isCallback(callback)) answer(callback, REFUSAL)
        }

        @JavascriptInterface fun insert(text: String) {}
        @JavascriptInterface fun media(action: String) {}
        @JavascriptInterface fun close() {}
        @JavascriptInterface fun note(text: String) {}
        @JavascriptInterface fun open(url: String) {}
        @JavascriptInterface fun save(key: String, value: String): Boolean = true
        @JavascriptInterface fun load(key: String): String = ""
        @JavascriptInterface fun copy(text: String) {}
        @JavascriptInterface fun vibrate() {}
        @JavascriptInterface fun typing(on: Boolean) {}
        @JavascriptInterface fun ask(prompt: String, system: String, callback: String) = refuse(callback)
        @JavascriptInterface fun listen(callback: String) = refuse(callback)
        @JavascriptInterface fun stopListening() {}
        @JavascriptInterface fun speak(text: String, language: String) {}
        @JavascriptInterface fun stopSpeaking() {}
        @JavascriptInterface fun readText(callback: String) = refuse(callback)
        @JavascriptInterface fun replaceText(text: String, callback: String) = refuse(callback)
        @JavascriptInterface fun cursor(action: String) {}
        @JavascriptInterface fun send(callback: String) = refuse(callback)
        @JavascriptInterface fun readClipboard(callback: String) = refuse(callback)
        @JavascriptInterface fun field(): String = FIELD
        @JavascriptInterface fun undoReplace(callback: String) = refuse(callback)
        @JavascriptInterface fun online(): Boolean = false
        @JavascriptInterface fun fetch(url: String, callback: String) = refuse(callback)
        @JavascriptInterface fun insertImage(src: String) {}
        @JavascriptInterface fun pickPhoto() {}
        @JavascriptInterface fun pickContact(kind: String) {}
        @JavascriptInterface fun pickLocation() {}
        @JavascriptInterface fun scanQr() {}
        @JavascriptInterface fun timer(seconds: Int, label: String) {}
        @JavascriptInterface fun alarm(hour: Int, minute: Int, label: String) {}
        @JavascriptInterface fun addEvent(title: String, start: String, end: String) {}
        @JavascriptInterface fun busy(date: String, callback: String) = refuse(callback)
        @JavascriptInterface fun theme(): String = THEME

        private companion object {
            const val REFUSAL = "{\"ok\":false,\"status\":0,\"text\":\"\",\"selected\":false,\"error\":\"tap the widget first\"}"
            const val FIELD = "{\"app\":\"other\",\"kind\":\"text\",\"action\":\"none\",\"canSend\":false,\"incognito\":false}"
            const val THEME = "{\"background\":\"#1B1B1B\",\"key\":\"#333333\",\"keyText\":\"#FFFFFF\",\"functionalKey\":\"#444444\"," +
                "\"accent\":\"#2E7D32\",\"accentText\":\"#FFFFFF\"}"
        }
    }
}
