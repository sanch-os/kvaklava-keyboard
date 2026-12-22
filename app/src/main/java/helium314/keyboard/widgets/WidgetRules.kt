// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the decisions that protect the person, kept apart from views so they can be tested
package helium314.keyboard.widgets

import helium314.keyboard.ai.AiException
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.Constants

/** What matters about the field the person is typing into. */
data class FieldKind(val password: Boolean, val incognito: Boolean)

/** Which field it is, as far as the keyboard can tell: the app, the view in it, and the kind of text it takes. */
data class FieldId(val packageName: String?, val viewId: Int, val inputType: Int)

object WidgetRules {
    /** how long after a touch on a widget its request still counts as the person's own */
    const val TAP_WINDOW_MS = 1500L
    /** how long a photo or a contact the person picked waits for the keyboard to come back to that app */
    const val PICK_WAIT_MS = 120_000L
    /** the longer side of a picture the frog is shown, in pixels */
    const val PICTURE_SIDE = 1024
    /** how long a picture picked for the frog waits for the next "сделай виджет" */
    const val PICTURE_WAIT_MS = 600_000L

    /** how long after the person opened a widget it may ask for the keys without a touch: a slow page still loads */
    const val OPEN_WINDOW_MS = 5000L

    /** web addresses one widget may read in a minute */
    const val FETCHES_PER_MINUTE = 30

    /** how long after the person did something with a widget (a touch, a key typed into it, words said to it) it may spend for them */
    const val ACT_WINDOW_MS = 60_000L

    /** requests to the model one widget may make: each costs the person a request of their key */
    const val ASKS_PER_MINUTE = 6
    const val ASKS_PER_DAY = 30

    /** characters in one request to the model, and in one text read aloud */
    const val MAX_PROMPT = 8_000
    const val MAX_SPEAK = 2_000
    /** characters of the clipboard a widget gets, and of a text it may put in place of the person's */
    const val MAX_CLIP = 10_000
    const val MAX_REPLACE = 8_000

    /** how long after a widget replaced the text the keyboard, and the widget, offer the way back */
    const val UNDO_OFFER_MS = 30_000L
    /** the least contrast at which a button's words count as readable (the usual bar for large text) */
    const val MIN_CONTRAST = 3.0

    /**
     * May this widget start getting the keyboard's keys now? Only as an answer to something the person did:
     * they just touched it, or just opened it. A page asking on its own, later, is refused, and after the person
     * took the keys back ([takenBack]) only a touch brings them to the widget again.
     */
    fun mayStartTyping(field: FieldKind, coversKeys: Boolean, sinceTouchMs: Long, sinceOpenedMs: Long, takenBack: Boolean): Boolean {
        if (field.password || coversKeys) return false
        if (sinceTouchMs in 0..TAP_WINDOW_MS) return true
        return !takenBack && sinceOpenedMs in 0..OPEN_WINDOW_MS
    }

    /**
     * Did the person move to another field since typing into the widget began ([before])? A plain move always
     * counts. A "restart" is usually the same field again, but a web page is a single view to the keyboard, so a
     * step from its text box to its password box also arrives as a restart: then the kind of text gives it away.
     */
    fun fieldChanged(restarting: Boolean, before: FieldId?, now: FieldId): Boolean = !restarting || before != now

    /**
     * Why this request to the model is refused, in words the widget's page gets, or null when it may go on to
     * the limits. A page asking on its own, with nobody at the widget, never spends the person's requests.
     */
    fun askRefusal(allowed: Boolean, promptLength: Int, sinceActMs: Long): String? = when {
        !allowed -> "no ai permission"
        promptLength == 0 -> "empty prompt"
        promptLength > MAX_PROMPT -> "prompt too long"
        sinceActMs !in 0..ACT_WINDOW_MS -> "tap the widget first"
        else -> null
    }

    private const val ASK_SYSTEM = "You answer inside a small widget of a phone keyboard. Reply with the result only: " +
        "no preface, no explanations, no markdown."
    private const val MAX_OWN_SYSTEM = 2_000

