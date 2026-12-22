// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the showcase, where people send the widgets their frog made and pick up others'
package helium314.keyboard.widgets

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import helium314.keyboard.ai.UrlConnectionTransport
import helium314.keyboard.latin.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The rules of the showcase on the phone. There are no accounts: the phone makes up a random sender once and
 * keeps it, and the server keeps only a fingerprint of it, to count sends and to know a new version is the
 * same person's. Only a widget the frog made on this phone may be sent: somebody else's work is never sent
 * in the person's name.
 */
object Showcase {
    private const val PREFS = "kvaklava_showcase"
    private const val SENDER = "sender"
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    /** The server's address without "/v1"; null when this build has no server, and then no showcase either. */
    fun base(gateway: String = BuildConfig.KVA_GATEWAY): String? = gateway.trim().trimEnd('/').ifEmpty { null }

    /** The phone's sender: 32 random letters, made at the first send and kept ever after. */
    fun senderId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(SENDER, null)?.let { return it }
        val random = SecureRandom()
        val made = String(CharArray(32) { ALPHABET[random.nextInt(ALPHABET.length)] })
        prefs.edit().putString(SENDER, made).apply()
        return made
    }

    fun maySend(origin: WidgetOrigin.Origin): Boolean = origin.kind == WidgetOrigin.Kind.FROG

    /** The name the widget goes out under, as the person reads it before sending. */
    fun authorShown(context: Context, widget: KeyboardWidget): String =
        widget.author.ifEmpty { WidgetShare.ownName(context) }.ifEmpty { "без имени" }

    /** The question before sending: everyone will see it, under this name. */
    fun question(author: String): String = "Виджет увидят все. Автор: $author. Отправить?"

    /** The file as it goes: the same copy the share sheet would send, signed with the person's name if they gave one. */
    fun file(context: Context, widget: KeyboardWidget): String? {
        val own = widget.userFile ?: return null
        return WidgetShare.page(own.readText(), widget.author.isNotEmpty(), WidgetOrigin.of(context, widget).kind, WidgetShare.ownName(context))
    }

    /** Whether [widget] may be offered for the showcase at all in this build. */
    fun canSend(context: Context, widget: KeyboardWidget): Boolean =
        widget.isUser && base() != null && maySend(WidgetOrigin.of(context, widget))

    /** Sends [widget] off the main thread; [done] gets the line for the person, on the main thread. */
    fun send(context: Context, widget: KeyboardWidget, done: (String) -> Unit) {
        val base = base() ?: return
        val file = file(context, widget) ?: return
        val sender = senderId(context)
        Thread {
            val result = ShowcaseClient(UrlConnectionTransport(readTimeoutMs = 30_000), base).send(file, sender)
            Handler(Looper.getMainLooper()).post { done(line(result)) }
        }.start()
    }

    /** One widget in the showcase's list, as the server gives it. */
    data class Entry(val id: Int, val version: Int, val title: String, val icon: String, val description: String,
                     val author: String, val needs: List<String>)

    const val MAX_INDEX_CHARS = 1_000_000
    const val MAX_ENTRIES = 500
    /** what the server takes; a larger answer is not a widget from it */
    const val MAX_FILE_BYTES = 300_000

    /**
     * The showcase's list; null when it is not the list at all (an error page, a wrong shape, too long), so the
     * person reads "not available" instead of an empty showcase. An entry that makes no sense is left out.
     */
    fun parseIndex(json: String): List<Entry>? {
        if (json.length > MAX_INDEX_CHARS) return null
        val root = try { Json.parseToJsonElement(json) as? JsonObject } catch (e: Exception) { null } ?: return null
        val widgets = root["widgets"] as? JsonArray ?: return null
        if (widgets.size > MAX_ENTRIES) return null
        return widgets.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            fun int(name: String) = (o[name] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            fun text(name: String, max: Int) = WidgetRules.cleanTag((o[name] as? JsonPrimitive)?.takeIf { it.isString }?.content, max)
            val id = int("id")?.takeIf { it > 0 } ?: return@mapNotNull null
            val version = int("version")?.takeIf { it > 0 } ?: return@mapNotNull null
            val title = text("title", 60).ifEmpty { return@mapNotNull null }
            val needs = (o["needs"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.take(20) }.orEmpty()
            Entry(id, version, title, text("icon", 8).ifEmpty { "🧩" }, text("description", WidgetRules.MAX_ABOUT), text("author", WidgetRules.MAX_AUTHOR), needs.take(10))
        }
    }

    /** The showcase widgets that have a newer version than the one on this phone ([installed]: showcase number → version). */
    fun updates(installed: Map<Int, Int>, index: List<Entry>): List<Entry> =
        index.filter { entry -> installed[entry.id]?.let { entry.version > it } == true }

    private val NUMBER = Regex("^[1-9][0-9]{0,8}$")

    /** The widget's number in a showcase link: https://kva-klava.xyz/vidzhety/12, or the page's own kvaklava://vidzhety/12. */
    fun idFromLink(uri: Uri): Int? {
        val segments = uri.pathSegments ?: return null
        val number = when {
            uri.scheme == "https" && uri.host == SITE && segments.size == 2 && segments[0] == "vidzhety" -> segments[1]
            uri.scheme == "kvaklava" && uri.host == "vidzhety" && segments.size == 1 -> segments[0]
            else -> return null
        }
        return number.takeIf { NUMBER.matches(it) }?.toInt()
    }

    const val SITE = "kva-klava.xyz"

    // ---- what came from the showcase: its number, its version, and what the file was when it came ----

    private const val CAME = "came:"

    private fun fingerprint(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    /** Writes down that [widget] is the showcase's [entry], as the file is now. */
    fun remember(context: Context, widget: KeyboardWidget, entry: Entry) {
        val text = widget.userFile?.readText() ?: return
        prefs(context).edit().putString(CAME + widget.id, "${entry.id}:${entry.version}:${fingerprint(text)}").apply()
    }

    private fun record(context: Context, widget: KeyboardWidget): Triple<Int, Int, String>? {
        val parts = prefs(context).getString(CAME + widget.id, null)?.split(':') ?: return null
        if (parts.size != 3) return null
        return Triple(parts[0].toIntOrNull() ?: return null, parts[1].toIntOrNull() ?: return null, parts[2])
    }

    /** Showcase number → version of the widgets on this phone that came from the showcase and still say so. */
    fun installed(context: Context, widgets: List<KeyboardWidget>): Map<Int, Int> = widgets
        .filter { it.isUser && WidgetOrigin.of(context, it).kind == WidgetOrigin.Kind.SHOWCASE }
        .mapNotNull { widget -> record(context, widget)?.let { it.first to it.second } }.toMap()

    /** The person's widget that is the showcase's widget number [id], if it is on this phone. */
    fun widgetFor(context: Context, widgets: List<KeyboardWidget>, id: Int): KeyboardWidget? =
        widgets.firstOrNull { it.isUser && record(context, it)?.first == id && WidgetOrigin.of(context, it).kind == WidgetOrigin.Kind.SHOWCASE }

    /** True when the file is no longer what came from the showcase: the person or the frog changed it. */
    fun changed(context: Context, widget: KeyboardWidget): Boolean {
        val came = record(context, widget)?.third ?: return false
        val now = widget.userFile?.takeIf { it.exists() }?.readText() ?: return false
        return came != fingerprint(now)
    }

    fun forget(context: Context, widget: KeyboardWidget) = prefs(context).edit().remove(CAME + widget.id).apply()

    /** The file name a showcase widget is kept under: one per number, so a new version takes the old one's place. */
    fun fileName(id: Int) = "vitrina_$id.html"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---- the daily look for new versions ----

    private const val DAY_MS = 24 * 3600 * 1000L
    private const val CHECKED = "checked"
    private const val PUT_OFF = "putoff:"

    /** Time to look at the list again: a day has passed, or the clock went back. */
    fun due(lastCheck: Long, now: Long): Boolean = now - lastCheck >= DAY_MS || now < lastCheck

    /** The updates without the versions the person said "not now" to ([putOff]: number → version). */
    fun notPutOff(updates: List<Entry>, putOff: Map<Int, Int>): List<Entry> = updates.filter { it.version > (putOff[it.id] ?: 0) }

    /** "Not now" to this version: the next one is offered, this one is not again. */
    fun putOff(context: Context, entry: Entry) = prefs(context).edit().putInt(PUT_OFF + entry.id, entry.version).apply()

    /**
     * Once a day, and only when this phone has widgets from the showcase: fetches the common list (the server
     * learns nothing of what is installed) and compares versions here. [found] runs on the main thread.
     */
    fun checkDaily(context: Context, found: (List<Entry>) -> Unit) {
        val base = base() ?: return
        val prefs = prefs(context)
        val now = System.currentTimeMillis()
        if (!due(prefs.getLong(CHECKED, 0), now)) return
        Thread {
            val installed = installed(context, KeyboardWidget.all(context))
            if (installed.isEmpty()) return@Thread // no request at all; the day starts with the first showcase widget
            prefs.edit().putLong(CHECKED, now).apply()
            val list = ShowcaseClient(UrlConnectionTransport(readTimeoutMs = 30_000), base).index()?.let { parseIndex(it) } ?: return@Thread
            val putOff = installed.keys.associateWith { prefs.getInt(PUT_OFF + it, 0) }
            val offered = notPutOff(updates(installed, list), putOff)
            if (offered.isNotEmpty()) Handler(Looper.getMainLooper()).post { found(offered) }
        }.start()
    }

    // ---- words for the list ----

    private val NEED_WORDS = mapOf("internet" to "интернет", "text" to "читать текст", "clipboard" to "читать буфер", "ai" to "нейросеть",
        "microphone" to "микрофон", "send" to "отправлять сообщение", "calendar" to "календарь")
    /** what can carry something off the phone: marked, and said first */
    private val OUTWARD = listOf("internet", "send", "ai")

    fun needsLine(needs: List<String>): String {
        val known = needs.filter { it in NEED_WORDS }.distinct().sortedBy { if (it in OUTWARD) OUTWARD.indexOf(it) else OUTWARD.size }
        if (known.isEmpty()) return "Ничего не просит"
        return (if (known.any { it in OUTWARD }) "⚠ " else "") + "Попросит: " + known.joinToString(", ") { NEED_WORDS.getValue(it) }
    }

    /** One row of the list: icon and title, what it does, what it will ask for. */
    fun rowText(entry: Entry): String = listOfNotNull("${entry.icon}  ${entry.title}", entry.description.ifEmpty { null }, needsLine(entry.needs))
        .joinToString("\n")

    fun line(result: SendResult): String = when (result) {
        SendResult.Sent -> "Отправлено. Появится после проверки"
        SendResult.Busy -> "Витрина занята, попробуй завтра"
        SendResult.TooMany -> "На сегодня хватит: 3 виджета в день"
        is SendResult.Refused -> if (result.reason == SendResult.TOO_LARGE) "Витрина не приняла файл: он больше 300 КБ" else "Витрина не приняла файл"
        SendResult.Offline -> "Нет интернета"
    }
}
