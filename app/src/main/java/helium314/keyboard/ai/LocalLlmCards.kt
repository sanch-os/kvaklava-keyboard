// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import helium314.keyboard.latin.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Which neural network changes the text: the user's own key, the small free model on the phone, or (later)
 * the subscription. The cards say plainly what each costs and how well it works; "Compare" shows it.
 * [keyAnswer] asks the network behind the key; null when there is no key.
 */
@Composable
fun LocalLlmSection(
    refresh: Int, keyAnswer: (suspend (system: String, user: String) -> String)?, onOpenProvider: () -> Unit = {},
    /** null in a build that has no subscription to open */
    onOpenSubscription: (() -> Unit)? = null, subscription: KvaState = KvaState(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val model = LlmModels.QWEN_1_5B
    val store = remember { LlmModelStore(File(context.filesDir, LLM_MODELS_DIR)) }
    var installed by remember(refresh) { mutableStateOf(store.isInstalled(model)) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var punctuates by remember { mutableStateOf(LocalLlm.punctuatesAfterHold(context)) }
    var comparing by remember { mutableStateOf(false) }
    val megabytes = (model.bytes / 1_000_000).toInt()

    fun download() {
        if (progress != null || installed || !LocalLlm.isSupported) return
        val missing = LocalLlm.spaceNeeded(model) * (1 - store.downloadedShare(model)).coerceAtLeast(0.5f) - context.filesDir.usableSpace
        if (missing > 0) {
            note = context.getString(R.string.ai_llm_no_space, LocalLlm.spaceNeeded(model) / 1e9f)
            return
        }
        progress = store.downloadedShare(model)
        note = null
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    store.install(model, onProgress = { progress = it }, keepGoing = { isActive })
                    null
                } catch (e: ChecksumMismatch) {
                    context.getString(R.string.ai_model_bad_checksum)
                } catch (e: java.io.IOException) {
                    context.getString(R.string.ai_llm_download_paused)
                } catch (e: RuntimeException) {
                    context.getString(R.string.ai_error_unexpected)
                }
            }
            progress = null
            installed = store.isInstalled(model)
            note = error
        }
    }

    // these are not a choice: each network has a job of its own, so a card says whether it is at work
    val on = Badge(stringResource(R.string.ai_badge_on), BadgeKind.GOOD)
    val off = Badge(stringResource(R.string.ai_badge_off), BadgeKind.CAUTION)
    Text(stringResource(R.string.ai_network_intro), Modifier.padding(bottom = 4.dp), fontSize = 16.sp)
    OptionCard(
        stringResource(R.string.ai_llm_key), stringResource(R.string.ai_llm_key_summary),
        listOf(
            if (keyAnswer != null) on else off,
            Badge(stringResource(R.string.ai_badge_accurate), BadgeKind.GOOD),
            Badge(stringResource(R.string.ai_badge_fast), BadgeKind.GOOD),
            Badge(stringResource(R.string.ai_badge_needs_key), BadgeKind.CAUTION),
            Badge(stringResource(R.string.ai_badge_pay_provider), BadgeKind.CAUTION),
        ),
        keyAnswer != null, choice = false,
    ) { onOpenProvider() }
    OptionCard(
        stringResource(R.string.ai_llm_phone),
        stringResource(if (LocalLlm.isSupported) R.string.ai_llm_phone_summary else R.string.ai_stt_device_unsupported),
        listOf(
            if (installed && punctuates) on else off,
            Badge(stringResource(R.string.ai_badge_free), BadgeKind.GOOD),
            Badge(stringResource(R.string.ai_badge_offline), BadgeKind.GOOD),
            if (installed) Badge(stringResource(R.string.ai_badge_installed), BadgeKind.GOOD)
            else Badge(stringResource(R.string.ai_badge_download_size, megabytes), BadgeKind.CAUTION),
            Badge(stringResource(R.string.ai_badge_punctuation_only), BadgeKind.CAUTION),
            Badge(stringResource(R.string.ai_badge_slow_heavy), BadgeKind.CAUTION),
            Badge(stringResource(R.string.ai_badge_disk_space, LocalLlm.spaceNeeded(model) / 1e9f), BadgeKind.CAUTION),
        ),
        installed && punctuates, choice = false,
    ) { download() }
    val shown = progress
    when {
        shown != null -> {
            Text(stringResource(R.string.ai_model_downloading, (shown * 100).toInt()), Modifier.padding(top = 4.dp), fontSize = 17.sp)
            SmoothProgress(shown, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        }
        installed -> {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Text(stringResource(R.string.ai_llm_punctuate_hold), Modifier.weight(1f).padding(end = 12.dp), fontSize = 17.sp, lineHeight = 23.sp)
                Switch(checked = punctuates, onCheckedChange = {
                    punctuates = it
                    LocalLlm.setPunctuatesAfterHold(context, it)
                    if (!it) LocalLlm.release()
                })
            }
            OutlinedButton(onClick = {
                LocalLlm.release()
                store.delete(model)
                LocalLlm.deletePrepared(context)
                installed = false
                note = null
            }, modifier = Modifier.padding(bottom = 6.dp)) { Text(stringResource(R.string.ai_model_delete), fontSize = 16.sp) }
        }
        LocalLlm.isSupported -> Button(onClick = { download() }, modifier = Modifier.padding(bottom = 6.dp)) {
            val left = store.downloadedShare(model)
            Text(
                if (left > 0f) stringResource(R.string.ai_llm_download_resume, (left * 100).toInt())
                else stringResource(R.string.ai_model_download, megabytes),
                fontSize = 17.sp,
            )
        }
    }
    note?.let { Text(it, Modifier.padding(bottom = 6.dp), fontSize = 16.sp) }
    OptionCard(
        stringResource(R.string.ai_llm_subscription), stringResource(R.string.ai_llm_subscription_summary),
        listOf(when {
            onOpenSubscription == null -> Badge(stringResource(R.string.ai_badge_soon), BadgeKind.CAUTION)
            subscription.works -> Badge(stringResource(R.string.kva_state_works), BadgeKind.GOOD)
            subscription.on -> Badge(stringResource(R.string.kva_error_ended), BadgeKind.CAUTION)
            else -> Badge(stringResource(R.string.kva_state_none), BadgeKind.PLAIN)
        }),
        subscription.works && onOpenSubscription != null, choice = false,
    ) { onOpenSubscription?.invoke() }
    if (installed) OutlinedButton(onClick = { comparing = true }, modifier = Modifier.padding(top = 4.dp)) {
        Text(stringResource(R.string.ai_compare_open), fontSize = 17.sp)
    }
    if (comparing) CompareDialog(store.file(model), keyAnswer) { comparing = false }
}

