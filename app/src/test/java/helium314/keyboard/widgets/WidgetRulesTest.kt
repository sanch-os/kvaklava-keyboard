// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import helium314.keyboard.ai.AiException
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WidgetRulesTest {
    private val plain = FieldKind(password = false, incognito = false)
    private val password = FieldKind(password = true, incognito = false)
    private val incognito = FieldKind(password = false, incognito = true)

    @Test fun `a tap on the widget lets it take the keys`() = assertTrue(WidgetRules.mayStartTyping(plain, false, 200, 60_000, false))

    @Test fun `just opened is enough`() = assertTrue(WidgetRules.mayStartTyping(plain, false, 60_000, 3_000, false))

    @Test fun `a page asking on its own later is refused`() = assertFalse(WidgetRules.mayStartTyping(plain, false, 60_000, 60_000, false))

    @Test fun `after the person took the keys back only a tap counts`() {
        assertFalse(WidgetRules.mayStartTyping(plain, false, 60_000, 1_000, true))
        assertTrue(WidgetRules.mayStartTyping(plain, false, 100, 1_000, true))
    }

    @Test fun `never in a password field`() {
        assertFalse(WidgetRules.mayStartTyping(password, false, 0, 0, false))
        assertFalse(WidgetRules.mayKeepTyping(password))
    }

    @Test fun `typing goes on in an ordinary field`() = assertTrue(WidgetRules.mayKeepTyping(plain))

    @Test fun `never for a widget over the keys`() = assertFalse(WidgetRules.mayStartTyping(plain, true, 0, 0, false))

    @Test fun `text and clipboard are closed in password and incognito fields`() {
        for (p in listOf(WidgetPermission.TEXT, WidgetPermission.CLIPBOARD)) {
            assertTrue(WidgetRules.mayRead(p, plain))
            assertFalse(WidgetRules.mayRead(p, password))
            assertFalse(WidgetRules.mayRead(p, incognito))
        }
        assertTrue(WidgetRules.mayRead(WidgetPermission.INTERNET, incognito))
    }

    private val chat = FieldId("app.chat", 7, 1)

    @Test fun `another field ends typing`() = assertTrue(WidgetRules.fieldChanged(restarting = false, before = chat, now = chat))

    @Test fun `the same field started again keeps typing`() = assertFalse(WidgetRules.fieldChanged(restarting = true, before = chat, now = chat.copy()))

    // a web page is one view to the keyboard: stepping from its text box to its password box is only a "restart"
    @Test fun `a restart into a field of another kind ends typing`() =
        assertTrue(WidgetRules.fieldChanged(restarting = true, before = chat, now = chat.copy(inputType = 129)))

    @Test fun `a restart in another app or view ends typing`() {
        assertTrue(WidgetRules.fieldChanged(restarting = true, before = chat, now = chat.copy(packageName = "app.bank")))
        assertTrue(WidgetRules.fieldChanged(restarting = true, before = chat, now = chat.copy(viewId = 8)))
    }

    @Test fun `with no field on record a restart ends typing`() = assertTrue(WidgetRules.fieldChanged(restarting = true, before = null, now = chat))

    @Test fun `the limit lets max calls through, then refuses, then opens again`() {
        var t = 0L
        val limit = RateLimit(3, 60_000) { t }
        assertTrue(limit.allow()); assertTrue(limit.allow()); assertTrue(limit.allow()); assertFalse(limit.allow())
        t = 59_999; assertFalse(limit.allow())
        t = 60_001; assertTrue(limit.allow())
    }

    @Test fun `refused calls do not push the window`() {
        var t = 0L
        val limit = RateLimit(1, 1_000) { t }
        assertTrue(limit.allow()); t = 900; assertFalse(limit.allow()); t = 1_001; assertTrue(limit.allow())
    }

    // ---- asking the model, listening, reading aloud ----

    @Test fun `asking needs the permission first`() = assertEquals("no ai permission", WidgetRules.askRefusal(false, 0, Long.MAX_VALUE))

    @Test fun `an empty prompt is refused`() = assertEquals("empty prompt", WidgetRules.askRefusal(true, 0, 0))

    @Test fun `a prompt at the limit passes and one past it does not`() = assertEquals(listOf(null, "prompt too long"),
        listOf(WidgetRules.askRefusal(true, WidgetRules.MAX_PROMPT, 0), WidgetRules.askRefusal(true, WidgetRules.MAX_PROMPT + 1, 0)))

    // a page timer asking with nobody touching the widget must not spend the person's requests
    @Test fun `asking with nobody at the widget is refused`() =
        assertEquals("tap the widget first", WidgetRules.askRefusal(true, 10, Long.MAX_VALUE))

    @Test fun `asking within a minute of the person's act passes, later does not`() = assertEquals(listOf(null, "tap the widget first"),
        listOf(WidgetRules.askRefusal(true, 10, 60_000), WidgetRules.askRefusal(true, 10, 60_001)))

    @Test fun `listening starts from a tap`() = assertTrue(WidgetRules.mayListen(plain, 1_500))

    @Test fun `listening without a tap is refused`() = assertFalse(WidgetRules.mayListen(plain, 1_501))

    @Test fun `no listening in a password field`() = assertFalse(WidgetRules.mayListen(password, 0))

    @Test fun `listening works in incognito`() = assertTrue(WidgetRules.mayListen(incognito, 0))

    @Test fun `reading aloud follows the person's act`() =
        assertEquals(listOf(true, false), listOf(WidgetRules.maySpeak(60_000), WidgetRules.maySpeak(60_001)))

    @Test fun `the widget's own instructions follow the keyboard's and are cut`() {
        val system = WidgetRules.askSystem("Translate into English." + "x".repeat(5_000))
        assertTrue(system.startsWith("You answer inside a small widget"), system.take(40))
        assertTrue("Translate into English." in system)
        assertTrue(system.length < 2_300, system.length.toString())
    }

    @Test fun `without own instructions the keyboard's stand alone`() =
        assertFalse(WidgetRules.askSystem("  ").contains("\n"))

    // the page gets a word for the kind of failure and nothing a provider's answer or an address could carry
    @Test fun `errors are named by kind`() = assertEquals(
        listOf("no key", "network", "timeout", "key rejected", "rate limited", "server", "empty answer", "failed"),
        listOf(AiException.NoApiKey(), AiException.Network(java.io.IOException("api.example.com refused")), AiException.Timeout(),
            AiException.Unauthorized(), AiException.RateLimited(), AiException.Server(500, "secret detail"),
            AiException.BadResponse("body"), AiException.Unexpected(IllegalStateException("x"))).map { WidgetRules.askError(it) })

    @Test fun `only an answered or unanswered request is counted, not one that never left`() = assertEquals(
        listOf(false, false, true, true),
        listOf(AiException.NoApiKey(), AiException.Network(java.io.IOException()), AiException.Timeout(), AiException.Server(500, ""))
            .map { WidgetRules.countsAsSpent(it) })

    // a light theme's action key is pale with a white icon: fine for an arrow, unreadable for a button's words
    @Test fun `text that cannot be read on its background becomes black or white`() = assertEquals(
        listOf(0x000000, 0xFFFFFF),
        listOf(WidgetRules.readableOn(0xD3D6DC, 0xFFFFFF), WidgetRules.readableOn(0x202020, 0x303030)))

    @Test fun `text that can be read keeps the theme's colour`() = assertEquals(
        listOf(0xFFFFFF, 0x1565C0),
        listOf(WidgetRules.readableOn(0x2E7D32, 0xFFFFFF), WidgetRules.readableOn(0xFFFFFF, 0x1565C0)))

    // ---- М3: the person's text ----

    @Test fun `reading text needs the permission, a field without secrets and a fresh tap, in that order`() = assertEquals(
        listOf("no text permission", "not in this field", "not in this field", "tap the widget first", null),
        listOf(WidgetRules.readRefusal(WidgetPermission.TEXT, false, password, 60_000),
            WidgetRules.readRefusal(WidgetPermission.TEXT, true, password, 100),
            WidgetRules.readRefusal(WidgetPermission.TEXT, true, incognito, 100),
            WidgetRules.readRefusal(WidgetPermission.TEXT, true, plain, 60_000),
            WidgetRules.readRefusal(WidgetPermission.TEXT, true, plain, 100)))

    @Test fun `the clipboard is read by the same rule under its own name`() = assertEquals(
        listOf("no clipboard permission", "not in this field", null),
        listOf(WidgetRules.readRefusal(WidgetPermission.CLIPBOARD, false, plain, 100),
            WidgetRules.readRefusal(WidgetPermission.CLIPBOARD, true, incognito, 100),
            WidgetRules.readRefusal(WidgetPermission.CLIPBOARD, true, plain, 100)))

    // the answer of a model may take a while: replacing follows the tap that started the reading
    @Test fun `replacing needs a text this widget read and a person at it within the minute`() = assertEquals(
        listOf("read the text first", "tap the widget first", null),
        listOf(WidgetRules.replaceRefusal(false, 100), WidgetRules.replaceRefusal(true, 61_000), WidgetRules.replaceRefusal(true, 20_000)))

    @Test fun `send needs the permission, a field that sends and a fresh tap`() = assertEquals(
        listOf("no send permission", "no send action here", "tap the widget first", null),
        listOf(WidgetRules.sendRefusal(false, true, 100), WidgetRules.sendRefusal(true, false, 100),
            WidgetRules.sendRefusal(true, true, 5_000), WidgetRules.sendRefusal(true, true, 100)))

    @Test fun `the cursor moves while a finger is on the widget or just left it`() = assertEquals(
        listOf(true, true, false),
        listOf(WidgetRules.mayMoveCursor(true, 60_000), WidgetRules.mayMoveCursor(false, 300), WidgetRules.mayMoveCursor(false, 60_000)))

    @Test fun `cursor words map to the keyboard's own keys`() = assertEquals(
        listOf(KeyCode.ARROW_LEFT, KeyCode.ARROW_RIGHT, KeyCode.WORD_LEFT, KeyCode.WORD_RIGHT, KeyCode.MOVE_START_OF_PAGE,
            KeyCode.MOVE_END_OF_PAGE, KeyCode.CLIPBOARD_SELECT_ALL, null, null),
        listOf("left", "right", "word_left", "word_right", "start", "end", "select_all", "copy", "").map { WidgetRules.cursorCode(it) })

    @Test fun `delete word takes the spaces before the cursor and the word before them`() = assertEquals(
        listOf(7, 4, 3, 0),
        listOf("hello world  ", "ab  cd  ", "one", "").map { WidgetRules.wordBefore(it) })

    @Test fun `a run of punctuation or an emoji is deleted as a word`() = assertEquals(
        listOf(2, 3, 2),
        listOf("привет, ", "wait...", "ok\uD83D\uDE00").map { WidgetRules.wordBefore(it) })

    @Test fun `delete word stops at a new line, and takes the new line when nothing else is before the cursor`() = assertEquals(
        listOf(2, 2, 1),
        listOf("one\nab", "one\n  ", "one\n").map { WidgetRules.wordBefore(it) })

    // ---- what a page hands the keyboard ----

    @Test fun `a callback is one plain name`() = assertEquals(
        listOf(true, true, false, false, false, false, true, false),
        listOf("__kvaCb1", "\$done", "", "a.b", "x(alert(1))", "1st", "a".repeat(61), "a".repeat(62)).map { WidgetRules.isCallback(it) })

    @Test fun `only a web address with a host is opened`() = assertEquals(
        listOf(true, true, false, false, false, false, false),
        listOf(
            WidgetRules.mayOpenLink(30, "https", "tenor.com"),
            WidgetRules.mayOpenLink(30, "HTTP", "example.org"),
            WidgetRules.mayOpenLink(30, "file", "x"),
            WidgetRules.mayOpenLink(30, "javascript", "x"),
            WidgetRules.mayOpenLink(30, null, "x"),
            WidgetRules.mayOpenLink(30, "https", " "),
            WidgetRules.mayOpenLink(WidgetRules.MAX_URL + 1, "https", "x.org"),
        ))

    @Test fun `a widget opens the web, the dialer, messages, mail and maps, nothing else`() {
        val web = WidgetRules.Link.WEB; val phone = WidgetRules.Link.PHONE; val sms = WidgetRules.Link.SMS; val mail = WidgetRules.Link.MAIL; val map = WidgetRules.Link.MAP
        assertEquals(
            listOf(web, web, phone, phone, null, null, sms, mail, null, map, map, null, null, null, null, null, null),
            listOf(
                "https://x.org", " HTTP://example.org/a ", "tel:+49 30 1234-56", "TEL:(030)123", "tel:javascript:alert(1)", "tel:12",
                "sms:+491234567?body=hi", "mailto:a@b.de?subject=Hi", "mailto:nope", "geo:52.52,13.40", "geo:0,0?q=Berlin", "geo:abc",
                "file:///etc/hosts", "intent:#Intent;end", "content://x/y", "javascript:alert(1)", "https://",
            ).map { WidgetRules.linkKind(it) })
        assertEquals(null, WidgetRules.linkKind("geo:0,0?q=" + "a".repeat(WidgetRules.MAX_URL)))
        assertEquals(null, WidgetRules.linkKind("mailto:a@b.de\nBcc:x@y.z"))
    }

    @Test fun `a timer is from a second to a day, an alarm a time of day`() {
        assertEquals(listOf(false, true, true, false), listOf(0, 1, 86_400, 86_401).map { WidgetRules.timerOk(it) })
        assertEquals(listOf(true, true, false, false, false), listOf(0 to 0, 23 to 59, 24 to 0, 7 to 60, -1 to 5).map { WidgetRules.alarmOk(it.first, it.second) })
    }

    @Test fun `a line said while the keyboard was hidden waits a minute`() =
        assertEquals(listOf(true, true, false, false), listOf(0L, 60_000L, 60_001L, -1L).map { WidgetRules.sayLater(it) })

    @Test fun `the keyboard says the timer's length in words`() = assertEquals(
        listOf("45 с", "5 мин", "1 ч 30 мин", "2 ч", "1 мин 5 с"),
        listOf(45, 300, 5400, 7200, 65).map { WidgetRules.timerWords(it) })

    @Test fun `a meeting has a start before its end, at most a week long`() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        val start = java.time.LocalDateTime.of(2026, 12, 24, 15, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(start to start + 2 * 3_600_000, WidgetRules.eventTimes("2026-12-24T15:00", "2026-12-24T17:00", zone))
        assertEquals(start to start + 1_800_000, WidgetRules.eventTimes(" 2026-12-24T15:00:00 ", "2026-12-24T15:30", zone))
        assertEquals(null, WidgetRules.eventTimes("2026-12-24T17:00", "2026-12-24T15:00", zone))
        assertEquals(null, WidgetRules.eventTimes("2026-12-24T15:00", "2027-01-24T15:00", zone))
        assertEquals(null, WidgetRules.eventTimes("завтра", "2026-12-24T15:00", zone))
    }

    @Test fun `busy time is asked for one day written as a date`() {
        assertEquals(java.time.LocalDate.of(2026, 12, 24), WidgetRules.busyDay(" 2026-12-24 "))
        assertEquals(null, WidgetRules.busyDay("24.12"))
        assertEquals(null, WidgetRules.busyDay("2026-02-30"))
    }

    @Test fun `busy time is refused without both yeses, without a tap or a date`() {
        assertEquals("no calendar permission", WidgetRules.busyRefusal(allowed = false, phoneAllows = true, sinceTouchMs = 10, dayOk = true))
        assertEquals("tap the widget first", WidgetRules.busyRefusal(allowed = true, phoneAllows = true, sinceTouchMs = 60_000, dayOk = true))
        assertEquals("bad date", WidgetRules.busyRefusal(allowed = true, phoneAllows = true, sinceTouchMs = 10, dayOk = false))
        assertEquals("allow the calendar and tap again", WidgetRules.busyRefusal(allowed = true, phoneAllows = false, sinceTouchMs = 10, dayOk = true))
        assertEquals(null, WidgetRules.busyRefusal(allowed = true, phoneAllows = true, sinceTouchMs = 10, dayOk = true))
    }

    @Test fun `only an https address is read`() = assertEquals(
        listOf(true, true, false, false, false),
        listOf("https://api.open-meteo.com/v1", "  HTTPS://x.org  ", "http://x.org", "file:///etc/hosts", "https://x.org/" + "a".repeat(2000))
            .map { WidgetRules.mayFetch(it) })

    @Test fun `a drawn picture names its type and where its data starts`() {
        assertEquals("image/png" to 22, WidgetRules.imageType("data:image/PNG;base64,AAAA"))
        assertEquals(null, WidgetRules.imageType("data:text/html;base64,AAAA"))
        assertEquals(null, WidgetRules.imageType("https://x.org/a.png"))
    }

    @Test fun `four kinds of picture are taken`() = assertEquals(
        listOf("png", "jpg", "gif", "webp", null, null),
        listOf("image/png", "image/jpeg", "image/gif", "image/webp", "image/svg+xml", "text/html").map { WidgetRules.imageEnding(it) })

    @Test fun `letters, backspace and enter go to a widget, other keys do not`() = assertEquals(
        listOf("я", " ", "\b", "\n", null, null),
        listOf('я'.code, ' '.code, KeyCode.DELETE, helium314.keyboard.latin.common.Constants.CODE_ENTER, KeyCode.SHIFT, KeyCode.WIDGETS_MENU)
            .map { WidgetRules.keyFor(it) })

    @Test fun `an emoji key arrives whole`() = assertEquals("😀", WidgetRules.keyFor(0x1F600))

    @Test fun `the keys that change the text are the ones a widget can take`() = assertEquals(
        listOf(true, true, true, false),
        listOf('a'.code, KeyCode.DELETE, helium314.keyboard.latin.common.Constants.CODE_ENTER, KeyCode.SHIFT).map { WidgetRules.changesText(it) })

    @Test fun `the sizes a page may hand over are the ones in force`() =
        assertEquals(listOf(1000, 10_000, 2000), listOf(WidgetRules.MAX_INSERT, WidgetRules.MAX_COPY, WidgetRules.MAX_URL))

    // ---- the frog's bar ----

    @Test fun `the bar says a new widget is ready and what is left`() =
        assertEquals("🐸  «Монетка» готов · осталось 4 из 15", WidgetRules.previewLabel("Монетка", made = true, doubt = false, left = 4 to 15))

    @Test fun `the bar says a widget was changed, with no count for an unlimited plan`() =
        assertEquals("🐸  «Монетка» изменён", WidgetRules.previewLabel("Монетка", made = false, doubt = false, left = null))

    @Test fun `the bar says so when the check still found a mistake`() =
        assertEquals("⚠️  «Монетка»: есть ошибка · осталось 4 из 15", WidgetRules.previewLabel("Монетка", made = true, doubt = true, left = 4 to 15))

    // ---- a button widget: nothing of it is seen, so it gets a line to say and no keys ----

    @Test fun `a button widget may say a short line right after it was pressed`() =
        assertTrue(WidgetRules.mayNote(KeyboardWidget.Place.BUTTON, WidgetRules.MAX_NOTE, 0))

    @Test fun `a long line, an empty one and one from a minute after the press are not said`() {
        assertFalse(WidgetRules.mayNote(KeyboardWidget.Place.BUTTON, WidgetRules.MAX_NOTE + 1, 0))
        assertFalse(WidgetRules.mayNote(KeyboardWidget.Place.BUTTON, 0, 0))
        assertFalse(WidgetRules.mayNote(KeyboardWidget.Place.BUTTON, 10, WidgetRules.ACT_WINDOW_MS + 1))
    }

    @Test fun `a widget with a page of its own says things there, not over the keyboard`() =
        listOf(KeyboardWidget.Place.FULL, KeyboardWidget.Place.SIDE, KeyboardWidget.Place.STRIP).forEach { assertFalse(WidgetRules.mayNote(it, 10, 0), it.name) }

    @Test fun `a button widget never takes the keys, the others may`() {
        assertFalse(WidgetRules.mayTakeKeys(KeyboardWidget.Place.BUTTON))
        listOf(KeyboardWidget.Place.FULL, KeyboardWidget.Place.SIDE, KeyboardWidget.Place.STRIP).forEach { assertTrue(WidgetRules.mayTakeKeys(it), it.name) }
    }

    @Test fun `a button widget's page lives as long as the person's press counts`() = assertEquals(WidgetRules.ACT_WINDOW_MS, WidgetRules.BUTTON_LIFE_MS)

    // ---- a widget that opens by itself in an app ----

    @Test fun `a strip or a side widget may open by itself`() {
        assertTrue(WidgetRules.mayAutoOpen(KeyboardWidget.Place.STRIP, password = false, unanswered = false, occupied = false))
        assertTrue(WidgetRules.mayAutoOpen(KeyboardWidget.Place.SIDE, password = false, unanswered = false, occupied = false))
    }

    @Test fun `a widget over all the keys and a button never open by themselves`() {
        assertFalse(WidgetRules.mayAutoOpen(KeyboardWidget.Place.FULL, password = false, unanswered = false, occupied = false))
        assertFalse(WidgetRules.mayAutoOpen(KeyboardWidget.Place.BUTTON, password = false, unanswered = false, occupied = false))
    }

    @Test fun `not in a password field, not with a question still to ask, not in a place that is taken`() {
        assertFalse(WidgetRules.mayAutoOpen(KeyboardWidget.Place.STRIP, password = true, unanswered = false, occupied = false))
        assertFalse(WidgetRules.mayAutoOpen(KeyboardWidget.Place.STRIP, password = false, unanswered = true, occupied = false))
        assertFalse(WidgetRules.mayAutoOpen(KeyboardWidget.Place.STRIP, password = false, unanswered = false, occupied = true))
    }

    @Test fun `the chip names the app the widget would open in, or says so without a name`() {
        assertEquals("📲  Открывать в Chrome", WidgetRules.autoOpenLabel(on = false, app = "Chrome"))
        assertEquals("📲  Не открывать в Chrome", WidgetRules.autoOpenLabel(on = true, app = "Chrome"))
        assertEquals("📲  Открывать в этом приложении", WidgetRules.autoOpenLabel(on = false, app = null))
        assertEquals("📲  Не открывать в этом приложении", WidgetRules.autoOpenLabel(on = true, app = " "))
    }

    // ---- words a file says about itself: its author, what it does, its version ----

    @Test fun `a tag's words are trimmed and any white space in them is one space`() =
        assertEquals("Считает чаевые и делит счёт", WidgetRules.cleanTag("  Считает чаевые\n\n и\tделит   счёт ", 160))

    @Test fun `characters that turn the text around or cannot be seen are dropped`() =
        assertEquals("Вася txt.exe", WidgetRules.cleanTag("Ва\u0000ся \u202Etxt.exe\u2066\u200F\u0007", 40))

    @Test fun `a tag is cut at its length`() {
        assertEquals(WidgetRules.MAX_ABOUT, WidgetRules.cleanTag("я".repeat(5000), WidgetRules.MAX_ABOUT).length)
        assertEquals(WidgetRules.MAX_AUTHOR, WidgetRules.cleanTag("a".repeat(5000), WidgetRules.MAX_AUTHOR).length)
    }

    @Test fun `no tag is no words`() = assertEquals("", WidgetRules.cleanTag(null, 40))

    @Test fun `what a page writes as entities is read as the characters`() =
        assertEquals("Вася & \"Ко\" <3", WidgetRules.cleanTag("Вася &amp; &quot;Ко&quot; &lt;3", 40))

    @Test fun `a version is digits with up to two dots, anything else is no version`() = assertEquals(
        listOf("3", "1.2.10", "12.0", "", "", "", "", ""),
        listOf(" 3 ", "1.2.10", "12.0", "v2", "1.2.3.4", "<b>", "1.", null).map { WidgetRules.cleanVersion(it) })


    // ---- acting for the person: typing into the field, the music's buttons, a buzz ----

    @Test fun `a widget types, plays and buzzes while the person is at it`() {
        assertTrue(WidgetRules.mayActForPerson(0))
        assertTrue(WidgetRules.mayActForPerson(WidgetRules.ACT_WINDOW_MS))
    }

    @Test fun `a page left alone does none of it`() = assertFalse(WidgetRules.mayActForPerson(WidgetRules.ACT_WINDOW_MS + 1))

    // a widget the keyboard opened by itself was never touched: its "since" is the largest number there is
    @Test fun `a widget nobody touched does none of it`() = assertFalse(WidgetRules.mayActForPerson(Long.MAX_VALUE))

    // ---- addresses the keyboard reads for a widget ----

    private fun ip(text: String) = java.net.InetAddress.getByName(text).address

    @Test fun `addresses out in the internet are read`() {
        for (address in listOf("1.1.1.1", "8.8.8.8", "93.184.216.34", "172.15.0.1", "172.32.0.1", "100.63.0.1", "100.128.0.1", "2606:4700:4700::1111", "64:ff9b::808:808"))
            assertTrue(WidgetRules.isPublicAddress(ip(address)), address)
    }

    @Test fun `the phone itself and the home network are not`() {
        for (address in listOf("127.0.0.1", "0.0.0.0", "10.0.2.2", "172.16.0.1", "172.31.255.255", "192.168.1.1", "169.254.169.254",
            "100.64.0.1", "192.0.0.8", "198.18.0.1", "224.0.0.1", "255.255.255.255", "::1", "::", "fc00::1", "fd12:3456::1", "fe80::1", "ff02::1",
            "::ffff:192.168.1.1", "::ffff:127.0.0.1", "64:ff9b::c0a8:101", "64:ff9b::7f00:1"))
            assertFalse(WidgetRules.isPublicAddress(ip(address)), address)
    }

    @Test fun `something that is no address at all is not read`() = assertFalse(WidgetRules.isPublicAddress(ByteArray(5)))

    // ---- a file from another app ----

    @Test fun `a file comes through another app's own door`() = assertTrue(WidgetRules.mayImportFrom("content", ownProvider = false))

    // a file:// path would be opened with the keyboard's own rights: its settings, its keys
    @Test fun `a path on the disk is not taken`() {
        assertFalse(WidgetRules.mayImportFrom("file", ownProvider = false))
        assertFalse(WidgetRules.mayImportFrom(null, ownProvider = false))
        assertFalse(WidgetRules.mayImportFrom("http", ownProvider = false))
    }

    @Test fun `the keyboard's own doors are not taken either`() = assertFalse(WidgetRules.mayImportFrom("content", ownProvider = true))

    // ---- nobody to ask ----

    @Test fun `a refusal of the subscription is named and costs nothing`() {
        val refused = AiException.Subscription(helium314.keyboard.ai.KvaProblem.KVA_OUT)
        assertEquals("subscription", WidgetRules.askError(refused))
        assertFalse(WidgetRules.countsAsSpent(refused))
    }

    @Test fun `with the subscription on it is the subscription that cannot answer`() {
        assertEquals("subscription", WidgetRules.nobodyToAsk(keyFrog = false, subscriptionOn = true))
        assertEquals("no key", WidgetRules.nobodyToAsk(keyFrog = true, subscriptionOn = true))
        assertEquals("no key", WidgetRules.nobodyToAsk(keyFrog = false, subscriptionOn = false))
    }
}
