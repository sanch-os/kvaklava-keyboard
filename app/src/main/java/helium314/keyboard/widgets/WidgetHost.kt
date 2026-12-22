// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: which widget is open and where; notes in docs/superpowers/specs/2026-12-18-keyboard-widgets-spike.md

package helium314.keyboard.widgets

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils

/**
 * Opens and closes widgets, and holds what the parts beside it share: the keyboard, the open pages, and when the
 * person last touched each widget. What a widget may do is in those parts: [WidgetBridge] is the only door from a
 * page, [WidgetKeys] gives it the keyboard's keys, [WidgetVoice] the microphone and reading aloud, [WidgetText]
 * the person's text, [WidgetNet] the network and the model. The decisions themselves are in [WidgetRules].
 */
object WidgetHost {
    /** Width taken from the keys by an open side widget, in pixels; 0 when none is open. Read by ResourceUtils. */
    @JvmStatic
    var sideWidth = 0
        private set

    /** the part of the keyboard's width a side widget takes: at 0.45 the keys beside it were too small to hit */
    private const val SIDE_SHARE = 0.32f

    /** True while a full widget lies over all the keys. Read by KeyboardWrapperView. */
    @JvmStatic
    var coversKeys = false
        private set

    internal var ime: LatinIME? = null
        private set
    private var strip: WidgetStripView? = null
    private var side: WidgetSideView? = null
    private var bar: helium314.keyboard.latin.suggestions.SuggestionStripView? = null
    internal val main = Handler(Looper.getMainLooper())

    var openSide: KeyboardWidget? = null
        private set
    var openStrip: KeyboardWidget? = null
        private set

    /** the page of each open widget, to answer it (a fetched text, a typed key) */
    private val webs = mutableMapOf<KeyboardWidget, WebView>()

    internal fun page(widget: KeyboardWidget): WebView? = webs[widget]

    // ---- when the person last did what: every "only after a tap" rule of the parts reads these ----

    /** when the person last lifted a finger from each widget, and when they opened it: see [WidgetRules.mayStartTyping] */
    private val touched = mutableMapOf<KeyboardWidget, Long>()
    private val opened = mutableMapOf<KeyboardWidget, Long>()

    /** widgets a finger is on right now: a held arrow of a widget goes on moving the cursor; see [WidgetRules.mayMoveCursor] */
    private val fingerDown = mutableSetOf<KeyboardWidget>()

    /** when the person last did something with each widget: opened it, touched it, typed or spoke into it; see [WidgetRules.askRefusal] */
    private val acted = mutableMapOf<KeyboardWidget, Long>()

    /** when the person last lifted a finger from any widget; see [WidgetBridge.open] */
    @Volatile private var lastTouch = 0L

    private fun sinceThen(time: Long?) = time?.let { SystemClock.uptimeMillis() - it } ?: Long.MAX_VALUE

    internal fun sinceTouch(widget: KeyboardWidget) = sinceThen(touched[widget])
    internal fun sinceOpened(widget: KeyboardWidget) = sinceThen(opened[widget])
    internal fun sinceAct(widget: KeyboardWidget) = sinceThen(acted[widget])
    internal fun fingerOn(widget: KeyboardWidget) = widget in fingerDown
    internal fun didAct(widget: KeyboardWidget) { acted[widget] = SystemClock.uptimeMillis() }

    /** One tap, one message: the tap on [widget] is used up. */
    internal fun useTap(widget: KeyboardWidget) { touched.remove(widget) }

    /** True right after a tap on any widget; [useLastTap] makes one tap open one link. */
    internal fun justTapped() = SystemClock.uptimeMillis() - lastTouch <= WidgetRules.TAP_WINDOW_MS
    internal fun useLastTap() { lastTouch = 0 }

    internal fun fieldKind(): FieldKind = Settings.getValues().let { FieldKind(it.mInputAttributes.mIsPasswordField, it.mIncognitoModeEnabled) }

