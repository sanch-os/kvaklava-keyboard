// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Intent

enum class KvaHeadline { SOON, NONE, WORKS, ENDED }

/**
 * What the subscription's screen shows. [until]: the end of the paid term, in the server's seconds.
 * [showBuy]: the button that opens the site; [showSoldOnSite]: only the words that the site is where it is sold.
 * [deviceActions]: this device is switched on, so it can be switched off and the data deleted.
 */
data class KvaView(
    val headline: KvaHeadline, val until: Long?, val left: Int?, val limit: Int?, val hoursToReset: Int?,
    val showBuy: Boolean, val showSoldOnSite: Boolean, val canEnterCode: Boolean, val deviceActions: Boolean,
)

/**
 * [available]: this build knows a server. [play]: a build for Google Play, which may use a subscription but neither
 * sells it nor leads to where it is sold. [site]: where it is sold, or "".
 */
fun kvaView(state: KvaState, now: Long, available: Boolean, play: Boolean, site: String): KvaView {
    if (!available) return KvaView(KvaHeadline.SOON, null, null, null, null, false, false, false, false)
    val count = state.kva?.takeIf { state.works }?.at(now)
    val showBuy = !state.works && !play && site.isNotEmpty()
    return KvaView(
        headline = when {
            state.works -> KvaHeadline.WORKS
            state.on -> KvaHeadline.ENDED
            else -> KvaHeadline.NONE
        },
        until = state.licence?.periodEnd?.takeIf { state.on && it > 0 },
        left = count?.left,
        limit = count?.limit,
        hoursToReset = count?.let { hoursUntil(it.reset, now) },
        showBuy = showBuy,
        showSoldOnSite = !state.works && !showBuy,
        canEnterCode = !state.works,
        deviceActions = state.on,
    )
}

/** [ours]: the intent is a kvaklava link somebody followed. [link]: what it carries, null when it makes no sense. */
data class KvaIntent(val ours: Boolean, val link: KvaLink?)

fun kvaLinkOf(intent: Intent?): KvaIntent {
    val data = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data
    if (data == null || !data.scheme.equals("kvaklava", ignoreCase = true)) return KvaIntent(false, null)
    return KvaIntent(true, parseKvaLink(data.toString()))
}

/** A link that was followed waits here until the subscription's screen asks the person about it. */
object KvaLinkInbox {
    @Volatile var pending: KvaLink? = null

    fun take(): KvaLink? = pending.also { pending = null }
}

/** The plate of a count that warns: [fill] behind, [ink] for the figures. */
data class KvaWarn(val fill: Int, val ink: Int)

/** Few croaks left: dark on amber. None: white on red. Otherwise nothing to warn about. */
fun kvaWarn(left: Int, low: Int): KvaWarn? = when {
    left <= 0 -> KvaWarn(0xFFCE2C31.toInt(), 0xFFFFFFFF.toInt())
    left <= low -> KvaWarn(0xFFF5A524.toInt(), 0xFF1B1B1B.toInt())
    else -> null
}

/** A day written out in full in [locale]: the screen's own language, which the process's default may not be. */
fun kvaDay(seconds: Long, locale: java.util.Locale): String =
    java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, locale).format(java.util.Date(seconds * 1000))

/** The panel's one pill under the subscription: who answers and how many are left, so there is one thing to tap, not two. */
fun subscriptionPill(name: String, left: Int?): String = if (left == null) name else "$name \u00B7 $left"
