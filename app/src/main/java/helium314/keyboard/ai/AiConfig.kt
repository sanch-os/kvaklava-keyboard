// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.core.content.edit

/**
 * DEVICE: a downloaded model recognizes speech on the phone itself, nothing is sent.
 * SUBSCRIPTION: the subscription's server recognizes it; see [voiceMode] for what happens when it cannot.
 */
enum class SttMode { SYSTEM, API, DEVICE, SUBSCRIPTION }

data class AiConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val sttMode: SttMode,
    val sttModel: String,
    val targetLanguage: String,
    val autoSend: Boolean,
    /** jokes on the recording screen: croak bubble, frog verbs, the croak easter egg */
    val frogMode: Boolean = true,
    /** seconds of silence after speech that end the recording; 0 = only the Done button */
    val autoFinishSeconds: Int = DEFAULT_AUTO_FINISH_SECONDS,
    /** a provider of its own for speech; blank address = the same one as for text */
    val sttBaseUrl: String = "",
    val sttApiKey: String = "",
    /** mute the speech service's beeps after the first one (built-in recognition only) */
    val quietRestarts: Boolean = true,
) {
    /**
     * This config with only the fields that differ between [before] and [after] taken from [after].
     * A settings screen holds a copy of the config while it is open, and the keyboard or a second settings
     * window may have changed other fields meanwhile: saving the whole copy would silently undo those changes.
     */
    fun withChanges(before: AiConfig, after: AiConfig): AiConfig = copy(
        baseUrl = if (after.baseUrl != before.baseUrl) after.baseUrl else baseUrl,
        apiKey = if (after.apiKey != before.apiKey) after.apiKey else apiKey,
        model = if (after.model != before.model) after.model else model,
        sttMode = if (after.sttMode != before.sttMode) after.sttMode else sttMode,
        sttModel = if (after.sttModel != before.sttModel) after.sttModel else sttModel,
        targetLanguage = if (after.targetLanguage != before.targetLanguage) after.targetLanguage else targetLanguage,
        autoSend = if (after.autoSend != before.autoSend) after.autoSend else autoSend,
        frogMode = if (after.frogMode != before.frogMode) after.frogMode else frogMode,
        autoFinishSeconds = if (after.autoFinishSeconds != before.autoFinishSeconds) after.autoFinishSeconds else autoFinishSeconds,
        sttBaseUrl = if (after.sttBaseUrl != before.sttBaseUrl) after.sttBaseUrl else sttBaseUrl,
        sttApiKey = if (after.sttApiKey != before.sttApiKey) after.sttApiKey else sttApiKey,
        quietRestarts = if (after.quietRestarts != before.quietRestarts) after.quietRestarts else quietRestarts,
    )
}

/** A model the person brought themself: a key, or an address on this machine or network that needs none. */
val AiConfig.hasOwnModel: Boolean get() = apiKey.isNotBlank() || baseUrl.startsWith("http://")

const val DEFAULT_AUTO_FINISH_SECONDS = 5

/** [sttModel] is empty for providers without a transcription endpoint. */
data class ProviderPreset(val name: String, val baseUrl: String, val model: String, val sttModel: String)

object AiPrefs {
    // own file: stays out of HeliBoard's settings backup and reload listeners. Android's backup leaves it out too:
    // the name is repeated in res/xml/backup_rules.xml and data_extraction_rules.xml
    internal const val FILE = "ai_klava"
    private const val KEY_BASE_URL = "base_url"
    private const val KEY_API_KEY = "api_key_encrypted"
    private const val KEY_MODEL = "model"
    private const val KEY_STT_MODE = "stt_mode"
    private const val KEY_STT_MODEL = "stt_model"
    private const val KEY_TARGET_LANGUAGE = "target_language"
    private const val KEY_FROG_MODE = "frog_mode"
    private const val KEY_FROG_SKIN = "frog_skin"
    private const val KEY_FROG_CHOICE = "frog_choice"
    private const val KEY_FROG_SPOT = "frog_spot"
    private const val KEY_SMALL_FROG = "small_frog_on_hold"
    private const val KEY_AUTO_FINISH = "auto_finish_seconds"
    private const val KEY_STT_BASE_URL = "stt_base_url"
    private const val KEY_STT_API_KEY = "stt_api_key_encrypted"
    private const val KEY_QUIET_RESTARTS = "quiet_restarts"
    private const val KEY_BEEPS_MUTED = "beeps_muted"
    private const val KEY_TUTORIAL_SEEN = "tutorial_seen"
    private const val KEY_KEY_VERIFIED = "key_verified"
    private const val KEY_AUTO_SEND = "auto_send"
    private const val KEY_USAGE_REQUESTS = "usage_requests"
    private const val KEY_USAGE_IN = "usage_input_tokens"
    private const val KEY_USAGE_OUT = "usage_output_tokens"
    private const val KEY_RECENT_MODELS = "recent_models"
    private const val KEY_ROLE_PREFIX = "role_model_"
    private const val KEY_ROLES_TOUCHED = "roles_touched"
    private const val MAX_RECENT_MODELS = 4

