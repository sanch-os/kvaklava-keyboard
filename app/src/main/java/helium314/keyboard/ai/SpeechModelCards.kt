// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private fun languageNames(codes: List<String>) = codes.joinToString(", ") { code ->
    Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault()).ifEmpty { code }
}

/**
 * The speech models the app can download, as cards. The languages of the keyboard decide which are suggested;
 * [refresh] changing makes the cards look again at what is installed.
 */
@Composable
fun SpeechModelCards(store: SpeechModelStore, refresh: Int) {
    val keyboardLanguages = remember { SubtypeSettings.getEnabledSubtypes(true).map { it.locale().language }.distinct() }
    val advice = remember(keyboardLanguages) { adviseSpeechModels(keyboardLanguages, SpeechModels.all) }
    val suggested = advice.picks.map { it.model }
    Text(stringResource(R.string.ai_speech_for_languages), Modifier.padding(top = 12.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    (suggested + (SpeechModels.all - suggested.toSet())).forEach { SpeechModelCard(it, it in suggested, store, refresh) }
    if (advice.uncovered.isNotEmpty())
        Text(stringResource(R.string.ai_speech_none_for, languageNames(advice.uncovered)), Modifier.padding(vertical = 6.dp),
            fontSize = 16.sp, lineHeight = 22.sp)
}

@Composable
private fun SpeechModelCard(model: SpeechModel, suggested: Boolean, store: SpeechModelStore, refresh: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember(model.id) { mutableStateOf<Float?>(null) }
    var installed by remember(model.id, refresh) { mutableStateOf(store.isInstalled(model)) }
    var note by remember(model.id) { mutableStateOf<String?>(null) }

    fun download() {
        if (progress != null || installed) return
        progress = 0f
        note = null
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    store.install(model, onProgress = { progress = it }, keepGoing = { isActive })
                    null
                } catch (e: ChecksumMismatch) {
                    context.getString(R.string.ai_model_bad_checksum)
                } catch (e: java.io.IOException) {
                    context.getString(R.string.ai_model_download_failed)
                } catch (e: RuntimeException) { // an archive that unpacks badly, storage that refuses
                    context.getString(R.string.ai_model_download_failed)
                }
            }
            progress = null
            installed = store.isInstalled(model)
            note = error
        }
    }

    OptionCard(
        languageNames(model.languages).replaceFirstChar { it.titlecase() }, "",
        listOfNotNull(
            if (suggested) Badge(stringResource(R.string.ai_badge_recommended), BadgeKind.GOOD) else null,
            if (installed) Badge(stringResource(R.string.ai_badge_installed), BadgeKind.GOOD)
            else Badge(stringResource(R.string.ai_badge_download_size, model.archiveBytes / 1_000_000), BadgeKind.CAUTION),
            if (model.live) Badge(stringResource(R.string.ai_badge_live), BadgeKind.GOOD) else null,
        ),
        installed,
    ) { download() }
    val shown = progress
    when {
        shown != null -> {
            Text(stringResource(R.string.ai_model_downloading, (shown * 100).toInt()), Modifier.padding(top = 4.dp), fontSize = 17.sp)
            SmoothProgress(shown, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        }
        installed -> Row(Modifier.padding(top = 2.dp, bottom = 6.dp)) {
            OutlinedButton(onClick = {
                note = context.getString(R.string.ai_model_checking)
                scope.launch {
                    note = withContext(Dispatchers.IO) {
                        try {
                            val dir = store.dir(model)
                            context.getString(R.string.ai_model_check_ok, DeviceRecognizer.transcribeWav(dir, model, File(dir, model.testWav)))
                        } catch (e: Throwable) {
                            context.getString(R.string.ai_model_check_failed, e.message ?: e.javaClass.simpleName)
                        }
                    }
                }
            }, modifier = Modifier.padding(end = 8.dp)) { Text(stringResource(R.string.ai_model_check), fontSize = 16.sp) }
            OutlinedButton(onClick = {
                DeviceRecognizer.release()
                store.delete(model)
                installed = false
                note = null
            }) { Text(stringResource(R.string.ai_model_delete), fontSize = 16.sp) }
        }
        else -> Button(onClick = { download() }, modifier = Modifier.padding(bottom = 6.dp)) {
            Text(stringResource(R.string.ai_model_download, model.archiveBytes / 1_000_000), fontSize = 17.sp)
        }
    }
    note?.let { Text(it, Modifier.padding(bottom = 6.dp), fontSize = 16.sp) }
}
