// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * What this phone remembers of its subscription: the device key (sealed), what the server last said, and a few
 * choices of the person. It lives in the frog's own preference file, which Android's backup leaves out,
 * so a restored phone starts without a key and is simply switched on again with the code.
 *
 * [seal] and [unseal] are the phone's key storage; null from either means it did not do the job.
 * [prefs] is null while the phone's storage is still locked after a restart.
 */
class KvaStore(
    private val prefs: SharedPreferences?,
    private val seal: (String) -> String?,
    private val unseal: (String) -> String?,
) {
    // unsealing asks the key storage, which is slow, and the keyboard reads the state at every press
    @Volatile private var unsealed: Pair<String, String>? = null

    fun state(): KvaState {
        val prefs = prefs ?: return KvaState()
        return read(prefs, token(prefs))
    }

    /**
     * The number for the key in the keyboard's top row; see [KvaState.countToShow]. It does not unseal the key:
     * the row is drawn again and again, and a number shown beside a key that turns out unreadable harms nothing.
     */
    fun countToShow(now: Long): Int? {
        val prefs = prefs ?: return null
        return read(prefs, if (prefs.contains(TOKEN)) "sealed" else "").countToShow(now)
    }

    private fun read(prefs: SharedPreferences, token: String): KvaState {
        val low = prefs.getInt(LOW, DEFAULT_LOW)
        // without a key, what the server once said about the subscription means nothing to this phone
        if (token.isEmpty()) return KvaState(low = low)
        val licence = prefs.getString(STATUS, null)?.let { KvaLicence(it, prefs.getString(PLAN, null).orEmpty(), prefs.getLong(PERIOD_END, 0)) }
        val kva = if (prefs.contains(LEFT)) Kva(prefs.getInt(LEFT, 0), prefs.getInt(LIMIT, 0), prefs.getLong(RESET, 0)) else null
        return KvaState(token, licence, kva, low)
    }

    private fun token(prefs: SharedPreferences): String {
        val sealed = prefs.getString(TOKEN, null) ?: return ""
        unsealed?.let { (from, token) -> if (from == sealed) return token }
        return unseal(sealed).orEmpty().also { if (it.isNotEmpty()) unsealed = sealed to it }
    }

    /** @return false when this phone could not seal the key: nothing is written then, the device is not switched on */
    fun switchOn(activation: KvaActivation): Boolean {
        val prefs = prefs ?: return false
        val sealed = seal(activation.token) ?: return false
        prefs.edit {
            putString(TOKEN, sealed)
            put(activation.licence)
            put(activation.kva)
        }
        announce()
        return true
    }

    /** What an answer of the server said: about the subscription, about the count, or both. */
    fun update(licence: KvaLicence? = null, kva: Kva? = null) {
        if (licence == null && kva == null) return
        prefs?.edit {
            if (licence != null) put(licence)
            if (kva != null) put(kva)
        } ?: return
        announce()
    }

    /** A refusal of the server that changes what the phone should believe. The others are only shown. */
    fun note(problem: KvaProblem) {
        when (problem) {
            // the key stays: when the subscription is paid again, the same device simply works again
            KvaProblem.ENDED -> {
                val prefs = prefs ?: return
                if (!prefs.contains(STATUS)) return
                prefs.edit { putString(STATUS, "ended") }
                announce()
            }
            KvaProblem.DEVICE_OFF -> forget()
            else -> Unit
        }
    }

    /** The device is off: the key and the server's words go. The install number and the person's choices stay. */
    fun forget() {
        unsealed = null
        prefs?.edit { for (key in listOf(TOKEN, STATUS, PLAN, PERIOD_END, LEFT, LIMIT, RESET)) remove(key) } ?: return
        announce()
    }

    /** See [newInstallId]. The same for as long as the app's data lives, so switching on twice is one device. */
    fun installId(): String {
        val prefs = prefs ?: return newInstallId()
        prefs.getString(INSTALL, null)?.let { return it }
        return newInstallId().also { prefs.edit { putString(INSTALL, it) } }
    }

    fun saveConfig(config: KvaConfig) {
        prefs?.edit {
            putInt(LOW, config.low)
            putInt(DAY_LIMIT, config.limit)
            putString(SITE, config.site)
        } ?: return
        announce()
    }

    /** How many presses a day the subscription gives: what the screen promises before there is a count of one's own. */
    fun dayLimit(): Int = (prefs?.getInt(DAY_LIMIT, 0) ?: 0).takeIf { it > 0 } ?: DEFAULT_DAY_LIMIT

    /** Where the subscription is sold, or "". Only an https address is ever handed to a browser. */
    fun site(): String = prefs?.getString(SITE, null).orEmpty().takeIf { it.startsWith("https://") && it.length > "https://".length }.orEmpty()

    /** the question "recognize speech by subscription too?" has been asked */
    var voiceOffered: Boolean
        get() = prefs?.getBoolean(VOICE_OFFERED, false) ?: false
        set(value) { prefs?.edit { putBoolean(VOICE_OFFERED, value) } }

    /** how speech was recognized before "by subscription" was chosen: see [voiceMode] */
    var voiceBefore: SttMode
        get() = runCatching { SttMode.valueOf(prefs?.getString(VOICE_BEFORE, null).orEmpty()) }.getOrDefault(SttMode.SYSTEM)
        set(value) { prefs?.edit { putString(VOICE_BEFORE, value.name) } }

    /** True the first time [situation] is met: "the subscription ended" is worth saying once, not at every press. */
    fun shouldSay(situation: String): Boolean {
        val prefs = prefs ?: return false
        if (prefs.getString(SAID, null) == situation) return false
        prefs.edit { putString(SAID, situation) }
        return true
    }

    /** True at most once an hour: time to ask the server how things stand. See [needsCheck]. */
    fun dueForCheck(now: Long): Boolean {
        val prefs = prefs ?: return false
        val last = prefs.getLong(CHECKED, 0)
        if (now >= last && now - last < CHECK_EVERY_SECONDS) return false
        prefs.edit { putLong(CHECKED, now) }
        return true
    }

    private fun SharedPreferences.Editor.put(licence: KvaLicence) {
        putString(STATUS, licence.status)
        putString(PLAN, licence.plan)
        putLong(PERIOD_END, licence.periodEnd)
    }

    private fun SharedPreferences.Editor.put(kva: Kva) {
        putInt(LEFT, kva.left)
        putInt(LIMIT, kva.limit)
        putLong(RESET, kva.reset)
    }

    private fun announce() {
        onChanged?.invoke()
    }

    companion object {
        /** Called after every change, on whatever thread made it. The key in the keyboard's top row listens. */
        @Volatile var onChanged: (() -> Unit)? = null

        private const val DEFAULT_LOW = 20
        private const val DEFAULT_DAY_LIMIT = 200
        private const val DAY_LIMIT = "kva_day_limit"
        private const val CHECK_EVERY_SECONDS = 3600L
        private const val CHECKED = "kva_checked"
        private const val TOKEN = "kva_token_encrypted"
        private const val INSTALL = "kva_install"
        private const val STATUS = "kva_status"
        private const val PLAN = "kva_plan"
        private const val PERIOD_END = "kva_period_end"
        private const val LEFT = "kva_left"
        private const val LIMIT = "kva_limit"
        private const val RESET = "kva_reset"
        private const val LOW = "kva_low"
        private const val SITE = "kva_url_site"
        private const val VOICE_OFFERED = "kva_voice_offered"
        private const val VOICE_BEFORE = "kva_voice_before"
        private const val SAID = "kva_said"
    }
}