    // model ids go stale quickly: the settings screen can load the current list from the provider
    val presets = listOf(
        ProviderPreset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", "whisper-1"),
        ProviderPreset("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini", ""),
        ProviderPreset("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", "whisper-large-v3-turbo"),
        ProviderPreset("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash", ""),
        ProviderPreset("Anthropic", "https://api.anthropic.com/v1", "claude-haiku-5-5", ""),
        ProviderPreset("Ollama (localhost)", "http://localhost:11434/v1", "llama3.2", ""),
    )

    val languages = listOf(
        "English", "Russian", "Ukrainian", "German", "French", "Spanish", "Italian", "Portuguese",
        "Polish", "Turkish", "Chinese", "Japanese", "Korean", "Arabic", "Hindi", "Indonesian",
    )

    /** The key is encrypted with the Android Keystore, which needs Android 6. */
    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M

    fun load(context: Context): AiConfig {
        val prefs = prefs(context)
        val default = presets.first()
        return AiConfig(
            baseUrl = prefs?.getString(KEY_BASE_URL, null) ?: default.baseUrl,
            apiKey = prefs?.getString(KEY_API_KEY, null)?.let { if (isSupported()) AiKeyStore.decrypt(it) else null }.orEmpty(),
            model = prefs?.getString(KEY_MODEL, null) ?: default.model,
            sttMode = runCatching { SttMode.valueOf(prefs?.getString(KEY_STT_MODE, null).orEmpty()) }.getOrDefault(SttMode.SYSTEM),
            sttModel = prefs?.getString(KEY_STT_MODEL, null) ?: default.sttModel,
            targetLanguage = prefs?.getString(KEY_TARGET_LANGUAGE, null) ?: languages.first(),
            autoSend = prefs?.getBoolean(KEY_AUTO_SEND, false) ?: false,
            frogMode = prefs?.getBoolean(KEY_FROG_MODE, true) ?: true,
            autoFinishSeconds = prefs?.getInt(KEY_AUTO_FINISH, DEFAULT_AUTO_FINISH_SECONDS) ?: DEFAULT_AUTO_FINISH_SECONDS,
            sttBaseUrl = prefs?.getString(KEY_STT_BASE_URL, null).orEmpty(),
            sttApiKey = prefs?.getString(KEY_STT_API_KEY, null)?.let { if (isSupported()) AiKeyStore.decrypt(it) else null }.orEmpty(),
            quietRestarts = prefs?.getBoolean(KEY_QUIET_RESTARTS, true) ?: true,
        )
    }

    /** null between a reboot and the first unlock, when this storage is still locked; the keyboard itself already runs then */
    internal fun prefs(context: Context): SharedPreferences? = try {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    } catch (e: IllegalStateException) {
        null
    }

    /** @return false when a key could not be encrypted on this phone: it is then not stored, everything else is */
    fun save(context: Context, config: AiConfig): Boolean {
        var keysStored = true
        fun encrypted(key: String): String? =
            if (key.isBlank() || !isSupported()) null else AiKeyStore.encrypt(key.trim()).also { if (it == null) keysStored = false }
        prefs(context)?.edit {
            putString(KEY_BASE_URL, config.baseUrl.trim())
            // a key never lies in the file as it was typed: one that cannot be encrypted is not kept
            encrypted(config.apiKey)?.let { putString(KEY_API_KEY, it) } ?: remove(KEY_API_KEY)
            putString(KEY_MODEL, config.model.trim())
            putString(KEY_STT_MODE, config.sttMode.name)
            putString(KEY_STT_MODEL, config.sttModel.trim())
            putString(KEY_TARGET_LANGUAGE, config.targetLanguage)
            putBoolean(KEY_AUTO_SEND, config.autoSend)
            putBoolean(KEY_FROG_MODE, config.frogMode)
            putInt(KEY_AUTO_FINISH, config.autoFinishSeconds)
            putString(KEY_STT_BASE_URL, config.sttBaseUrl.trim())
            encrypted(config.sttApiKey)?.let { putString(KEY_STT_API_KEY, it) } ?: remove(KEY_STT_API_KEY)
            putBoolean(KEY_QUIET_RESTARTS, config.quietRestarts)
        }
        return keysStored
    }

