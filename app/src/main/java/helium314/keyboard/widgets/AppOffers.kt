// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava modules: buttons other apps give the keyboard, as in a notes app's «Вставить заметку»
package helium314.keyboard.widgets

import android.content.Context
import android.content.Intent

/**
 * An app offers a button by an exported screen with the action [ACTION]; the screen's label is the button's
 * words. The person allows each app's button once (or says no). A tap opens that screen; the text the person
 * picks there comes back as [Intent.EXTRA_TEXT] and goes into the field. The app gets nothing from the keyboard.
 */
object AppOffers {
    const val ACTION = "app.kvaklava.action.INSERT_TEXT"
    const val MAX_TEXT = 2000
    private const val PREFS = "kvaklava_app_offers"

    data class Offer(val packageName: String, val activity: String, val label: String, val appName: String) {
        val key get() = "$packageName/$activity"
    }

    /** what the phone offered when the keys last started in a field */
    @Volatile var known: List<Offer> = emptyList()
        private set

    /** Text an app gave: trimmed, without control characters other than line breaks and tabs, cut; null when empty. */
    fun cleanText(raw: String?): String? =
        raw?.filter { it == '\n' || it == '\t' || !it.isISOControl() }?.trim()?.take(MAX_TEXT)?.takeIf { it.isNotEmpty() }

    /** The offers the menu shows, each with true when the person has not answered yet. */
    fun visible(offers: List<Offer>, allowed: Set<String>, refused: Set<String>, ownPackage: String): List<Pair<Offer, Boolean>> =
        offers.filter { it.packageName != ownPackage && it.key !in refused }.map { it to (it.key !in allowed) }

    fun shown(context: Context): List<Pair<Offer, Boolean>> {
        val (allowed, refused) = answers(context)
        return visible(known, allowed, refused, context.packageName)
    }

    /** The allowed keys and the refused ones. */
    fun answers(context: Context): Pair<Set<String>, Set<String>> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getStringSet("allowed", emptySet())!!.toSet() to prefs.getStringSet("refused", emptySet())!!.toSet()
    }

    fun allow(context: Context, key: String) = answer(context, key, true)

    fun refuse(context: Context, key: String) = answer(context, key, false)

    private fun answer(context: Context, key: String, yes: Boolean) {
        val (allowed, refused) = answers(context)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet("allowed", if (yes) allowed + key else allowed - key)
            .putStringSet("refused", if (yes) refused - key else refused + key)
            .apply()
    }

    /** Asks the phone which apps offer a button; a removed app's button goes with it. */
    fun refresh(context: Context) {
        val pm = context.packageManager
        known = try {
            pm.queryIntentActivities(Intent(ACTION), 0).mapNotNull { info ->
                val a = info.activityInfo ?: return@mapNotNull null
                if (!a.exported || a.packageName == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm).toString().trim().take(40).ifEmpty { return@mapNotNull null }
                val app = a.applicationInfo.loadLabel(pm).toString().trim().take(30)
                Offer(a.packageName, a.name, label, app)
            }.distinctBy { it.key }.take(10)
        } catch (e: Exception) {
            emptyList()
        }
    }
}
