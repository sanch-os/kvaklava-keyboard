// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import java.net.URLDecoder
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

// The subscription in the keyboard's own words. Nothing here touches the network, the disk or Android:
// these are the rules, and KvaModelTest reads them one by one.
// A "kva" (croak) is one press of the frog paid for by the subscription.

private const val DAY_SECONDS = 86_400L

/** How many croaks are [left] of today's [limit]; a new day starts at [reset] (seconds, midnight UTC). */
data class Kva(val left: Int, val limit: Int, val reset: Long) {
    /** The count as it stands at [now]: what the phone remembers from yesterday is full again today. */
    fun at(now: Long): Kva = if (now < reset) this else Kva(limit, limit, (now / DAY_SECONDS + 1) * DAY_SECONDS)
}

/** What the server says about the subscription itself. [periodEnd]: seconds. */
data class KvaLicence(val status: String, val plan: String, val periodEnd: Long) {
    /** "grace" is a payment that did not go through yet: the server still serves it. */
    val works: Boolean get() = status == "active" || status == "grace"
}

/** Everything this phone knows about its subscription. [token]: the device key, empty when it is not switched on. */
data class KvaState(val token: String = "", val licence: KvaLicence? = null, val kva: Kva? = null, val low: Int = 20) {
    val on: Boolean get() = token.isNotEmpty()
    val works: Boolean get() = on && licence?.works == true

    /** Worth sending a press to the gateway. An unknown count is not a zero: the server will say. */
    fun usable(now: Long): Boolean = works && (kva == null || kva.at(now).left > 0)

    /** The number shown by the frog: only when few are left, so that a full day stays quiet. */
    fun countToShow(now: Long): Int? {
        if (!works) return null
        val left = kva?.at(now)?.left ?: return null
        return left.takeIf { it <= low }
    }
}

/** A refusal of the gateway the person can do something about. */
enum class KvaProblem { ENDED, KVA_OUT, DEVICE_OFF, NO_SUCH_CODE, DEVICE_LIMIT, TOO_LONG, UPDATE, FAIR_USE, TOO_OFTEN, PAUSED, MODEL_DOWN }

/** [code]: the gateway's `error.code`. Null for errors of the keyboard or of the server itself. */
fun kvaProblem(code: String): KvaProblem? = when (code) {
    "subscription_inactive" -> KvaProblem.ENDED
    "quota_exhausted" -> KvaProblem.KVA_OUT
    "invalid_token" -> KvaProblem.DEVICE_OFF
    "invalid_code" -> KvaProblem.NO_SUCH_CODE
    "device_limit" -> KvaProblem.DEVICE_LIMIT
    "too_large" -> KvaProblem.TOO_LONG
    "update_required" -> KvaProblem.UPDATE
    "fair_use" -> KvaProblem.FAIR_USE
    "rate_limited" -> KvaProblem.TOO_OFTEN
    "paused" -> KvaProblem.PAUSED
    "upstream_unavailable" -> KvaProblem.MODEL_DOWN
    else -> null
}

/** Whole hours until [reset], rounded up: "in 0 hours" would read as "now", which it is not. */
fun hoursUntil(reset: Long, now: Long): Int = ((reset - now + 3599) / 3600).coerceAtLeast(1).toInt()

sealed interface KvaLink {
    /** the subscription's code itself */
    data class Code(val code: String) : KvaLink
    /** the number of a purchase: lives a week, so a leaked link is worth less than a leaked code */
    data class Claim(val claim: String) : KvaLink
}

private const val LINK_START = "kvaklava://on?"
private const val MAX_LINK = 256
// letters, digits, a space, an underscore and the dashes a messenger may have put in place of a hyphen
private val LINK_CODE = Regex("[\\p{L}\\p{N} _\\-\\u2010-\\u2015\\u2212]{1,64}")
private val LINK_CLAIM = Regex("[A-Za-z0-9_-]{22,64}")

/**
 * What a `kvaklava://on?code=…` or `kvaklava://on?claim=…` link asks for, or null.
 * Any app or web page can fire such a link, so it is read narrowly: one parameter, a short value, plain symbols.
 * Whether the code exists is the server's business; the link only fills the form, it never switches anything on.
 */
fun parseKvaLink(uri: String?): KvaLink? {
    if (uri == null || uri.length > MAX_LINK || !uri.startsWith(LINK_START, ignoreCase = true)) return null
    val parameter = uri.substring(LINK_START.length)
    if ('&' in parameter) return null
    val name = parameter.substringBefore('=', "")
    val value = try {
        URLDecoder.decode(parameter.substringAfter('=', ""), "UTF-8")
    } catch (e: IllegalArgumentException) {
        return null
    }
    return when {
        name == "code" && LINK_CODE.matches(value) -> KvaLink.Code(value)
        name == "claim" && LINK_CLAIM.matches(value) -> KvaLink.Claim(value)
        else -> null
    }
}

enum class TextSource { SUBSCRIPTION, OWN_KEY, NONE }

/**
 * Who changes the text in a press made at [now]: the [frog] the person picked, or nobody. A subscription that cannot
 * answer never hands the press to the person's key, nor the key to the subscription. [ownKey]: they have a model of their own.
 */
fun textSource(frog: Frog, state: KvaState, ownKey: Boolean, now: Long): TextSource = when (frog) {
    Frog.KVA -> if (state.usable(now)) TextSource.SUBSCRIPTION else TextSource.NONE
    Frog.OWN_KEY -> if (ownKey) TextSource.OWN_KEY else TextSource.NONE
    Frog.DICTATION -> TextSource.NONE
}

/**
 * Who answers a widget's own question to the model. The picked [frog] decides, as for a press: the subscription
 * frog never spends the person's key, nor the key frog the subscription. With the dictation frog nobody was
 * picked for text, so the person's own model answers when there is one (it costs them nothing extra), and the
 * subscription otherwise: widgets are part of it, and the person allowed this widget the model by name.
 */
fun widgetTextSource(frog: Frog, state: KvaState, ownKey: Boolean, now: Long): TextSource = when {
    frog != Frog.DICTATION -> textSource(frog, state, ownKey, now)
    ownKey -> TextSource.OWN_KEY
    state.usable(now) -> TextSource.SUBSCRIPTION
    else -> TextSource.NONE
}

/**
 * How speech is recognized. "By subscription" holds only while the [subscription] can be used; after that the
 * sound goes where it went [before] that choice, never to a place the person has not picked themself.
 */
fun voiceMode(chosen: SttMode, subscription: Boolean, before: SttMode): SttMode = when {
    chosen != SttMode.SUBSCRIPTION || subscription -> chosen
    before == SttMode.SUBSCRIPTION -> SttMode.SYSTEM
    else -> before
}

enum class KvaNote { ENDED, OUT }

/** Why a phone with the subscription switched on did this press without it, or null when it did not. */
fun kvaNote(state: KvaState, now: Long): KvaNote? = when {
    !state.on || state.usable(now) -> null
    !state.works -> KvaNote.ENDED
    else -> KvaNote.OUT
}

/**
 * True when the phone believes something that no press will ever correct: with the subscription ended the frog
 * stops asking the server, so a renewed subscription would go unnoticed until somebody asks on purpose.
 */
fun needsCheck(state: KvaState): Boolean = state.on && !state.works

/** A random name for this installation: the server counts devices by it. Says nothing about the phone. */
fun newInstallId(): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) })

/** One number for everything a single press sends, so that the server counts it as one croak. */
fun newActionId(): String = UUID.randomUUID().toString()