    private fun fieldId(info: EditorInfo?) = info?.let { FieldId(it.packageName, it.fieldId, it.inputType) }

    /** the field the person is in now, as far as the keyboard can tell */
    internal fun currentField(): FieldId? = fieldId(ime?.currentInputEditorInfo)

    // ---- the keyboard's own moments ----

    /** Called each time the keyboard builds its views (a theme change builds them again). */
    @JvmStatic
    fun attach(latinIme: LatinIME, inputView: View) {
        WidgetVoice.cancelListening() // the views are built again: what the old ones started ends with them
        previewed = null
        ime = latinIme
        strip = inputView.findViewById(R.id.widget_strip_view)
        side = inputView.findViewById(R.id.widget_side_view)
        bar = inputView.findViewById(R.id.suggestion_strip_view)
        pressed.values.forEach { it.destroy() }
        pressed.clear()
        endPress.values.forEach { main.removeCallbacks(it) }
        endPress.clear()
        // new views start empty: forget what was open, so the keys get their whole width back
        sideWidth = 0
        coversKeys = false
        openSide = null
        openStrip = null
        webs.clear()
        WidgetKeys.reset()
        touched.clear()
        opened.clear()
        acted.clear()
        WidgetText.reset()
        fingerDown.clear()
        hereApp = null // the new views are empty: the app's own widget opens again
        autoDone = false
        autoOpened = null
        refreshButtons()
    }

    /**
     * The keyboard is on screen again. The settings may have changed meanwhile: a widget deleted there closes,
     * and one whose internet was switched off loses it without waiting to be reopened.
     */
    fun onShown() {
        val ime = ime ?: return
        for (widget in listOfNotNull(openSide, openStrip)) {
            when {
                widget.userFile?.exists() == false -> close(widget)
                // an open page still holds what it read before the clearing, and would save it again.
                // Posted: this runs while the window tells its views it is visible, and a page made in the
                // middle of that never hears it and stays blank.
                memoryCleared.remove(widget.isUser to widget.file) -> main.post { reload(widget) }
                else -> webs[widget]?.settings?.blockNetworkLoads = !WidgetAccess.online(ime, widget)
            }
        }
        memoryCleared.clear()
        main.post { WidgetPick.deliver() } // a photo or a contact picked while the keyboard was away
        sayWaiting()
        refreshButtons() // a button widget deleted in the settings leaves the top bar
        ime?.applicationContext?.let { c -> Showcase.checkDaily(c) { offerUpdate(it) } } // new versions of showcase widgets
    }

    /** widgets (own or built-in, file name) whose memory the person cleared in the settings since the keyboard was last shown */
    private val memoryCleared = mutableSetOf<Pair<Boolean, String>>()

    /** The settings page cleared the memory of [widget]: if it is open, it starts again when the keyboard shows. */
    fun onMemoryCleared(widget: KeyboardWidget) { memoryCleared += widget.isUser to widget.file }

    /**
     * The keyboard starts on a field, new or the same again. If the person moved to another field, whatever a
     * widget was being typed, said, read or changed there is over: the keys are the app's again.
     */
    @JvmStatic
    fun onStartInput(info: EditorInfo?, restarting: Boolean) {
        val now = fieldId(info)
        WidgetKeys.onStartInput(now, restarting)
        WidgetVoice.onStartInput(now, restarting)
        WidgetText.onStartInput(now, restarting)
        autoOpen(info)
        ime?.let { KvaShortcuts.refresh(it) } // «:адрес» uses what the personal dictionary holds now
        ime?.applicationContext?.let { c -> Thread { AppOffers.refresh(c) }.start() } // buttons other apps offer
        sayWaiting() // back from the clock app the keyboard's window never hid: only its keys start again
        main.post { WidgetPick.deliver() }
    }

    // ---- a widget that opens by itself in an app the person tied it to ----