    /** What the model is told: the keyboard's line first, then the widget's [own] instructions, cut short. */
    fun askSystem(own: String): String =
        own.trim().take(MAX_OWN_SYSTEM).let { if (it.isEmpty()) ASK_SYSTEM else ASK_SYSTEM + "\n" + it }

    /** The word the widget's page gets for a failed request: the kind only, never a provider's text or an address. */
    fun askError(error: AiException): String = when (error) {
        is AiException.NoApiKey -> "no key"
        is AiException.Network -> "network"
        is AiException.Timeout -> "timeout"
        is AiException.Unauthorized -> "key rejected"
        is AiException.RateLimited -> "rate limited"
        is AiException.Server -> "server"
        is AiException.BadResponse -> "empty answer"
        is AiException.Subscription -> "subscription"
        else -> "failed"
    }

    /**
     * The word for a question nobody can answer. With the subscription switched on it is the subscription that
     * cannot (it ended, or the day's count is spent), unless the person picked the frog of their own key.
     */
    fun nobodyToAsk(keyFrog: Boolean, subscriptionOn: Boolean): String = if (subscriptionOn && !keyFrog) "subscription" else "no key"

    /** A request that never left the phone, or that the subscription's server turned away, costs nothing and is not counted against the day. */
    fun countsAsSpent(error: AiException): Boolean =
        error !is AiException.NoApiKey && error !is AiException.Network && error !is AiException.Subscription

    /** The microphone opens only from a tap on the widget, and never over a password. */
    fun mayListen(field: FieldKind, sinceTouchMs: Long): Boolean = !field.password && sinceTouchMs in 0..TAP_WINDOW_MS

    /**
     * Typing into the field, the music's buttons and a buzz are done for the person, so they follow something the
     * person did with the widget: a page left alone (opened by the keyboard itself, or forgotten on screen) does none
     * of them. A minute, not a tap: a model's answer or a dictated sentence is typed in a while after the tap.
     */
    fun mayActForPerson(sinceActMs: Long): Boolean = sinceActMs in 0..ACT_WINDOW_MS

    /** Reading aloud follows something the person did with the widget; a page left alone stays silent. */
    fun maySpeak(sinceActMs: Long): Boolean = sinceActMs in 0..ACT_WINDOW_MS

    /** Checked at every key: a password is typed into the app and nowhere else. */
    fun mayKeepTyping(field: FieldKind): Boolean = !field.password

    /** What the field forbids whatever the person allowed: no reading of text or clipboard where secrets are typed. */
    fun mayRead(permission: WidgetPermission, field: FieldKind): Boolean = when (permission) {
        WidgetPermission.TEXT, WidgetPermission.CLIPBOARD -> !field.password && !field.incognito
        else -> true
    }

    /**
     * Why reading the field's text or the clipboard ([permission] is TEXT or CLIPBOARD) is refused, in words the
     * page gets, or null. The person allowed it, the field holds no secrets, and they pressed a button in the
     * widget just now: a page never reads on its own.
     */
    fun readRefusal(permission: WidgetPermission, allowed: Boolean, field: FieldKind, sinceTouchMs: Long): String? = when {
        !allowed -> "no ${permission.word} permission"
        !mayRead(permission, field) -> "not in this field"
        sinceTouchMs !in 0..TAP_WINDOW_MS -> "tap the widget first"
        else -> null
    }

    /**
     * Why putting a new text in place of the person's is refused, or null. Only a text this widget read
     * ([hasRead]) can be replaced, and only while the person is still at the widget: a model's answer may take
     * a while, so the tap that started the reading counts for a minute.
     */
    fun replaceRefusal(hasRead: Boolean, sinceActMs: Long): String? = when {
        !hasRead -> "read the text first"
        sinceActMs !in 0..ACT_WINDOW_MS -> "tap the widget first"
        else -> null
    }

