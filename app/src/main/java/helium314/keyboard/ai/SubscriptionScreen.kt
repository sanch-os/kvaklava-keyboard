// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import kotlinx.coroutines.launch

/** A question the screen asks before it does anything that cannot be taken back by a tap. */
private sealed interface Ask {
    /** every allowed device is taken: switch the others off? */
    data class Limit(val code: String) : Ask
    /** a link was followed: nothing is switched on until the person says so */
    data class Link(val link: KvaLink) : Ask
    data object Voice : Ask
    data object Off : Ask
    data object OthersOff : Ask
    data object Forget : Ask
}

private val WORKS = Color(0xFF43A047)
private val ENDED = Color(0xFFE5484D)
private val LOW = Color(0xFFE08A00)

/**
 * The subscription: how it stands, the code that switches it on, and the ways out of it.
 * In a debug build without a server's address the screen is a preview: it shows each state and sends nothing.
 */
@Composable
fun SubscriptionScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { kvaStore(context) }
    val session = remember { KvaSession(KvaGateway(KvaBuild.gateway, KvaBuild.appVersion, UrlConnectionTransport()), store) }
    val previewing = !KvaBuild.available && BuildConfig.DEBUG
    val russian = context.resources.configuration.locales[0].language == "ru"
    var preview by rememberSaveable { mutableStateOf(0) }
    var stored by remember { mutableStateOf(store.state()) }
    var now by remember { mutableStateOf(kvaNow()) }
    var site by remember { mutableStateOf(store.site()) }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    /** said after a step whose success changes nothing on the screen */
    var done by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }

    fun look() {
        stored = store.state()
        now = kvaNow()
        site = store.site()
    }

    /** One step that asks the server; a second tap while it runs does nothing. */
    fun step(said: String? = null, block: suspend () -> Unit) {
        if (busy) return
        if (previewing) {
            problem = if (russian) "Это предпросмотр: кнопки ничего не отправляют" else "This is a preview: the buttons send nothing"
            return
        }
        busy = true
        problem = null
        done = null
        scope.launch {
            try {
                block()
                done = said
            } catch (e: AiException) {
                problem = e.userMessage(context)
            }
            look()
            busy = false
        }
    }

    /** Once, right after the subscription is switched on: the voice is never moved to the server without being asked. */
    fun offerVoice() {
        code = ""
        if (store.voiceOffered || AiPrefs.load(context).sttMode == SttMode.SUBSCRIPTION) return
        store.voiceOffered = true
        ask = Ask.Voice
    }

    fun switchOn(typed: String, replace: Boolean = false) = step {
        try {
            session.switchOn(typed, replace)
            offerVoice()
        } catch (e: AiException.Subscription) {
            if (e.problem != KvaProblem.DEVICE_LIMIT || replace) throw e
            ask = Ask.Limit(typed)
        }
    }

    fun follow(link: KvaLink) = when (link) {
        is KvaLink.Code -> switchOn(link.code)
        is KvaLink.Claim -> step {
            if (session.redeem(link.claim) != null) offerVoice()
            else problem = context.getString(R.string.kva_pending)
        }
    }

    // back on the screen: a link may be waiting, and the server may know more than the phone
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            look()
            val link = KvaLinkInbox.take()
            if (!KvaBuild.available) return@LifecycleEventObserver
            if (link != null) ask = Ask.Link(link)
            scope.launch {
                try {
                    session.refresh()
                } catch (e: AiException) {
                    // no connection now: the screen shows what the phone remembers
                }
                look()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val state = if (previewing) previewState(preview, now) else stored
    val view = kvaView(state, now, KvaBuild.available || previewing, KvaBuild.play, if (previewing) "https://preview" else site)

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.ai_llm_subscription), settings = emptyList()) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(innerPadding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (previewing) PreviewSwitch(preview, russian) { preview = it; problem = null }
                StateCard(view, store.dayLimit(), state.low)

                if (view.showBuy) Button(
                    onClick = {
                        if (previewing) step {} else try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: ActivityNotFoundException) {
                            problem = context.getString(R.string.kva_sold_on_site)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.kva_buy), fontSize = 18.sp) }
                if (view.showSoldOnSite && view.headline != KvaHeadline.SOON)
                    Text(stringResource(R.string.kva_sold_on_site), fontSize = 17.sp)

                if (view.canEnterCode) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.take(64); problem = null },
                        label = { Text(stringResource(R.string.kva_code_label), fontSize = 16.sp) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // said before the first request, every time the form is shown: what leaves the phone, and where to
                    Text(stringResource(R.string.kva_explain), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        onClick = { switchOn(code) },
                        enabled = code.isNotBlank() && !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.kva_switch_on), fontSize = 18.sp) }
                }

                problem?.let { Text(it, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.error) }
                done?.let { Text(it, fontSize = 17.sp, fontWeight = FontWeight.Medium) }

                if (view.deviceActions) Column(Modifier.padding(top = 10.dp)) {
                    OutlinedButton(onClick = { ask = Ask.Off }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.kva_device_off), fontSize = 17.sp)
                    }
                    if (view.headline == KvaHeadline.WORKS)
                        OutlinedButton(onClick = { ask = Ask.OthersOff }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.kva_others_off), fontSize = 17.sp)
                        }
                    TextButton(onClick = { ask = Ask.Forget }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.kva_forget), fontSize = 17.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    when (val question = ask) {
        null -> Unit
        is Ask.Limit -> Question(
            title = stringResource(R.string.kva_error_limit), text = stringResource(R.string.kva_limit_text),
            yes = stringResource(R.string.kva_limit_yes), onNo = { ask = null },
        ) { switchOn(question.code, replace = true) }
        is Ask.Link -> Question(
            title = stringResource(R.string.kva_link_title),
            // the code is shown, so that a link somebody else sent cannot switch on a subscription unseen
            text = ((question.link as? KvaLink.Code)?.let { it.code + "\n\n" } ?: "") + stringResource(R.string.kva_explain),
            yes = stringResource(R.string.kva_switch_on), onNo = { ask = null },
        ) { follow(question.link) }
        Ask.Voice -> Question(
            title = stringResource(R.string.kva_voice_offer_title), text = stringResource(R.string.kva_stt_summary),
            yes = stringResource(R.string.kva_voice_offer_yes), no = stringResource(R.string.kva_voice_offer_no), onNo = { ask = null },
        ) {
            val config = AiPrefs.load(context)
            // remembered, so that the voice goes back there when the subscription ends
            store.voiceBefore = config.sttMode
            if (!AiPrefs.save(context, config.copy(sttMode = SttMode.SUBSCRIPTION))) problem = context.getString(R.string.ai_error_unexpected)
        }
        Ask.Off -> Question(
            title = stringResource(R.string.kva_device_off), text = stringResource(R.string.kva_device_off_text),
            yes = stringResource(R.string.kva_device_off), onNo = { ask = null },
        ) { step { session.switchOff() } }
        Ask.OthersOff -> Question(
            title = stringResource(R.string.kva_others_off), text = stringResource(R.string.kva_others_off_text),
            yes = stringResource(R.string.kva_others_off), onNo = { ask = null },
        ) {
            val said = context.getString(R.string.kva_others_off_done)
            step(said) { session.switchOffOthers() }
        }
        Ask.Forget -> Question(
            title = stringResource(R.string.kva_forget), text = stringResource(R.string.kva_forget_text),
            yes = stringResource(R.string.kva_forget), onNo = { ask = null },
        ) { step { session.forgetAll() } }
    }
}