    /** Requests and tokens since the last reset, as the provider reported them. */
    data class Usage(val requests: Int, val inputTokens: Long, val outputTokens: Long)

    fun usage(context: Context): Usage {
        val prefs = prefs(context)
        return Usage(prefs?.getInt(KEY_USAGE_REQUESTS, 0) ?: 0, prefs?.getLong(KEY_USAGE_IN, 0) ?: 0, prefs?.getLong(KEY_USAGE_OUT, 0) ?: 0)
    }

    /** told when the counter changes, so the number next to the frog key stays current; may be called off the main thread */
    @Volatile var onUsageChanged: (() -> Unit)? = null

    fun tutorialSeen(context: Context): Boolean = prefs(context)?.getBoolean(KEY_TUTORIAL_SEEN, false) ?: false

    fun setTutorialSeen(context: Context) {
        prefs(context)?.edit { putBoolean(KEY_TUTORIAL_SEEN, true) }
    }

    /** The frog the person picked last; null before the first pick. */
    fun savedFrog(context: Context): Frog? =
        prefs(context)?.getString(KEY_FROG_CHOICE, null)?.let { name -> Frog.entries.firstOrNull { it.name == name } }

    /** What the frog key is now: settings, the frog or the widgets' plus. */
    fun frogSpot(context: Context): FrogSpot = spotOf(prefs(context)?.getString(KEY_FROG_SPOT, null))

    fun saveFrogSpot(context: Context, spot: FrogSpot) {
        prefs(context)?.edit { putString(KEY_FROG_SPOT, spot.name) }
    }

    fun saveFrog(context: Context, frog: Frog) {
        prefs(context)?.edit { putString(KEY_FROG_CHOICE, frog.name) }
    }

    fun beepsMuted(context: Context): Boolean = prefs(context)?.getBoolean(KEY_BEEPS_MUTED, false) ?: false

    fun setBeepsMuted(context: Context, muted: Boolean) {
        prefs(context)?.edit { putBoolean(KEY_BEEPS_MUTED, muted) }
    }

    /** True when voice goes to the text provider and that provider is known to have no transcription. */
    fun voiceCannotWork(config: AiConfig): Boolean = config.sttMode == SttMode.API && config.sttBaseUrl.isBlank() &&
        presets.any { it.baseUrl == config.baseUrl.trim().trimEnd('/') && it.sttModel.isEmpty() }

    /** The address speech goes to: the voice provider when one is set, otherwise the one for text. */
    fun voiceUrl(config: AiConfig): String = config.sttBaseUrl.ifBlank { config.baseUrl }.trim().trimEnd('/')

    // what each known provider can transcribe with, its usual choice first
    private val speechModels = mapOf(
        "https://api.openai.com/v1" to listOf("whisper-1", "gpt-4o-mini-transcribe", "gpt-4o-transcribe"),
        "https://api.groq.com/openai/v1" to listOf("whisper-large-v3-turbo", "whisper-large-v3"),
    )

    /** Speech models to pick from at the voice address; empty for an address nothing is known about. */
    fun speechModelChoices(config: AiConfig): List<String> = speechModels[voiceUrl(config)].orEmpty()

    /**
     * The speech model a recording uses. A name left over from another provider ("whisper-1" after a switch to
     * Groq) would only earn "model not found", so a known provider gets its own usual model instead.
     */
    fun speechModel(config: AiConfig): String {
        val choices = speechModelChoices(config)
        return if (choices.isEmpty() || config.sttModel in choices) config.sttModel else choices.first()
    }

    /** Presets that can transcribe: the choices for a voice provider of its own. */
    val voicePresets get() = presets.filter { it.sttModel.isNotEmpty() }

    fun addUsage(context: Context, inputTokens: Int, outputTokens: Int) {
        val now = usage(context)
        prefs(context)?.edit {
            putInt(KEY_USAGE_REQUESTS, now.requests + 1)
            putLong(KEY_USAGE_IN, now.inputTokens + inputTokens)
            putLong(KEY_USAGE_OUT, now.outputTokens + outputTokens)
        }
        onUsageChanged?.invoke()
    }