    /** the app the keyboard was in last, whether its widget was already seen to for this stay, and the widget the keyboard opened itself */
    private var hereApp: String? = null
    private var autoDone = false
    private var autoOpened: KeyboardWidget? = null

    /**
     * The person came to an app: the widget tied to it opens, once for the stay. It opens as if nobody touched
     * it: no keys, no reading, no spending until the person taps it. Leaving the app closes what the keyboard
     * opened itself; a widget the person closed by hand stays closed until they come back.
     */
    private fun autoOpen(info: EditorInfo?) {
        val ime = ime ?: return
        val app = info?.packageName
        if (app != hereApp) {
            hereApp = app
            autoDone = false
            autoOpened?.let { if (isOpen(it)) close(it) }
            autoOpened = null
        }
        if (autoDone || info == null) return
        val id = WidgetShelf.autoOpen(ime, app) ?: return
        // a password field does not use the stay up: the widget opens at the next field of the app
        if (WidgetField.textKind(info.inputType) == "password") return
        autoDone = true
        val widget = KeyboardWidget.all(ime).firstOrNull { it.id == id } ?: return
        if (isOpen(widget)) return
        val occupied = when (widget.place) {
            KeyboardWidget.Place.STRIP -> openStrip != null || previewed != null
            KeyboardWidget.Place.SIDE -> openSide != null
            else -> true
        }
        if (!WidgetRules.mayAutoOpen(widget.place, password = false, WidgetAccess.unanswered(ime, widget).isNotEmpty(), occupied)) return
        open(widget, byPerson = false)
        autoOpened = widget
    }

    private fun herePackage(): String? = ime?.currentInputEditorInfo?.packageName