    /** Why pressing the field's "send" is refused, or null: allowed by name, a field that sends, a tap just now. */
    fun sendRefusal(allowed: Boolean, canSend: Boolean, sinceTouchMs: Long): String? = when {
        !allowed -> "no send permission"
        !canSend -> "no send action here"
        sinceTouchMs !in 0..TAP_WINDOW_MS -> "tap the widget first"
        else -> null
    }

    /** The cursor follows a finger on the widget: while it is down (a held arrow repeats) or just lifted. */
    fun mayMoveCursor(fingerDown: Boolean, sinceTouchMs: Long): Boolean = fingerDown || sinceTouchMs in 0..TAP_WINDOW_MS

    /** The keyboard's own key for a widget's cursor word, so the move goes the way a key press would; null for an unknown word. */
    fun cursorCode(action: String): Int? = when (action) {
        "left" -> KeyCode.ARROW_LEFT
        "right" -> KeyCode.ARROW_RIGHT
        "word_left" -> KeyCode.WORD_LEFT
        "word_right" -> KeyCode.WORD_RIGHT
        "start" -> KeyCode.MOVE_START_OF_PAGE
        "end" -> KeyCode.MOVE_END_OF_PAGE
        "select_all" -> KeyCode.CLIPBOARD_SELECT_ALL
        else -> null
    }

    /**
     * How many characters "delete word" takes from the end of [textBefore] (the text before the cursor): the
     * spaces there and the word before them. A run of punctuation or emoji goes as a word. A new line stops it,
     * and is itself taken only when nothing else stands before the cursor.
     */
    fun wordBefore(textBefore: String): Int {
        var at = textBefore.length
        fun blank(c: Char) = c != '\n' && c.isWhitespace()
        while (at > 0 && blank(textBefore[at - 1])) at--
        val spaces = textBefore.length - at
        if (at == 0) return spaces
        if (textBefore[at - 1] == '\n') return if (spaces == 0) 1 else spaces
        val letters = textBefore[at - 1].isLetterOrDigit()
        while (at > 0 && !textBefore[at - 1].isWhitespace() && textBefore[at - 1].isLetterOrDigit() == letters) at--
        return textBefore.length - at
    }