private val WRONG = Color(0xFFE5484D)

/** [answer] with every word that was not said shown as a mistake. */
@Composable
private fun Marked(said: String, answer: String) {
    // the answer is written out word by word, so a wrong word is seen arriving
    val pieces = wordsKept(said, answer)
    var count by remember(answer) { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(answer) {
        for (i in 1..pieces.size) {
            count = i
            kotlinx.coroutines.delay(70)
        }
    }
    Text(buildAnnotatedString {
        pieces.take(count).forEachIndexed { index, (piece, kept) ->
            if (index > 0) append(" ")
            if (kept) append(piece)
            else withStyle(SpanStyle(color = WRONG, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.SemiBold)) { append(piece) }
        }
    }, fontSize = 18.sp, lineHeight = 26.sp)
}

/** "Thinking" with dots that keep coming, so a slow answer does not look like a frozen screen. */
@Composable
private fun Thinking() {
    var dots by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(350)
            dots = (dots + 1) % 4
        }
    }
    Text(stringResource(R.string.ai_compare_thinking).trimEnd('.', '…') + ".".repeat(dots), fontSize = 16.sp)
}

/** One dictated phrase, punctuated by the model on the phone and by the network behind the key, side by side. */
@Composable
private fun CompareDialog(model: File, keyAnswer: (suspend (String, String) -> String)?, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val examples = listOf(
        stringResource(R.string.ai_compare_example_1), stringResource(R.string.ai_compare_example_2), stringResource(R.string.ai_compare_example_3),
    )
    var phrase by remember { mutableStateOf(examples[0]) }
    var asked by remember { mutableStateOf("") }
    var onPhone by remember { mutableStateOf<String?>(null) }
    var byKey by remember { mutableStateOf<String?>(null) }
    var phoneSeconds by remember { mutableStateOf(0f) }
    var keySeconds by remember { mutableStateOf(0f) }
    var busy by remember { mutableStateOf(false) }

    fun compare() {
        if (busy || phrase.isBlank()) return
        busy = true
        asked = phrase.trim()
        onPhone = null
        byKey = null
        val said = asked
        scope.launch {
            val phone = launch {
                val at = System.nanoTime()
                onPhone = withContext(Dispatchers.IO) {
                    try { LocalPunctuation.clean(LocalLlm.generate(context, model, LocalPunctuation.prompt(said))) }
                    catch (e: Throwable) { context.getString(R.string.ai_model_check_failed, e.message ?: e.javaClass.simpleName) }
                }
                phoneSeconds = (System.nanoTime() - at) / 1e9f
            }
            if (keyAnswer != null) launch {
                val at = System.nanoTime()
                byKey = try { LocalPunctuation.clean(keyAnswer(LocalPunctuation.SYSTEM, said)) }
                    catch (e: Throwable) { context.getString(R.string.ai_model_check_failed, e.message ?: e.javaClass.simpleName) }
                keySeconds = (System.nanoTime() - at) / 1e9f
            }.join()
            phone.join()
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.ai_compare_close), fontSize = 17.sp) } },
        title = { Text(stringResource(R.string.ai_compare_title), fontSize = 22.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.ai_compare_intro), fontSize = 16.sp, lineHeight = 22.sp)
                OutlinedTextField(phrase, { phrase = it }, Modifier.fillMaxWidth().padding(top = 10.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp))
                Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState())) {
                    examples.forEachIndexed { index, example ->
                        TextButton(onClick = { phrase = example }) { Text(stringResource(R.string.ai_compare_example, index + 1), fontSize = 15.sp) }
                    }
                }
                Button(onClick = { compare() }, enabled = !busy, modifier = Modifier.padding(vertical = 6.dp)) {
                    Text(stringResource(if (busy) R.string.ai_compare_busy else R.string.ai_compare_run), fontSize = 17.sp)
                }
                if (asked.isNotEmpty()) {
                    Text(stringResource(R.string.ai_compare_phone), Modifier.padding(top = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    onPhone?.let { answer ->
                        Marked(asked, answer)
                        Text(stringResource(R.string.ai_compare_seconds, phoneSeconds), fontSize = 15.sp)
                        if (!sameWords(asked, answer)) Text(stringResource(R.string.ai_compare_rejected), Modifier.padding(top = 2.dp), fontSize = 15.sp, lineHeight = 21.sp)
                    } ?: Thinking()
                    Text(stringResource(R.string.ai_compare_key), Modifier.padding(top = 14.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    when {
                        keyAnswer == null -> Text(stringResource(R.string.ai_compare_no_key), fontSize = 16.sp, lineHeight = 22.sp)
                        byKey == null -> Thinking()
                        else -> {
                            Marked(asked, byKey!!)
                            Text(stringResource(R.string.ai_compare_seconds, keySeconds), fontSize = 15.sp)
                        }
                    }
                }
            }
        },
    )
}