@Composable
private fun Question(title: String, text: String, yes: String, no: String = stringResource(android.R.string.cancel), onNo: () -> Unit, onYes: () -> Unit) {
    ConfirmationDialog(
        onDismissRequest = onNo, onConfirmed = onYes,
        title = { Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
        content = { Text(text, fontSize = 17.sp) },
        confirmButtonText = yes, cancelButtonText = no,
    )
}

/** How the subscription stands, in the largest letters of the screen. */
@Composable
private fun StateCard(view: KvaView, dayLimit: Int, low: Int) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val (headline, colour) = when (view.headline) {
                KvaHeadline.SOON -> R.string.ai_badge_soon to MaterialTheme.colorScheme.onSurface
                KvaHeadline.NONE -> R.string.kva_state_none to MaterialTheme.colorScheme.onSurface
                KvaHeadline.WORKS -> R.string.kva_state_works to WORKS
                KvaHeadline.ENDED -> R.string.kva_error_ended to ENDED
            }
            Text(stringResource(headline), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = colour)
            val locale = LocalContext.current.resources.configuration.locales[0]
            val day = view.until?.let { kvaDay(it, locale) }
            when (view.headline) {
                KvaHeadline.SOON -> Text(stringResource(R.string.ai_llm_subscription_summary), fontSize = 17.sp)
                KvaHeadline.NONE -> {
                    Text(stringResource(R.string.kva_pitch, dayLimit), fontSize = 17.sp)
                    Text(stringResource(R.string.kva_what), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                KvaHeadline.ENDED -> if (day != null) Text(stringResource(R.string.kva_was_until, day), fontSize = 17.sp)
                KvaHeadline.WORKS -> {
                    if (day != null) Text(stringResource(R.string.kva_paid_until, day), fontSize = 17.sp)
                    val left = view.left
                    val limit = view.limit
                    if (left != null && limit != null && limit > 0) {
                        Text(
                            stringResource(R.string.kva_left, left, limit), Modifier.padding(top = 8.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                            color = if (left == 0) ENDED else if (left <= low) LOW else MaterialTheme.colorScheme.onSurface,
                        )
                        SmoothProgress(left.toFloat() / limit, Modifier.fillMaxWidth().height(10.dp))
                        view.hoursToReset?.let { Text(stringResource(R.string.kva_resets_in, it), fontSize = 16.sp) }
                    }
                    Text(stringResource(R.string.kva_what), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Debug builds without a server only: every state of the screen, to look at. Not translated, never in a release. */
@Composable
private fun PreviewSwitch(chosen: Int, russian: Boolean, onChoose: (Int) -> Unit) {
    Column {
        Text(
            if (russian) "Предпросмотр. У этой сборки нет адреса сервера: экран ничего не отправляет."
            else "Preview. This build has no server address: the screen sends nothing.",
            fontSize = 16.sp, color = LOW,
        )
        val names = if (russian) listOf("Нет", "Работает", "Мало квов", "Закончилась") else listOf("None", "Works", "Few left", "Ended")
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            names.forEachIndexed { index, name ->
                FilterChip(selected = chosen == index, onClick = { onChoose(index) }, label = { Text(name, fontSize = 16.sp) }, modifier = Modifier.padding(end = 8.dp))
            }
        }
    }
}

private fun previewState(which: Int, now: Long): KvaState {
    val day = 86_400L
    val midnight = (now / day + 1) * day
    return when (which) {
        1 -> KvaState("preview", KvaLicence("active", "monthly", now + 21 * day), Kva(183, 200, midnight))
        2 -> KvaState("preview", KvaLicence("active", "monthly", now + 21 * day), Kva(7, 200, midnight))
        3 -> KvaState("preview", KvaLicence("ended", "monthly", now - 3 * day), null)
        else -> KvaState()
    }
}