/** The store of this app: the frog's own file, the phone's key storage. */
fun kvaStore(context: Context): KvaStore =
    KvaStore(AiPrefs.prefs(context), { AiKeyStore.encrypt(it) }, { AiKeyStore.decrypt(it) })

/** This phone's key storage did not seal the device key, so the device cannot stay switched on. */
class KvaKeyNotKept : Exception("the device key could not be sealed")

/**
 * The steps of the subscription that ask the gateway and write the answer down. Each either succeeds whole or
 * throws an [AiException] and leaves the phone as it was: a device must never be counted by the server while
 * the phone believes it is off, or the other way round, without the person having been told.
 */
class KvaSession(private val gateway: KvaGateway, private val store: KvaStore) {

    /** [replace]: the person agreed to switch the other devices off; see [KvaProblem.DEVICE_LIMIT]. */
    suspend fun switchOn(code: String, replace: Boolean = false): KvaState =
        keep(gateway.switchOn(code.trim(), store.installId(), replace))

    /** Null while the purchase is not paid for yet. */
    suspend fun redeem(claim: String): KvaState? = gateway.redeem(claim, store.installId())?.let { keep(it) }

    private suspend fun keep(activation: KvaActivation): KvaState {
        if (store.switchOn(activation)) return store.state()
        // the server has counted this phone as a device, and the phone cannot hold the key: give the place back
        try {
            gateway.switchOff(activation.token)
        } catch (e: AiException) {
            // nothing more to be done from here; the place frees itself when another device asks for it with "replace"
        }
        throw AiException.Unexpected(KvaKeyNotKept())
    }

    /**
     * Asks how things stand. The server's settings are asked first and may fail on their own.
     * That the subscription ended, or that this device was switched off from another one, is news, not an error.
     */
    suspend fun refresh(): KvaState {
        try {
            store.saveConfig(gateway.config())
        } catch (e: AiException) {
            // the low mark and the site's address keep their last values
        }
        val token = store.state().token
        if (token.isEmpty()) return store.state()
        try {
            val account = gateway.me(token)
            store.update(account.licence, account.kva)
        } catch (e: AiException.Subscription) {
            if (e.problem != KvaProblem.DEVICE_OFF && e.problem != KvaProblem.ENDED) throw e
            store.note(e.problem)
        }
        return store.state()
    }

    suspend fun switchOff() {
        val token = store.state().token
        if (token.isEmpty()) return
        try {
            gateway.switchOff(token)
        } catch (e: AiException.Subscription) {
            // the server no longer serves this device anyway: there is nothing left to switch off there
            if (e.problem != KvaProblem.DEVICE_OFF && e.problem != KvaProblem.ENDED) throw e
        }
        store.forget()
    }

    suspend fun switchOffOthers() {
        val token = store.state().token
        if (token.isEmpty()) return
        asThisDevice { gateway.switchOffOthers(token) }
    }

    /** "Delete my data": only a device that is still on can ask for it. */
    suspend fun forgetAll() {
        val token = store.state().token
        if (token.isEmpty()) return
        asThisDevice { gateway.forget(token) }
        store.forget()
    }

    private suspend fun asThisDevice(ask: suspend () -> Unit) {
        try {
            ask()
        } catch (e: AiException.Subscription) {
            store.note(e.problem)
            throw e
        }
    }
}
