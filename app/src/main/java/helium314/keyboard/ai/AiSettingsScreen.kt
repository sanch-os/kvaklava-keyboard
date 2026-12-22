// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import helium314.keyboard.latin.utils.locale
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.settings.DropDownField
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.PreferenceCategory
import kotlinx.coroutines.launch

@Composable
fun AiSettingsScreen(onClickBack: () -> Unit, onOpenSubscription: () -> Unit = {}) {
    val context = LocalContext.current
    val kvaStore = remember { kvaStore(context) }
    var kva by remember { mutableStateOf(kvaStore.state()) }
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(AiPrefs.load(context)) }
    var keyVisible by remember { mutableStateOf(false) }
    var frogSkin by remember { mutableStateOf(FrogSkin.of(context)) }
    var keyVerified by remember { mutableStateOf(AiPrefs.isKeyVerified(context) && config.apiKey.isNotBlank()) }
    var replacingKey by remember { mutableStateOf(false) }
    var newKey by remember { mutableStateOf("") }
    var checkResult by remember { mutableStateOf<String?>(null) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsOpen by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf(AiPrefs.recentModels(context)) }
    var roles by remember { mutableStateOf(AiPrefs.roles(context)) }
    var usage by remember { mutableStateOf(AiPrefs.usage(context)) }
    val speechStore = remember { SpeechModelStore(File(context.filesDir, SPEECH_MODELS_DIR)) }
    var resumes by remember { mutableStateOf(0) }
    var micGranted by remember { mutableStateOf(MicPermissionActivity.hasMicPermission(context)) }
    val micRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micGranted = it }

    fun update(changed: AiConfig) {
        if (changed.apiKey != config.apiKey && keyVerified) {
            keyVerified = false
            AiPrefs.setKeyVerified(context, false)
        }
        // only what this screen changed is written: the stored config may be newer than the copy held here
        val merged = AiPrefs.load(context).withChanges(before = config, after = changed)
        config = merged
        // a phone whose key storage fails cannot keep the key: say so instead of losing it without a word
        checkResult = if (AiPrefs.save(context, merged)) null else context.getString(R.string.ai_error_unexpected)
    }

    // back on screen after the keyboard or another settings window was used: show what is stored now
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                config = AiPrefs.load(context)
                kva = kvaStore.state()
                recent = AiPrefs.recentModels(context)
                usage = AiPrefs.usage(context)
                resumes++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // one thought per screen, as in the lessons: a short list first, each part on a page of its own
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(HUB) }
    androidx.activity.compose.BackHandler(enabled = page != HUB) { page = HUB }

    fun client() = OpenAiCompatibleClient(config.baseUrl, config.apiKey, UrlConnectionTransport())

    SearchSettingsScreen(onClickBack = { if (page == HUB) onClickBack() else page = HUB }, title = stringResource(R.string.ai_settings_title), settings = emptyList()) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            androidx.compose.runtime.key(page) { Column(Modifier.verticalScroll(rememberScrollState()).padding(innerPadding)) {
                if (!AiPrefs.isSupported()) {
                    Text(stringResource(R.string.ai_unsupported), Modifier.padding(16.dp))
                    return@Column
                }
                if (page == HUB) Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                    val voice = when (config.sttMode) {
                        SttMode.API -> R.string.ai_stt_api
                        SttMode.SUBSCRIPTION -> R.string.kva_stt
                        SttMode.SYSTEM -> R.string.ai_stt_system
                        SttMode.DEVICE -> R.string.ai_stt_device
                    }
                    // a build without the subscription's server says so and leads nowhere; a debug one shows a preview
                    val kvaCount = kva.takeIf { it.works }?.kva?.at(kvaNow())
                    PageCard(R.string.ai_llm_subscription, stringResource(when {
                        !KvaBuild.available -> R.string.ai_badge_soon
                        kva.works -> R.string.kva_state_works
                        kva.on -> R.string.kva_error_ended
                        else -> R.string.kva_state_none
                    }) + (kvaCount?.let { " · " + stringResource(R.string.kva_left_short, it.left) } ?: ""),
                        enabled = KvaBuild.shown, onClick = onOpenSubscription)
                    PageCard(R.string.ai_section_provider, if (config.apiKey.isBlank()) stringResource(R.string.ai_badge_needs_key) else config.model) { page = 0 }
                    PageCard(R.string.ai_section_network, stringResource(R.string.ai_llm_key) + " · " + stringResource(R.string.ai_llm_phone)) { page = 1 }
                    PageCard(R.string.ai_section_voice, stringResource(voice)) { page = 2 }
                    PageCard(R.string.ai_section_frog, stringResource(frogSkin.title) + " · " + config.targetLanguage) { page = 3 }
                    PageCard(R.string.ai_section_usage, stringResource(R.string.ai_usage_short, usage.requests, usage.inputTokens + usage.outputTokens)) { page = 4 }
                    PageCard(R.string.ai_section_privacy, stringResource(R.string.ai_privacy_summary)) { page = 5 }
                    // KvaKlava widgets: what each widget was allowed, in one place
                    PageCard(R.string.widgets_page_title, stringResource(R.string.widgets_page_summary,
                        remember { helium314.keyboard.widgets.KeyboardWidget.all(context).size })) { page = 6 }
                }

                if (page == 0) Appear(0) { Column {
                PreferenceCategory(stringResource(R.string.ai_section_provider))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.ai_preset), style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth()) {
                        var presetsOpen by remember { mutableStateOf(false) }
                        OutlinedButton(onClick = { presetsOpen = true }) {
                            Text(AiPrefs.presets.firstOrNull { it.baseUrl == config.baseUrl }?.name ?: "…")
                        }
                        DropdownMenu(expanded = presetsOpen, onDismissRequest = { presetsOpen = false }) {
                            AiPrefs.presets.forEach { preset ->
                                DropdownMenuItem(text = { Text(preset.name) }, onClick = {
                                    presetsOpen = false
                                    models = emptyList()
                                    update(config.copy(baseUrl = preset.baseUrl, model = preset.model, sttModel = preset.sttModel,
                                        sttMode = if (preset.sttModel.isEmpty()) SttMode.SYSTEM else config.sttMode))
                                })
                            }
                        }
                    }
                    Field(R.string.ai_base_url, config.baseUrl, KeyboardType.Uri) { update(config.copy(baseUrl = it)) }
                    if (keyVerified && !replacingKey) {
                        Text(stringResource(R.string.ai_api_key), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                        Text(AiPrefs.maskKey(config.apiKey), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.ai_key_hidden), style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton(onClick = { newKey = ""; replacingKey = true }) { Text(stringResource(R.string.ai_replace_key)) }
                            TextButton(onClick = { update(config.copy(apiKey = "")) }) { Text(stringResource(R.string.ai_delete_key)) }
                        }
                    } else OutlinedTextField(
                        // while replacing, the old key stays in use until a new one is typed, and is never put in the field
                        value = if (replacingKey) newKey else config.apiKey,
                        onValueChange = {
                            if (replacingKey) {
                                newKey = it
                                if (it.isNotBlank()) update(config.copy(apiKey = it))
                            } else update(config.copy(apiKey = it))
                        },
                        label = { Text(stringResource(R.string.ai_api_key)) },
                        supportingText = { Text(stringResource(R.string.ai_api_key_hint)) },
                        singleLine = true,
                        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            TextButton(onClick = { keyVisible = !keyVisible }) {
                                Text(stringResource(if (keyVisible) R.string.ai_hide_key else R.string.ai_show_key))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Field(R.string.ai_model, config.model, KeyboardType.Ascii) { update(config.copy(model = it)) }
                    ModelRoles(roles, config.model,
                        onPin = { role -> AiPrefs.setRole(context, role, config.model); AiPrefs.rememberModel(context, config.model); roles = AiPrefs.roles(context) },
                        onFree = { role -> AiPrefs.setRole(context, role, ""); roles = AiPrefs.roles(context) },
                        onUse = { model -> update(config.copy(model = model)) })
                    // the models picked lately: one tap switches
                    if (recent.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
                        recent.forEach { model ->
                            FilterChip(
                                selected = model == config.model,
                                onClick = { update(config.copy(model = model)) },
                                label = { Text(model, fontSize = 16.sp) },
                                // the cross takes the model off this list; the model in use stays in the field above
                                trailingIcon = {
                                    androidx.compose.material3.Icon(
                                        androidx.compose.ui.res.painterResource(R.drawable.ic_close),
                                        contentDescription = stringResource(R.string.ai_model_forget, model),
                                        modifier = Modifier.size(22.dp).clickable {
                                            AiPrefs.forgetModel(context, model)
                                            recent = AiPrefs.recentModels(context)
                                        },
                                    )
                                },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            scope.launch {
                                try {
                                    models = client().listModels()
                                    modelsOpen = models.isNotEmpty()
                                    checkResult = if (models.isEmpty()) context.getString(R.string.ai_models_empty) else null
                                } catch (e: Exception) {
                                    checkResult = e.asAiException().userMessage(context)
                                }
                            }
                        }) { Text(stringResource(R.string.ai_load_models)) }
                        DropdownMenu(expanded = modelsOpen, onDismissRequest = { modelsOpen = false }) {
                            // what is typed in the field narrows the list, unless it matches nothing
                            val typed = config.model.trim()
                            // a model that is already chosen is not a search: show everything
                            val shown = if (typed in models) models
                                else models.filter { it.contains(typed, ignoreCase = true) }.ifEmpty { models }
                            shown.forEach { model ->
                                DropdownMenuItem(text = { Text(model) }, onClick = {
                                    modelsOpen = false
                                    update(config.copy(model = model))
                                    AiPrefs.rememberModel(context, model)
                                    recent = AiPrefs.recentModels(context)
                                })
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            checkResult = context.getString(R.string.ai_test_running)
                            scope.launch {
                                checkResult = try {
                                    client().complete(config.model, "Reply with the single word: ok", "ping")
                                    if (config.apiKey.isNotBlank()) {
                                        AiPrefs.setKeyVerified(context, true)
                                        keyVerified = true
                                        replacingKey = false
                                        keyVisible = false
                                    }
                                    context.getString(R.string.ai_test_ok)
                                } catch (e: Exception) {
                                    e.asAiException().userMessage(context)
                                }
                            }
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    ) { Text(stringResource(R.string.ai_test)) }
                    checkResult?.let { Text(it, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium) }
                }

                } }
                if (page == 1) Appear(0) { Column {
                PreferenceCategory(stringResource(R.string.ai_section_network))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    LocalLlmSection(resumes, if (config.apiKey.isBlank()) null else { system, user -> client().complete(config.model, system, user) },
                        onOpenProvider = { page = 0 }, onOpenSubscription = onOpenSubscription.takeIf { KvaBuild.shown }, subscription = kva)
                }

                } }
                if (page == 2) Appear(0) { Column {
                PreferenceCategory(stringResource(R.string.ai_section_voice))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.ai_stt_mode), style = MaterialTheme.typography.bodyLarge)
                    if (KvaBuild.available) OptionCard(
                        stringResource(R.string.kva_stt), stringResource(R.string.kva_stt_summary),
                        listOfNotNull(
                            Badge(stringResource(R.string.kva_badge_needs), BadgeKind.CAUTION).takeIf { !kva.works },
                            Badge(stringResource(R.string.kva_badge_to_server), BadgeKind.CAUTION),
                        ),
                        config.sttMode == SttMode.SUBSCRIPTION,
                    ) {
                        // without a subscription there is nothing to choose here: the card leads to where one is switched on
                        if (!kva.works) onOpenSubscription()
                        else if (config.sttMode != SttMode.SUBSCRIPTION) {
                            kvaStore.voiceBefore = config.sttMode
                            update(config.copy(sttMode = SttMode.SUBSCRIPTION))
                        }
                    }
                    OptionCard(
                        stringResource(R.string.ai_stt_api), stringResource(R.string.ai_stt_api_summary),
                        listOf(
                            Badge(stringResource(R.string.ai_badge_recommended), BadgeKind.GOOD),
                            Badge(stringResource(R.string.ai_badge_needs_key), BadgeKind.CAUTION),
                            Badge(stringResource(R.string.ai_badge_audio_to_provider), BadgeKind.CAUTION),
                        ),
                        config.sttMode == SttMode.API,
                    ) { update(config.copy(sttMode = SttMode.API)) }
                    OptionCard(
                        stringResource(R.string.ai_stt_system), stringResource(R.string.ai_stt_system_summary),
                        listOf(
                            Badge(stringResource(R.string.ai_badge_free), BadgeKind.GOOD),
                            Badge(stringResource(R.string.ai_badge_no_download), BadgeKind.GOOD),
                            Badge(stringResource(R.string.ai_badge_stops_on_pauses), BadgeKind.CAUTION),
                        ),
                        config.sttMode == SttMode.SYSTEM,
                    ) { update(config.copy(sttMode = SttMode.SYSTEM)) }
                    OptionCard(
                        stringResource(R.string.ai_stt_device),
                        stringResource(if (DeviceRecognizer.isSupported) R.string.ai_stt_device_summary else R.string.ai_stt_device_unsupported),
                        listOf(
                            Badge(stringResource(R.string.ai_badge_offline), BadgeKind.GOOD),
                            Badge(stringResource(R.string.ai_badge_voice_stays), BadgeKind.GOOD),
                        ),
                        config.sttMode == SttMode.DEVICE,
                    ) { if (DeviceRecognizer.isSupported) update(config.copy(sttMode = SttMode.DEVICE)) }
                    if (config.sttMode == SttMode.DEVICE) SpeechModelCards(speechStore, resumes)
                    if (config.sttMode == SttMode.API) {
                        val ownVoiceAddress = config.sttBaseUrl.isNotBlank() && AiPrefs.voicePresets.none { it.baseUrl == config.sttBaseUrl.trim() }
                        Text(stringResource(R.string.ai_voice_provider), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(
                                selected = config.sttBaseUrl.isBlank(),
                                onClick = { update(config.copy(sttBaseUrl = "", sttApiKey = "")) },
                                label = { Text(stringResource(R.string.ai_voice_provider_same), fontSize = 16.sp) },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                            AiPrefs.voicePresets.forEach { preset ->
                                FilterChip(
                                    selected = config.sttBaseUrl.trim() == preset.baseUrl,
                                    onClick = { update(config.copy(sttBaseUrl = preset.baseUrl, sttModel = preset.sttModel)) },
                                    label = { Text(preset.name, fontSize = 16.sp) },
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                            FilterChip(
                                selected = ownVoiceAddress,
                                onClick = { if (!ownVoiceAddress) update(config.copy(sttBaseUrl = "https://")) },
                                label = { Text(stringResource(R.string.ai_voice_provider_own), fontSize = 16.sp) },
                            )
                        }
                        if (config.sttBaseUrl.isBlank()) {
                            // the presets know which providers have no transcription at all
                            if (AiPrefs.voiceCannotWork(config)) Text(stringResource(R.string.ai_voice_provider_cannot), Modifier.padding(vertical = 6.dp),
                                fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error)
                        } else {
                            // a known provider needs no address typed: only the key
                            if (ownVoiceAddress)
                                Field(R.string.ai_voice_base_url, config.sttBaseUrl, KeyboardType.Uri) { update(config.copy(sttBaseUrl = it)) }
                            OutlinedTextField(
                                value = config.sttApiKey,
                                onValueChange = { update(config.copy(sttApiKey = it)) },
                                label = { Text(stringResource(R.string.ai_voice_api_key)) },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            )
                        }
                        // a choice where the models are known, nothing where speech cannot work, typing only for an own address
                        val speechModels = AiPrefs.speechModelChoices(config)
                        when {
                            AiPrefs.voiceCannotWork(config) -> Unit
                            speechModels.isNotEmpty() -> {
                                Text(stringResource(R.string.ai_stt_model), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge)
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    speechModels.forEach { model ->
                                        FilterChip(
                                            selected = AiPrefs.speechModel(config) == model,
                                            onClick = { update(config.copy(sttModel = model)) },
                                            label = { Text(model, fontSize = 16.sp) },
                                            modifier = Modifier.padding(end = 8.dp),
                                        )
                                    }
                                }
                            }
                            else -> Field(R.string.ai_stt_model, config.sttModel, KeyboardType.Ascii) { update(config.copy(sttModel = it)) }
                        }
                    }
                }
                if (config.sttMode == SttMode.SYSTEM) Toggle(R.string.ai_quiet_restarts, R.string.ai_quiet_restarts_summary, config.quietRestarts) {
                    update(config.copy(quietRestarts = it))
                }
                Column(Modifier.padding(horizontal = 16.dp)) {
                }
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.ai_auto_finish), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.ai_auto_finish_summary), style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(3, 5, 10, 0).forEach { seconds ->
                            FilterChip(
                                selected = config.autoFinishSeconds == seconds,
                                onClick = { update(config.copy(autoFinishSeconds = seconds)) },
                                label = {
                                    Text(if (seconds == 0) stringResource(R.string.ai_auto_finish_never)
                                        else stringResource(R.string.ai_auto_finish_seconds, seconds), fontSize = 16.sp)
                                },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    }
                }
                Toggle(R.string.ai_mic_permission, if (micGranted) R.string.ai_mic_granted else R.string.ai_mic_grant,
                    checked = micGranted, enabled = !micGranted) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) micRequest.launch(Manifest.permission.RECORD_AUDIO)
                }
                Toggle(R.string.ai_auto_send, R.string.ai_auto_send_summary, config.autoSend) {
                    update(config.copy(autoSend = it))
                }

                } }
                if (page == 3) Appear(0) { Column {
                PreferenceCategory(stringResource(R.string.ai_section_frog))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    // the same choice as a swipe up or down on the frog
                    Text(stringResource(R.string.ai_frog_choice), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.ai_frog_choice_summary), style = MaterialTheme.typography.bodyMedium)
                    var frog by remember { mutableStateOf(pickedFrog(context)) }
                    frogsOn(context).forEach { one ->
                        OptionCard(stringResource(FrogBadge.name(one)), "", emptyList(), frog == one) {
                            frog = one
                            AiPrefs.saveFrog(context, one)
                        }
                    }
                    Text(stringResource(R.string.ai_frog_skin_icon_note), Modifier.padding(top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.bodyLarge)
                    FrogSkin.entries.forEach { look ->
                        OptionCard(stringResource(look.title), "", emptyList(), frogSkin == look, picture = look.closed) {
                            frogSkin = look
                            AiPrefs.setFrogSkin(context, look)
                            FrogIcon.choose(context, look) // the home-screen icon follows once the settings are left
                            // the frog key is an icon of the keyboard, drawn when its theme loads
                            helium314.keyboard.keyboard.internal.KeyboardIconsSet.instance.loadIcons(context)
                            helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().setThemeNeedsReload()
                        }
                    }
                }
                // the demo widget plans are gone: widgets come with Ква+ or an own key (WidgetPlan.mayMake)
                Toggle(R.string.ai_frog_mode, R.string.ai_frog_mode_summary, config.frogMode) {
                    update(config.copy(frogMode = it))
                }
                // the small frog pill (MiniFrogCard) is merged but not yet wired into the three frogs hold: no switch until it is
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.ai_target_language), style = MaterialTheme.typography.bodyLarge)
                    DropDownField(
                        items = AiPrefs.languages,
                        selectedItem = config.targetLanguage,
                        onSelected = { update(config.copy(targetLanguage = it)) },
                    ) { Text(it) }
                }

                } }
                if (page == 4) Appear(0) { Column {
                PreferenceCategory(stringResource(R.string.ai_section_usage))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        stringResource(R.string.ai_usage_summary, usage.requests, usage.inputTokens + usage.outputTokens),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(stringResource(R.string.ai_usage_note), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { AiPrefs.resetUsage(context); usage = AiPrefs.usage(context) }) {
                        Text(stringResource(R.string.ai_usage_reset))
                    }
                }

                } }
                if (page == 5) Appear(0) { Column {
                PreferenceCategory(stringResource(R.string.ai_section_privacy))
                Text(stringResource(R.string.ai_privacy), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.ai_privacy_backup), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                if (KvaBuild.available) {
                    Text(stringResource(R.string.ai_llm_subscription), Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.kva_explain), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
                }
                } }
                if (page == 6) Appear(0) { Column {
                PreferenceCategory(stringResource(R.string.widgets_page_title))
                helium314.keyboard.widgets.WidgetsSettingsPage()
                } }
            } }
        }
    }
}

private const val HUB = -1

/** One line of the short list that opens a page: what it is and what is chosen there now. */
@Composable
private fun PageCard(title: Int, summary: String, enabled: Boolean = true, onClick: () -> Unit) {
    androidx.compose.material3.Surface(
        onClick = onClick, enabled = enabled, shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                if (summary.isNotEmpty()) Text(summary, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            if (enabled) Text("\u203A", fontSize = 26.sp, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Field(label: Int, value: String, keyboardType: KeyboardType, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
}

@Composable
private fun Choice(title: Int, summary: Int, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(summary), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Toggle(title: Int, summary: Int, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(summary), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
