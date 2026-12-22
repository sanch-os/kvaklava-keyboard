// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.utils.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

private val quietly = CoroutineExceptionHandler { _, e -> Log.e("SpeechChoice", "unexpected ${e.javaClass.name}") }

/**
 * The recognizer the person chose in the frog's settings (built into the phone, a model on the phone, or the
 * provider's), ready to start. The frog's own screen and a widget that listens both get it from here, so a
 * widget hears exactly the way the frog does.
 */
fun speechFor(ime: LatinIME, chosen: AiConfig, backend: AiBackend): SpeechToText {
    // a widget does not go through the subscription's server: "by subscription" hears with the phone's recognizer
    val config = if (chosen.sttMode == SttMode.SUBSCRIPTION) chosen.copy(sttMode = SttMode.SYSTEM) else chosen
    return speechForMode(ime, config, backend)
}

private fun speechForMode(ime: LatinIME, config: AiConfig, backend: AiBackend): SpeechToText = when {
    // debug builds only: an emulator cannot speak, so a test puts the "spoken" words into a file
    helium314.keyboard.latin.BuildConfig.DEBUG && File(ime.filesDir, ScriptedSpeechToText.FILE).exists() ->
        ScriptedSpeechToText(File(ime.filesDir, ScriptedSpeechToText.FILE).readText().trim())
    AiPrefs.voiceCannotWork(config) -> FailingSpeechToText(AiException.NoTranscription())
    config.sttMode == SttMode.DEVICE -> {
        val store = SpeechModelStore(File(ime.filesDir, SPEECH_MODELS_DIR))
        val language = RichInputMethodManager.getInstance().currentSubtypeLocale.language
        val model = SpeechModels.forLanguage(language, store::isInstalled)
        if (model != null) DeviceSpeechToText(store.dir(model), model, config.autoFinishSeconds)
        else FailingSpeechToText(AiException.NoSpeechModel())
    }
    config.sttMode == SttMode.SYSTEM -> SystemSpeechToText(ime, config.autoFinishSeconds, config.quietRestarts)
    // voice may have a provider of its own: the one for text may not transcribe at all
    else -> ApiSpeechToText(
        if (config.sttBaseUrl.isBlank()) backend
        else OpenAiCompatibleClient(config.sttBaseUrl, config.sttApiKey, UrlConnectionTransport()),
        AiPrefs.speechModel(config), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + quietly),
        config.autoFinishSeconds)
}