    fun resetUsage(context: Context) {
        prefs(context)?.edit { remove(KEY_USAGE_REQUESTS); remove(KEY_USAGE_IN); remove(KEY_USAGE_OUT) }
        onUsageChanged?.invoke()
    }

    /** The models picked lately, newest first: one tap switches between them. */
    fun recentModels(context: Context): List<String> =
        prefs(context)?.getString(KEY_RECENT_MODELS, null).orEmpty().split('\n').filter { it.isNotBlank() }

    /**
     * The model pinned to each role. Until the user pins anything, the model a known provider starts with
     * stands as the fast one: those are all small quick models, and the chip then has a name from day one.
     */
    fun roles(context: Context): Map<ModelRole, String> {
        val prefs = prefs(context)
        val stored = ModelRole.entries.mapNotNull { role ->
            prefs?.getString(KEY_ROLE_PREFIX + role.name, null)?.takeIf { it.isNotBlank() }?.let { role to it }
        }.toMap()
        if (stored.isNotEmpty() || prefs?.getBoolean(KEY_ROLES_TOUCHED, false) == true) return stored
        val address = prefs?.getString(KEY_BASE_URL, null)?.trim()?.trimEnd('/') ?: presets.first().baseUrl
        return presets.firstOrNull { it.baseUrl == address }?.let { mapOf(ModelRole.FAST to it.model) }.orEmpty()
    }

    /** A blank [model] frees the role. The first change writes down what stood by default, so it is not lost. */
    fun setRole(context: Context, role: ModelRole, model: String) {
        val now = roles(context) - role + if (model.isBlank()) emptyMap() else mapOf(role to model.trim())
        prefs(context)?.edit {
            putBoolean(KEY_ROLES_TOUCHED, true)
            ModelRole.entries.forEach { each ->
                val value = now[each]
                if (value == null) remove(KEY_ROLE_PREFIX + each.name) else putString(KEY_ROLE_PREFIX + each.name, value)
            }
        }
    }

    fun frogSkinName(context: Context): String? = prefs(context)?.getString(KEY_FROG_SKIN, null)

    fun setFrogSkin(context: Context, skin: FrogSkin) {
        prefs(context)?.edit { putString(KEY_FROG_SKIN, skin.name) }
    }

    /** Holding the frog shows the small glowing pill instead of the full screen; on unless switched off. */
    fun smallFrogOnHold(context: Context): Boolean = prefs(context)?.getBoolean(KEY_SMALL_FROG, true) ?: true

    fun setSmallFrogOnHold(context: Context, on: Boolean) {
        prefs(context)?.edit { putBoolean(KEY_SMALL_FROG, on) }
    }

    /** The model after [current] among it and the [recent] ones, going round; null when there is no other. */
    fun nextModel(current: String, recent: List<String>): String? {
        val all = (listOf(current.trim()) + recent).filter { it.isNotBlank() }.distinct()
        return if (all.size < 2) null else all[(all.indexOf(current.trim()) + 1) % all.size]
    }

    fun setModel(context: Context, model: String) {
        prefs(context)?.edit { putString(KEY_MODEL, model.trim()) }
    }

    fun forgetModel(context: Context, model: String) {
        prefs(context)?.edit { putString(KEY_RECENT_MODELS, (recentModels(context) - model).joinToString("\n")) }
    }

    fun rememberModel(context: Context, model: String) {
        if (model.isBlank()) return
        val recent = (listOf(model.trim()) + recentModels(context)).distinct().take(MAX_RECENT_MODELS)
        prefs(context)?.edit { putString(KEY_RECENT_MODELS, recent.joinToString("\n")) }
    }

    /** A key that passed the connection test is never shown again, only its last characters. */
    fun isKeyVerified(context: Context): Boolean = prefs(context)?.getBoolean(KEY_KEY_VERIFIED, false) ?: false

    fun setKeyVerified(context: Context, verified: Boolean) {
        prefs(context)?.edit { putBoolean(KEY_KEY_VERIFIED, verified) }
    }

    /** "sk-…a1b2": enough to recognise one's own key, too little to use it. */
    fun maskKey(key: String): String = if (key.length < 12) "••••" else key.take(3) + "…" + key.takeLast(4)
}

/** 950 stays "950"; 1200 becomes "1.2k": the number next to the frog key has room for four characters. */
fun shortCount(count: Int): String = when {
    count < 1000 -> count.toString()
    count < 10_000 -> "${count / 1000}.${count % 1000 / 100}k"
    else -> "${count / 1000}k"
}