    /**
     * The colour for words on [background] (both 0xRRGGBB): [text] when it can be read there, else black or
     * white. A theme's action key may be pale with a white icon; a widget's button needs its words seen.
     */
    fun readableOn(background: Int, text: Int): Int {
        fun light(c: Int): Double {
            fun part(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
            return 0.2126 * part(c shr 16 and 0xFF) + 0.7152 * part(c shr 8 and 0xFF) + 0.0722 * part(c and 0xFF)
        }
        fun contrast(a: Int, b: Int): Double { val x = light(a); val y = light(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
        return when {
            contrast(background, text) >= MIN_CONTRAST -> text
            contrast(background, 0x000000) >= contrast(background, 0xFFFFFF) -> 0x000000
            else -> 0xFFFFFF
        }
    }

    // ---- what a page hands the keyboard: sizes and shapes, checked before anything is done with it ----

    /** the longest text one insert() types, one copy() puts on the clipboard, and the longest address taken */
    const val MAX_INSERT = 1000
    const val MAX_COPY = 10_000
    const val MAX_URL = 2000

    private val CALLBACK = Regex("[A-Za-z_$][\\w$]{0,60}")

    /** The name of a page's function the keyboard may call back: an identifier and nothing else, so it cannot carry script. */
    fun isCallback(name: String): Boolean = CALLBACK.matches(name)

    /** A link a widget asks to open: a web address with a host. [length] is that of the address as the page gave it. */
    fun mayOpenLink(length: Int, scheme: String?, host: String?): Boolean =
        length <= MAX_URL && scheme?.lowercase() in setOf("http", "https") && !host.isNullOrBlank()

    /** What a link from a widget opens: a web page, the dialer, a new message, a new mail, a place on the map. */
    enum class Link { WEB, PHONE, SMS, MAIL, MAP }

    private val PHONE_NUMBER = Regex("\\+?[0-9(][0-9 ()\\-]{2,29}")
    private val MAIL_ADDRESS = Regex("[^@\\s?&/:]+@[^@\\s?&/:]+\\.[^@\\s?&/:]+")
    private val PLACE = Regex("-?\\d{1,3}(\\.\\d+)?,-?\\d{1,3}(\\.\\d+)?")

    /**
     * The kind of [url] a widget may open, or null. Each kind is checked for what it must hold (a number, an
     * address, two coordinates), so nothing else can ride in behind the scheme; a line break never passes.
     * The dialer only shows the number and the mail only a draft: the person still presses call or send.
     */
    fun linkKind(url: String): Link? {
        val u = url.trim()
        if (u.length > MAX_URL || u.any { it.isWhitespace() && it != ' ' }) return null
        val colon = u.indexOf(':')
        if (colon < 1) return null
        val rest = u.substring(colon + 1)
        val head = rest.substringBefore('?')
        return when (u.substring(0, colon).lowercase()) {
            "http", "https" -> Link.WEB.takeIf { rest.startsWith("//") && rest.drop(2).substringBefore('/').substringBefore('?').isNotBlank() }
            "tel" -> Link.PHONE.takeIf { rest.matches(PHONE_NUMBER) }
            "sms", "smsto" -> Link.SMS.takeIf { head.matches(PHONE_NUMBER) }
            "mailto" -> Link.MAIL.takeIf { head.matches(MAIL_ADDRESS) }
            "geo" -> Link.MAP.takeIf { head.matches(PLACE) }
            else -> null
        }
    }

    // ---- the clock and the calendar ----

    fun timerOk(seconds: Int) = seconds in 1..86_400

    /** A line said while the keyboard was hidden (the clock app's screen passed over it) is shown when it is back, within a minute. */
    fun sayLater(ageMs: Long) = ageMs in 0..60_000L

    fun alarmOk(hour: Int, minute: Int) = hour in 0..23 && minute in 0..59

    /** How long a timer is, as the keyboard says it: "1 ч 30 мин". */
    fun timerWords(seconds: Int): String = listOf(seconds / 3600 to "ч", seconds % 3600 / 60 to "мин", seconds % 60 to "с")
        .filter { it.first > 0 }.joinToString(" ") { "${it.first} ${it.second}" }

    /** A meeting's start and end ("2026-12-24T15:00") as instants in [zone]; null unless the end comes after the start within a week. */
    fun eventTimes(start: String, end: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Pair<Long, Long>? {
        fun read(s: String) = runCatching { java.time.LocalDateTime.parse(s.trim()).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
        val from = read(start) ?: return null
        val to = read(end) ?: return null
        return (from to to).takeIf { to > from && to - from <= 7 * 86_400_000L }
    }

    /** The day a widget asks the busy times of, written "2026-12-24"; null for anything else. */
    fun busyDay(date: String): java.time.LocalDate? = date.trim().takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
        ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }

    /**
     * Why the busy times are not given, or null. The widget must be allowed the calendar, the person must have just
     * tapped it and asked for a real day; the phone's own yes is asked last, since asking it hides the keyboard.
     */
    fun busyRefusal(allowed: Boolean, phoneAllows: Boolean, sinceTouchMs: Long, dayOk: Boolean): String? = when {
        !allowed -> "no calendar permission"
        sinceTouchMs !in 0..TAP_WINDOW_MS -> "tap the widget first"
        !dayOk -> "bad date"
        !phoneAllows -> "allow the calendar and tap again"
        else -> null
    }

    /** An address the keyboard reads for a widget: https only. */
    fun mayFetch(url: String): Boolean = url.length <= MAX_URL && url.trim().startsWith("https://", ignoreCase = true)

    /** how many times an address may send the keyboard on to another one */
    const val MAX_REDIRECTS = 5

    /**
     * Is [address] (the 4 or 16 bytes of an IP address) out in the internet? The keyboard reads an address for a
     * widget past the browser's own fences, so it must not be led to the phone itself, the home network (a router,
     * a camera) or a carrier's inner network: a page from outside has no business there.
     */
    fun isPublicAddress(address: ByteArray): Boolean {
        fun b(i: Int) = address[i].toInt() and 0xFF
        if (address.size == 4) return when {
            b(0) == 0 || b(0) == 10 || b(0) == 127 || b(0) >= 224 -> false // "this" network, private, the phone itself, multicast and reserved
            b(0) == 100 && b(1) in 64..127 -> false // a carrier's inner network
            b(0) == 169 && b(1) == 254 -> false // link-local
            b(0) == 172 && b(1) in 16..31 -> false // private
            b(0) == 192 && b(1) == 168 -> false // private
            b(0) == 192 && b(1) == 0 && b(2) == 0 -> false // protocol assignments
            b(0) == 198 && b(1) in 18..19 -> false // benchmarking
            else -> true
        }
        if (address.size != 16) return false
        val zeros = (0..9).all { b(it) == 0 }
        return when {
            // an IPv4 address written as IPv6 (::ffff:a.b.c.d, and the old ::a.b.c.d, which also covers :: and ::1)
            zeros && ((b(10) == 0xFF && b(11) == 0xFF) || (b(10) == 0 && b(11) == 0)) -> isPublicAddress(address.copyOfRange(12, 16))
            // an IPv4 address reached through a carrier's 64:ff9b::/96 gateway
            b(0) == 0 && b(1) == 0x64 && b(2) == 0xFF && b(3) == 0x9B && (4..11).all { b(it) == 0 } -> isPublicAddress(address.copyOfRange(12, 16))
            b(0) and 0xFE == 0xFC -> false // unique local, the home network of IPv6
            b(0) == 0xFE && b(1) and 0xC0 == 0x80 -> false // link-local
            b(0) == 0xFF -> false // multicast
            else -> true
        }
    }

    // ---- a file brought in from outside ----

    /** the largest file the keyboard reads from another app at all: anything bigger is no widget, set or layout */
    const val MAX_IMPORT_BYTES = 1_000_000

    /**
     * May the keyboard read a file another app points it to? Only through that app's own door (a content:// address),
     * never a file:// path, which the keyboard would open with its own rights, and never one of the keyboard's own
     * doors ([ownProvider]): an app from outside could otherwise have the keyboard read its own private files.
     */
    fun mayImportFrom(scheme: String?, ownProvider: Boolean): Boolean = scheme == "content" && !ownProvider

    private val IMAGE_DATA = Regex("^data:(image/[a-z]+);base64,", RegexOption.IGNORE_CASE)

    /** For a picture drawn in the page (a `data:` address): its type in small letters and where its data starts. */
    fun imageType(src: String): Pair<String, Int>? = IMAGE_DATA.find(src)?.let { it.groupValues[1].lowercase() to it.value.length }

    /** The file ending for a kind of picture the keyboard hands on, or null for any other kind. */
    fun imageEnding(type: String): String? = when (type) {
        "image/png" -> "png"
        "image/jpeg" -> "jpg"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        else -> null
    }

    // ---- a button widget: an icon in the top bar and a page nobody sees ----

    /** the longest line a button widget may say over the keyboard */
    const val MAX_NOTE = 80

    /** how long a pressed button widget's page lives when it does not close itself: as long as the press counts as the person's act */
    const val BUTTON_LIFE_MS = ACT_WINDOW_MS

    /**
     * May a widget say a line over the keyboard? Only a button widget, which has no page to say it on, only a
     * short one, and only while the press is fresh. A widget with a page shows its words there.
     */
    fun mayNote(place: KeyboardWidget.Place, length: Int, sinceActMs: Long): Boolean =
        place == KeyboardWidget.Place.BUTTON && length in 1..MAX_NOTE && sinceActMs in 0..ACT_WINDOW_MS

    /** Keys typed into a page nobody sees would simply vanish: a button widget never gets them. */
    fun mayTakeKeys(place: KeyboardWidget.Place): Boolean = place != KeyboardWidget.Place.BUTTON

    /**
     * May the keyboard open a widget by itself when the person comes to the app they tied it to? Only one that
     * leaves the letters in sight (a widget over all the keys would hide them on every visit, a button has nothing
     * to open), never over a [password], never one with a question [unanswered] (a card nobody asked for), and
     * never into a place the person already [occupied] with another widget.
     */
    fun mayAutoOpen(place: KeyboardWidget.Place, password: Boolean, unanswered: Boolean, occupied: Boolean): Boolean =
        (place == KeyboardWidget.Place.STRIP || place == KeyboardWidget.Place.SIDE) && !password && !unanswered && !occupied

    // ---- what a file says about itself ----

    const val MAX_ABOUT = 160
    const val MAX_AUTHOR = 40
    /** the title and the icon are the file's own words too: they head the card the person decides by */
    const val MAX_TITLE = 60
    const val MAX_ICON = 16

    /** characters that cannot be seen or that turn the text around: a file could use them to make its words read as something else */
    private val HIDDEN = setOf('\u200B', '\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D', '\u202E', '\u2066', '\u2067', '\u2068', '\u2069', '\uFEFF')

    /**
     * The words of a tag as the keyboard shows them to a person: one line, nothing hidden in it, at most [max]
     * characters. A file from outside writes these words itself, so they are never trusted to keep the shape of
     * what they are shown in.
     */
    fun cleanTag(raw: String?, max: Int): String {
        if (raw == null) return ""
        val plain = raw.replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        val seen = plain.map { if (it.isWhitespace()) ' ' else it }.filter { it !in HIDDEN && !Character.isISOControl(it) }.joinToString("")
        val cut = seen.replace(Regex(" +"), " ").trim().take(max)
        return if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut // never half of an emoji
    }

    /** A version is a number, or numbers with dots ("3", "1.2", "1.2.10"); anything else is no version. */
    fun cleanVersion(raw: String?): String =
        raw?.trim()?.takeIf { Regex("[0-9]{1,6}(\\.[0-9]{1,6}){0,2}").matches(it) } ?: ""

    /** The words of the chip that ties a widget to the app the person is in ([on]: it is tied now); [app] is the app's name when the phone tells it. */
    fun autoOpenLabel(on: Boolean, app: String?): String =
        "📲  " + (if (on) "Не открывать" else "Открывать") + " в " + (app?.trim()?.ifEmpty { null } ?: "этом приложении")

    /** True for the keys that change the text: letters, backspace and enter. */
    fun changesText(code: Int): Boolean = code >= ' '.code || code == KeyCode.DELETE || code == Constants.CODE_ENTER

    /** A key of the keyboard as the page of a typing widget gets it; null for a key that is not a widget's to take. */
    fun keyFor(code: Int): String? = when {
        code == KeyCode.DELETE -> "\b"
        code == Constants.CODE_ENTER -> "\n"
        code >= ' '.code -> String(Character.toChars(code))
        else -> null
    }

    /**
     * The line of the bar above a widget the frog just made or changed. With a [doubt] it says so first: the frog's
     * own screen closes by itself, and what the check found must still be in sight after it.
     */
    fun previewLabel(title: String, made: Boolean, doubt: Boolean, left: Pair<Int, Int>?): String =
        (if (doubt) "⚠️  «$title»: есть ошибка" else "🐸  «$title» " + if (made) "готов" else "изменён") +
            (left?.let { " · осталось ${it.first} из ${it.second}" } ?: "")
}

/** At most [max] calls in any [windowMs]. A refused call is not counted, so hammering does not keep the door shut. */
class RateLimit(private val max: Int, private val windowMs: Long = 60_000, private val now: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    private val calls = ArrayDeque<Long>()

    @Synchronized
    fun allow(): Boolean {
        val time = now()
        while (calls.isNotEmpty() && time - calls.first() >= windowMs) calls.removeFirst()
        if (calls.size >= max) return false
        calls.addLast(time)
        return true
    }
}
