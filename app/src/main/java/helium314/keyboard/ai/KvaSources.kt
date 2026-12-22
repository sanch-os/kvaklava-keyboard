// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** What this build of the app was given about the subscription. Nothing here can be changed on the phone. */
object KvaBuild {
    /** the address of the subscription's server, without "/v1"; empty: this build has no subscription */
    val gateway: String = BuildConfig.KVA_GATEWAY
    val available: Boolean = gateway.isNotEmpty()
    /** a build for Google Play: the subscription is only used here, never sold or advertised */
    val play: Boolean = BuildConfig.KVA_PLAY
    val appVersion: Int = BuildConfig.VERSION_CODE
    /** the settings lead to the subscription's screen; in a debug build without a server that screen is a preview */
    val shown: Boolean = available || BuildConfig.DEBUG
}

/** Now, in the seconds the subscription's server counts in. */
fun kvaNow(): Long = System.currentTimeMillis() / 1000

/**
 * Who answers one press of the frog.
 * [text] changes the text, and recognizes the speech when voice is set to "by subscription".
 * [providerVoice] recognizes the speech when voice is set to "provider API": always the person's own provider.
 */
class FrogSources(val source: TextSource, val text: AiBackend, val providerVoice: AiBackend)

/**
 * Decides who answers the press made at [now] and builds the clients, each with its own key and nothing else:
 * the device key goes only to the [gateway], the person's keys only to the addresses they typed in.
 * [onUsage] counts the person's own requests; what the subscription does is counted by its server.
 */
fun frogSources(
    config: AiConfig,
    state: KvaState,
    now: Long,
    gateway: String,
    appVersion: Int,
    transport: HttpTransport,
    frog: Frog,
    io: CoroutineDispatcher = Dispatchers.IO,
    onKva: (Kva) -> Unit = {},
    onProblem: (KvaProblem) -> Unit = {},
    onUsage: (Int, Int) -> Unit = { _, _ -> },
): FrogSources {
    val own = OpenAiCompatibleClient(config.baseUrl, config.apiKey, transport, io, onUsage)
    // voice may have a provider of its own: the one for text may not transcribe at all
    val providerVoice = if (config.sttBaseUrl.isBlank()) own else OpenAiCompatibleClient(config.sttBaseUrl, config.sttApiKey, transport, io)
    val source = textSource(frog, if (gateway.isEmpty()) KvaState() else state, config.hasOwnModel, now)
    val text = if (source == TextSource.SUBSCRIPTION)
        KvaBackend(gateway, state.token, appVersion, newActionId(), transport, io, onKva, onProblem)
    else own
    return FrogSources(source, text, providerVoice)
}

/** [frogSources] with the phone's memory behind it: the counts and refusals of the server are written down as they come. */
fun KvaStore.sources(
    config: AiConfig,
    now: Long,
    transport: HttpTransport,
    frog: Frog,
    gateway: String = KvaBuild.gateway,
    appVersion: Int = KvaBuild.appVersion,
    io: CoroutineDispatcher = Dispatchers.IO,
    onUsage: (Int, Int) -> Unit = { _, _ -> },
): FrogSources = frogSources(config, state(), now, gateway, appVersion, transport, frog, io,
    onKva = { update(kva = it) }, onProblem = ::note, onUsage = onUsage)

/** The kinds of complaint about an answer: the server's word for each, and the phone's. */
val REPORT_KINDS: List<Pair<String, Int>> = listOf(
    "inaccurate" to R.string.kva_report_inaccurate,
    "offensive" to R.string.kva_report_offensive,
    "harmful" to R.string.kva_report_harmful,
    "other" to R.string.kva_report_other,
)

private const val MAX_REPORT_TEXT = 20_000

/**
 * What a complaint carries besides its kind: the request and the answer, and only when the person ticked [attach].
 * Without the tick nothing they wrote or said leaves the phone.
 */
fun reportTexts(attach: Boolean, exchange: AiController.Exchange?): Pair<String?, String?> =
    if (!attach || exchange == null) null to null
    else exchange.request.take(MAX_REPORT_TEXT) to exchange.answer.take(MAX_REPORT_TEXT)