    /** The name of the app the person is in, when the phone tells it to a keyboard; null otherwise. */
    fun hereName(): String? {
        val ime = ime ?: return null
        val app = herePackage() ?: return null
        return try {
            ime.packageManager.getApplicationLabel(ime.packageManager.getApplicationInfo(app, 0)).toString().trim().take(20).ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }

    /** May [widget] be tied to an app at all, and is there an app to tie it to? */
    fun canAutoOpen(widget: KeyboardWidget): Boolean =
        herePackage() != null && WidgetRules.mayAutoOpen(widget.place, password = false, unanswered = false, occupied = false)

    fun autoOpensHere(widget: KeyboardWidget): Boolean = ime?.let { WidgetShelf.autoOpen(it, herePackage()) == widget.id } ?: false

    /** Ties [widget] to the app the person is in (it opens now, and each time they come back), or unties it. */
    fun setAutoOpenHere(widget: KeyboardWidget, on: Boolean) {
        val ime = ime ?: return
        WidgetShelf.setAutoOpen(ime, herePackage(), if (on) widget.id else null)
        if (on) {
            hereApp = herePackage()
            autoDone = true
            autoOpened = widget // it leaves with the app, like one the keyboard opened
            if (!isOpen(widget)) open(widget)
        } else if (autoOpened == widget) autoOpened = null
        strip?.refreshMenu()
    }

    /** The keyboard left the screen: nothing a widget started goes on behind the person's back. */
    fun onHidden() {
        pressed.keys.toList().forEach { close(it) }
        WidgetVoice.cancelListening()
        WidgetVoice.stopSpeaking()
        WidgetKeys.stop(tookBack = false)
        WidgetText.onHidden()
    }

    /** The one sign above the keys: the microphone first, since it matters more, then the keys, then a changed text. */
    internal fun refreshSign() {
        val strip = strip ?: return
        val heard = WidgetVoice.heardFor
        val typed = WidgetKeys.typing
        val changed = WidgetText.changedBy
        when {
            heard != null -> strip.showSign("🎤  Слушаю для «${heard.title}»", "Стоп", WidgetStripView.RED) { WidgetVoice.stopFromSign() }
            typed != null -> strip.showSign("⌨  Буквы идут в «${typed.title}»", "Вернуть") { WidgetKeys.takeBack() }
            changed != null -> strip.showSign("✏️  «${changed.title}» изменил текст", "Как было") {
                if (!WidgetText.undo()) say("Текст уже изменился")
            }
            else -> strip.showSign(null)
        }
    }

    // ---- what the rest of the keyboard asks: the parts answer ----

    /** True while a widget has the microphone: hold-to-dictate waits, the frog's own screen takes it over. */
    @JvmStatic
    val isListening: Boolean get() = WidgetVoice.isListening

    /** Lets the microphone go at once; the page is told it was stopped and gets no words. */
    @JvmStatic
    fun cancelListening() = WidgetVoice.cancelListening()

    /** Ends reading aloud; also when the frog or hold-to-dictate opens the microphone, which would hear it. */
    @JvmStatic
    fun stopSpeaking() = WidgetVoice.stopSpeaking()

    /**
     * A key of the keyboard, offered to a widget that asked to be typed into. True when the widget took it.
     * Only letters, backspace and enter go; shift, the symbol pages and every other key work as always.
     */
    @JvmStatic
    fun captureKey(code: Int): Boolean = WidgetKeys.captureKey(code)

    /** A key that types several characters at once (".com"), offered the same way. */
    @JvmStatic
    fun captureText(text: String?): Boolean = WidgetKeys.captureText(text)

    // ---- the menu, opening and closing ----

    /** Every widget on the phone, in the menu's order: the pinned ones, a few opened last, then the rest. See [WidgetShelf]. */
    fun widgets(): List<KeyboardWidget> = ime?.let { WidgetShelf.sorted(it, KeyboardWidget.all(it)) } ?: emptyList()

    fun toggleMenu() {
        strip?.toggleMenu(widgets())
    }

    /** Opens the menu (or keeps it open), so a widget the frog just made is there to be seen. */
    fun showMenu() {
        strip?.toggleMenu(widgets(), keepOpen = true)
    }

    /** The pinned widgets as a drag in the menu left them. */
    fun setPinned(ids: List<String>, reveal: KeyboardWidget? = null) {
        val ime = ime ?: return
        WidgetShelf.setPinned(ime, ids)
        strip?.updateWidgets(widgets(), reveal)
        refreshButtons()
    }

    /** One row of chips, or two rows of bigger ones. */
    fun setLargeMenu(on: Boolean) {
        val ime = ime ?: return
        WidgetShelf.setLarge(ime, on)
        strip?.refreshMenu()
    }

    /** Pins [widget] to the front of the menu, or takes the pin off; the menu shows the new order at once. */
    fun togglePin(widget: KeyboardWidget) {
        val ime = ime ?: return
        WidgetShelf.togglePin(ime, widget)
        strip?.updateWidgets(widgets(), reveal = widget)
        refreshButtons()
    }

    /** True while the widget's page lives: it is on screen, or it is a button widget just pressed. */
    fun isOpen(widget: KeyboardWidget) = widget == openSide || widget == openStrip || widget in pressed

    /** every widget whose page lives now */
    private fun live(): List<KeyboardWidget> = listOfNotNull(openSide, openStrip) + pressed.keys

    fun toggle(widget: KeyboardWidget) {
        when {
            widget.place == KeyboardWidget.Place.BUTTON -> press(widget)
            isOpen(widget) -> close(widget)
            else -> open(widget)
        }
    }

    /** [byPerson] is false when the keyboard opens the widget itself: then nothing counts as the person's act. */
    fun open(widget: KeyboardWidget, byPerson: Boolean = true) {
        val ime = ime ?: return
        if (widget.place == KeyboardWidget.Place.BUTTON) return // nothing of a button widget opens: it is pressed, see [press]
        // everything the widget asks for is put to the person once, before the first opening;
        // "no" to all of it still opens the widget, backing out opens nothing
        val unanswered = WidgetAccess.unanswered(ime, widget)
        if (unanswered.isNotEmpty()) {
            val granted = WidgetAccess.asked(widget).filter { it !in unanswered && WidgetAccess.answer(ime, widget, it) == true }.toSet()
            strip?.askPermissions(widget, unanswered, emptyMap(), granted) { answers ->
                if (answers == null) return@askPermissions
                answers.forEach { (permission, allowed) -> WidgetAccess.setAnswer(ime, widget, permission, allowed) }
                open(widget)
            }
            return
        }
        when (widget.place) {
            KeyboardWidget.Place.STRIP -> {
                openStrip = widget
                strip?.showWidget(widget)
            }
            KeyboardWidget.Place.FULL -> {
                if (openSide != null) close(openSide!!)
                openSide = widget
                coversKeys = true
                side?.showWidget(widget)
            }
            KeyboardWidget.Place.SIDE -> {
                coversKeys = false
                openSide = widget
                sideWidth = (ResourceUtils.getDefaultKeyboardWidth(ime) * SIDE_SHARE).toInt()
                side?.showWidget(widget)
                KeyboardSwitcher.getInstance().reloadKeyboard() // the keys are rebuilt narrower
            }
            KeyboardWidget.Place.BUTTON -> return
        }
        // another widget took the previewed one's place (two strips cannot be open at once): its bar goes with it.
        // A button widget takes no place, so its bar stays until the person chooses.
        if (previewed != null && previewed != widget && previewed?.place != KeyboardWidget.Place.BUTTON &&
            previewed !in listOfNotNull(openSide, openStrip)) endPreview()
        if (byPerson) {
            opened[widget] = SystemClock.uptimeMillis()
            didAct(widget)
            WidgetKeys.onOpened(widget)
            // the menu on screen keeps its order (chips must not jump under the finger); the next time it opens, this one is among the recent
            WidgetShelf.noteOpened(ime, widget)
        }
        strip?.refreshMenu()
    }

    fun close(widget: KeyboardWidget) {
        // a button widget's page ends after every press: the frog's bar above it is not over with that
        if (widget.place != KeyboardWidget.Place.BUTTON && previewed?.file == widget.file && previewed?.isUser == widget.isUser) endPreview()
        endPress.remove(widget)?.let { main.removeCallbacks(it) }
        val wasPressed = pressed.remove(widget)?.also { it.destroy() } != null
        WidgetKeys.onClosed(widget)
        WidgetVoice.onClosed(widget)
        WidgetText.onClosed(widget)
        fingerDown.remove(widget)
        webs.remove(widget)
        touched.remove(widget)
        opened.remove(widget)
        acted.remove(widget)
        if (widget == openStrip) {
            openStrip = null
            strip?.hideWidget()
        }
        if (widget == openSide) {
            openSide = null
            val narrowed = sideWidth > 0
            sideWidth = 0
            coversKeys = false
            side?.hideWidget()
            if (narrowed) KeyboardSwitcher.getInstance().reloadKeyboard()
        }
        strip?.refreshMenu()
        if (wasPressed) refreshButtons()
    }

    // ---- a button widget: an icon in the top bar, a page nobody sees ----

    /** the pages of the button widgets pressed a moment ago, and what ends each of them */
    private val pressed = mutableMapOf<KeyboardWidget, WebView>()
    private val endPress = mutableMapOf<KeyboardWidget, Runnable>()

    /**
     * The person tapped a button widget's icon (or its chip in the menu). Its page is made, never shown, and
     * `window.onKvaKlavaPress()` is called in it; this tap is the person's tap for everything that needs one.
     * The page lives until it calls `KvaKlava.close()`, for [WidgetRules.BUTTON_LIFE_MS] at most, and never
     * past the keyboard leaving the screen. Whatever it asks for is put to the person first, as for any widget.
     */
    fun press(widget: KeyboardWidget) {
        val ime = ime ?: return
        val strip = strip ?: return
        val unanswered = WidgetAccess.unanswered(ime, widget)
        if (unanswered.isNotEmpty()) {
            val granted = WidgetAccess.asked(widget).filter { it !in unanswered && WidgetAccess.answer(ime, widget, it) == true }.toSet()
            strip.askPermissions(widget, unanswered, emptyMap(), granted) { answers ->
                if (answers == null) return@askPermissions
                answers.forEach { (permission, allowed) -> WidgetAccess.setAnswer(ime, widget, permission, allowed) }
                press(widget)
            }
            return
        }
        if (widget in pressed) firePress(widget) // the page is still there: the same page is pressed again
        else pressed[widget] = createWebView(strip, widget) { firePress(widget) }
        endPress.remove(widget)?.let { main.removeCallbacks(it) }
        val end = Runnable { close(widget) }
        endPress[widget] = end
        main.postDelayed(end, WidgetRules.BUTTON_LIFE_MS)
        WidgetShelf.noteOpened(ime, widget)
        strip.refreshMenu()
        refreshButtons()
    }

    private fun firePress(widget: KeyboardWidget) {
        if (widget !in pressed) return
        val now = SystemClock.uptimeMillis()
        lastTouch = now
        touched[widget] = now
        acted[widget] = now
        opened[widget] = now
        call(widget, "onKvaKlavaPress", "")
    }

    /** A line a button widget says over the keyboard, since it has no page to say it on. */
    internal fun note(widget: KeyboardWidget, text: String) {
        val words = text.trim()
        if (isOpen(widget) && WidgetRules.mayNote(widget.place, words.length, sinceAct(widget))) say(words)
    }

    /** Puts the pinned button widgets into the top bar; one whose page is still at work is pale. */
    internal fun refreshButtons() {
        val ime = ime ?: return
        val buttons = WidgetShelf.buttons(KeyboardWidget.all(ime), WidgetShelf.pinned(ime))
        bar?.setWidgetButtons(buttons.map { widget ->
            helium314.keyboard.latin.suggestions.SuggestionStripView.WidgetButton(widget.icon, widget.title, busy = widget in pressed) { press(widget) }
        })
    }

    /** Hold on "+": the row of widgets appears and follows the finger until it lets go. */
    fun startHold(rawX: Float) {
        strip?.startHold(widgets(), rawX)
    }

    fun holdMove(rawX: Float) { strip?.holdMove(rawX) }

    fun endHold() { strip?.endHold() }

    /** Opens the file picker; the keyboard itself cannot. */
    fun addFromFile() {
        val ime = ime ?: return
        ime.startActivity(android.content.Intent(ime, WidgetImportActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Opens the phone's share sheet with a copy of the widget's file; the person picks where it goes. */
    fun share(widget: KeyboardWidget) {
        val ime = ime ?: return
        try {
            ime.startActivity(WidgetShare.intent(ime, widget) ?: return)
        } catch (e: Exception) {
            say("Не получилось поделиться")
        }
    }

    /** Sends the person's widget to the showcase; they said yes beside its chip. The answer comes as a line. */
    fun sendToShowcase(widget: KeyboardWidget) {
        val ime = ime ?: return
        say("Отправляю…")
        Showcase.send(ime, widget) { say(it) }
    }

    /** Opens the showcase's list on a screen of its own: a row of chips has no room for what each widget does. */
    fun openShowcase() {
        val ime = ime ?: return
        ime.startActivity(android.content.Intent(ime, WidgetImportActivity::class.java)
            .setAction(WidgetImportActivity.ACTION_SHOWCASE).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** A showcase widget has a new version: the bar above the keys asks, unless the frog's bar is up. */
    private fun offerUpdate(entries: List<Showcase.Entry>) {
        val ime = ime ?: return
        val strip = strip ?: return
        if (previewed != null || strip.isPreviewShown) return
        val entry = entries.first()
        strip.showPreview("У виджета «${entry.title}» новая версия. Обновить?", listOf(
            Triple("Обновить", WidgetStripView.GREEN) {
                strip.showPreview(null)
                ime.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("kvaklava://vidzhety/${entry.id}"),
                    ime, WidgetImportActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            Triple("Не сейчас", null) { strip.showPreview(null); Showcase.putOff(ime, entry) },
        ))
    }

    fun canSendToShowcase(widget: KeyboardWidget): Boolean = ime?.let { Showcase.canSend(it, widget) } == true

    fun showcaseQuestion(widget: KeyboardWidget): String = ime?.let { Showcase.question(Showcase.authorShown(it, widget)) }.orEmpty()

    /** Removes a person's own widget, closing it first if it is open. */
    fun delete(widget: KeyboardWidget) {
        live().firstOrNull { it.isUser == widget.isUser && it.file == widget.file }?.let { close(it) }
        val ime = ime ?: return
        KeyboardWidget.delete(ime, widget)
        strip?.toggleMenu(widgets(), keepOpen = true)
        refreshButtons()
    }

    /** The same card again, from the menu, with the answers as they stand; an open widget starts again to pick them up. */
    fun editPermissions(widget: KeyboardWidget) {
        val ime = ime ?: return
        val asked = WidgetAccess.asked(widget)
        if (asked.isEmpty()) return
        strip?.askPermissions(widget, asked, asked.associateWith { WidgetAccess.answer(ime, widget, it) == true }, emptySet()) { answers ->
            if (answers == null) return@askPermissions
            answers.forEach { (permission, allowed) -> WidgetAccess.setAnswer(ime, widget, permission, allowed) }
            if (isOpen(widget)) reload(widget)
        }
    }

    /** Shows the widget's file as it is now; used after the frog changed it or put it back. */
    fun reload(widget: KeyboardWidget) {
        if (ime == null) return
        val all = widgets()
        strip?.updateWidgets(all)
        refreshButtons() // the file's icon or place may have changed
        val open = live().firstOrNull { it.userFile == widget.userFile && it.file == widget.file } ?: return
        close(open)
        // the file was rewritten: its tags (place, internet) may have changed too
        all.firstOrNull { it.file == widget.file && it.isUser == widget.isUser }?.let { open(it) }
    }

    /** The person's widget that is open now, if any: the one the frog changes when asked to "fix the widget". */
    fun openUserWidget(): KeyboardWidget? = listOfNotNull(openSide, openStrip).firstOrNull { it.isUser }

    /** The widget that is open now, the person's own first: what "этот виджет" means to the frog. */
    fun openWidget(): KeyboardWidget? = openUserWidget() ?: openSide ?: openStrip

    // ---- the frog's bar above a widget it just made ----

    /** the widget under the frog's bar, if any */
    private var previewed: KeyboardWidget? = null

    /**
     * A widget the frog just [made] (or changed): it opens at once, and above it a bar says what is [left] of the
     * plan and lets the person keep it, say what to redo, or drop it; one that [replaced] an older version (a change,
     * or a new widget under a name the person already had) is put back as it was instead. [doubt]: the check
     * still found something wrong, and the bar says so.
     * The bar goes with a choice and with the widget closing.
     */
    fun preview(widget: KeyboardWidget, made: Boolean, left: Pair<Int, Int>?, replaced: Boolean = !made, doubt: Boolean = false) {
        val ime = ime ?: return
        val all = widgets()
        strip?.updateWidgets(all)
        val now = all.firstOrNull { it.isUser && it.file == widget.file } ?: return
        live().firstOrNull { it.isUser && it.file == now.file }?.let { close(it) }
        open(now) // a button widget has nothing to open: its icon is in the top bar, for the person to try
        refreshButtons()
        previewed = now
        strip?.showPreview(WidgetRules.previewLabel(now.title, made, doubt, left), listOf(
            Triple("Оставить", WidgetStripView.GREEN) { endPreview() },
            Triple("Переделать", null) { KeyboardSwitcher.getInstance().startAiWidgetRedo(now.file) },
            // a new widget that took the place of an older one of the same name is not deleted: the older one comes back
            if (!replaced) Triple("Удалить", WidgetStripView.RED) { endPreview(); delete(now) }
            else Triple("Как был", null) { endPreview(); WidgetMaker.revert(ime, now)?.let { reload(it) } },
        ))
    }

    private fun endPreview() {
        if (previewed == null) return
        previewed = null
        strip?.showPreview(null)
    }

    // ---- the pages ----

    /** Calls a function of the widget's page, if the page has it. [argument] is JavaScript already. */
    internal fun call(widget: KeyboardWidget, function: String, argument: String) {
        // these two characters end a line in JavaScript but not in JSON
        val safe = argument.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
        main.post { webs[widget]?.evaluateJavascript("window['$function'] && window['$function']($safe)", null) }
    }

    /**
     * A line from the keyboard to the person, shown above the keys for a few seconds. Not a toast: the phone
     * drops a toast from an app whose notifications are off, which is how a keyboard usually stands.
     */
    internal fun say(text: String) {
        if (ime?.isInputViewShown == true) strip?.showNote(text) else unsaid = text to SystemClock.uptimeMillis()
    }

    /**
     * A line about something another app was just asked to do: that app may pass a screen over the keyboard, so
     * the line waits for the keyboard to be back, or is shown in a moment if the keyboard stayed.
     */
    internal fun sayAfterOtherApp(text: String) {
        val said = text to SystemClock.uptimeMillis()
        unsaid = said
        main.postDelayed({
            if (unsaid === said && ime?.isInputViewShown == true) { unsaid = null; strip?.showNote(text) }
        }, 1500)
    }

    /**
     * The line kept while the keyboard was away, once the keyboard is back. Called both when its window shows and
     * when its keys start in a field: back from the clock app only the second happens. The keyboard may flash up
     * and away again while another app's screen closes, so the line waits until it stays.
     */
    private fun sayWaiting() {
        val said = unsaid ?: return
        main.postDelayed({
            if (unsaid !== said || ime?.isInputViewShown != true) return@postDelayed
            unsaid = null
            if (WidgetRules.sayLater(SystemClock.uptimeMillis() - said.second)) strip?.showNote(said.first)
        }, 700)
    }

    /** a line said while the keyboard was hidden, and when */
    private var unsaid: Pair<String, Long>? = null

    /**
     * A WebView that can show a widget and nothing else: no files, no leaving the page, and no network
     * unless the widget's file asks for it and the person allowed it.
     */
    @SuppressLint("SetJavaScriptEnabled")
    fun createWebView(view: View, widget: KeyboardWidget, onLoaded: (() -> Unit)? = null): WebView = WebView(view.context).apply {
        webs[widget] = this
        settings.javaScriptEnabled = true
        settings.blockNetworkLoads = !WidgetAccess.online(view.context, widget)
        settings.allowFileAccess = false // the widget's own file still loads: android_asset is not affected
        settings.allowContentAccess = false
        settings.textZoom = 100 // the widget lays itself out; the system font size would break its grid
        setBackgroundColor(Color.TRANSPARENT)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun onPageFinished(view: WebView, url: String?) { onLoaded?.invoke() }
        }
        // a link may only be opened right after the person touched the widget, never by a script on its own
        @Suppress("ClickableViewAccessibility")
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> fingerDown += widget
                MotionEvent.ACTION_CANCEL -> fingerDown -= widget
                MotionEvent.ACTION_UP -> {
                    fingerDown -= widget
                    lastTouch = SystemClock.uptimeMillis()
                    touched[widget] = lastTouch
                    acted[widget] = lastTouch
                }
            }
            false
        }
        // a held finger must not select the widget's text: the system's Copy / Share / Web search bar has no place in a keyboard
        setOnLongClickListener { true }
        isLongClickable = false
        addJavascriptInterface(WidgetBridge(widget), "KvaKlava")
        widget.loadInto(this)
    }
}
