// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import kotlin.test.Test
import kotlin.test.assertEquals

class SpeechAdviceTest {
    private fun model(id: String, megabytes: Long, vararg languages: String, live: Boolean = true) = SpeechModel(
        id, "https://example.org/$id", "", megabytes * 1_000_000, "e", "d", "j", "t", "w", languages.toList(), live)

    private val ru = model("ru", 24, "ru")
    private val en = model("en", 57, "en")
    private val ten = model("ten", 106, "ru", "en", "de", "pl", live = false)

    private fun ids(advice: SpeechAdvice) = advice.picks.map { it.model.id to it.languages }

    @Test fun `one model per language when nothing is shared`() {
        val advice = adviseSpeechModels(listOf("en", "ru"), listOf(ru, en))
        assertEquals(setOf("ru" to listOf("ru"), "en" to listOf("en")), ids(advice).toSet())
        assertEquals(emptyList(), advice.uncovered)
    }

    @Test fun `a shared model is taken once instead of one per language`() {
        val advice = adviseSpeechModels(listOf("ru", "en", "pl"), listOf(ru, en, ten))
        assertEquals(listOf("ten" to listOf("ru", "en", "pl")), ids(advice))
    }

    @Test fun `for a single language the live model wins over the shared one`() {
        assertEquals(listOf("ru" to listOf("ru")), ids(adviseSpeechModels(listOf("ru"), listOf(ten, ru))))
    }

    @Test fun `languages without a model are named`() {
        val advice = adviseSpeechModels(listOf("ru", "uz", "ru"), listOf(ru))
        assertEquals(listOf("ru" to listOf("ru")), ids(advice))
        assertEquals(listOf("uz"), advice.uncovered)
    }

    @Test fun `no languages, no advice`() {
        assertEquals(SpeechAdvice(emptyList(), emptyList()), adviseSpeechModels(emptyList(), listOf(ru)))
    }

    @Test fun `recording takes the installed model of the keyboard language`() {
        assertEquals(en, SpeechModels.forLanguage("en", { true }, listOf(ru, en)))
        assertEquals(ru, SpeechModels.forLanguage("ru", { true }, listOf(ru, en)))
    }

    @Test fun `recording falls back to another installed model, or to none`() {
        assertEquals(ru, SpeechModels.forLanguage("en", { it == ru }, listOf(ru, en)))
        assertEquals(null, SpeechModels.forLanguage("en", { false }, listOf(ru, en)))
    }
}
