// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: a photo or a contact the person picks on the phone's own screen, for the message they write
package helium314.keyboard.widgets

import android.content.Intent
import android.os.SystemClock
import java.io.File

/**
 * A keyboard cannot show the photo picker or the contacts: [WidgetPickActivity] does, and the keyboard hides
 * while it is open. What the person picks waits here until the keyboard is back on the same app (450 ms after
 * the picker closes, or when they tap the field again), then goes into the field. It never goes into another
 * app, never to the widget's page, and is forgotten after [WidgetRules.PICK_WAIT_MS].
 */
object WidgetPick {
    enum class Kind { PHOTO, PHONE, EMAIL, CALENDAR, PICTURE, APP, PLACE, QR }

    sealed class Found {
        data class Text(val text: String) : Found()
        data class Image(val file: File, val type: String) : Found()
    }

    private class Waiting(val found: Found, val app: String?, val at: Long)

    private var waiting: Waiting? = null
    /** the app whose field the picker was opened for */
    private var launchedFrom: String? = null

    val isWaiting get() = waiting != null

    /** True when what was picked for [launchedFrom] may go into the field of [nowIn], [age] ms later. */
    fun mayDeliver(launchedFrom: String?, nowIn: String?, age: Long): Boolean =
        launchedFrom != null && launchedFrom == nowIn && age in 0..WidgetRules.PICK_WAIT_MS

    /** The kind of contact a widget asks for by its word, or null. */
    fun contactKind(word: String): Kind? = when (word.trim().lowercase()) {
        "phone" -> Kind.PHONE
        "email" -> Kind.EMAIL
        else -> null
    }

    /** [text] as it goes after [before]: a space between it and a word or a sentence's mark, none after a bracket or a line break. */
    fun spaced(before: CharSequence?, text: String): String {
        val last = before?.lastOrNull() ?: return text
        return if (last.isLetterOrDigit() || last in ".,:;!?") " $text" else text
    }

    internal fun put(found: Found, app: String?, at: Long) {
        waiting = Waiting(found, app, at)
    }

    /** What may go into the field of [nowIn] now, taken once; anything too old is dropped. */
    internal fun takeFor(nowIn: String?, now: Long): Found? {
        val w = waiting ?: return null
        if (now - w.at > WidgetRules.PICK_WAIT_MS) { waiting = null; return null }
        if (!mayDeliver(w.app, nowIn, now - w.at)) return null
        waiting = null
        return w.found
    }

    internal fun clear() {
        waiting = null
        launchedFrom = null
    }

    /** Opens the phone's screen for [kind]; called on the main thread right after a tap on the widget. */
    fun start(kind: Kind, offer: AppOffers.Offer? = null) {
        val ime = WidgetHost.ime ?: return
        launchedFrom = ime.currentInputEditorInfo?.packageName
        try {
            ime.startActivity(Intent(ime, WidgetPickActivity::class.java).putExtra(WidgetPickActivity.KIND, kind.name)
                .putExtra(WidgetPickActivity.APP, offer?.packageName).putExtra(WidgetPickActivity.APP_SCREEN, offer?.activity)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            WidgetHost.say("Не получилось открыть")
        }
    }

    /** What the picker brought: it waits for the keyboard to come back. */
    fun found(found: Found) {
        put(found, launchedFrom, SystemClock.uptimeMillis())
        // the keyboard needs a moment to come back, when it comes back by itself; otherwise the next tap on the field
        for (delay in longArrayOf(450, 1500, 3000)) WidgetHost.main.postDelayed({ deliver() }, delay)
    }

    /** Puts what is waiting into the field, when the keyboard is shown on the app it was picked for. */
    fun deliver() {
        val ime = WidgetHost.ime ?: return
        if (!isWaiting || !ime.isInputViewShown) return
        when (val found = takeFor(ime.currentInputEditorInfo?.packageName, SystemClock.uptimeMillis()) ?: return) {
            is Found.Text -> ime.onTextInput(spaced(ime.currentInputConnection?.getTextBeforeCursor(1, 0), found.text))
            is Found.Image -> WidgetNet.commitImage(found.file, found.type)
        }
    }
}
