// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The frog speaks ten languages. A string missing in one of them shows up in English in the middle of
 * another language, and a placeholder that differs closes the keyboard, so both are checked here.
 */
class FrogStringsTest {
    private val languages = listOf("ru", "ar", "es", "fr", "hi", "ja", "in", "pt", "zh-rCN")
    private val entry = Regex("""<string name="([^"]+)"( translatable="false")?>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
    private val placeholder = Regex("""%\d+\$[ds]""")

    private fun strings(folder: String): Map<String, String> =
        entry.findAll(File("src/main/res/$folder/strings_ai.xml").readText())
            .filter { it.groupValues[2].isEmpty() }
            .associate { it.groupValues[1] to it.groupValues[3] }

    private val english = strings("values")

    // a few of the frog's strings have their English in the keyboard's own files
    private val everyEnglishName: Set<String> = File("src/main/res/values").listFiles { file -> file.extension == "xml" }!!
        .flatMap { file -> Regex("""<string name="([^"]+)"""").findAll(file.readText()).map { it.groupValues[1] } }.toSet()

    @Test fun `each of the nine languages has every string of the frog and none of its own`() {
        assertTrue(english.size > 250)
        for (language in languages) {
            val translated = strings("values-$language")
            assertEquals("missing in $language", emptySet<String>(), english.keys - translated.keys)
            assertEquals("translated in $language, but gone from English", emptySet<String>(), translated.keys - everyEnglishName)
        }
    }

    @Test fun `placeholders agree with the English ones`() {
        for (language in languages) {
            val translated = strings("values-$language")
            for ((name, text) in english) {
                val expected = placeholder.findAll(text).map { it.value }.toSortedSet()
                val actual = placeholder.findAll(translated[name].orEmpty()).map { it.value }.toSortedSet()
                assertEquals("$name in $language", expected, actual)
            }
        }
    }

    @Test fun `no string is left empty`() {
        for (language in languages + "") {
            val folder = if (language.isEmpty()) "values" else "values-$language"
            strings(folder).forEach { (name, text) -> assertTrue("$name in $folder", text.isNotBlank()) }
        }
    }

    @Test fun `the subscription has its words and nothing of the demo counter is left`() {
        val names = listOf(
            "kva_state_works", "kva_state_none", "kva_pitch", "kva_what", "kva_sold_on_site", "kva_buy", "kva_code_label",
            "kva_switch_on", "kva_explain", "kva_paid_until", "kva_was_until", "kva_left", "kva_left_short", "kva_resets_in",
            "kva_device_off", "kva_device_off_text", "kva_others_off", "kva_others_off_text", "kva_forget", "kva_forget_text",
            "kva_limit_text", "kva_limit_yes", "kva_link_title", "kva_voice_offer_title", "kva_voice_offer_yes",
            "kva_voice_offer_no", "kva_stt", "kva_stt_summary", "kva_badge_to_server", "kva_badge_needs", "kva_error_ended",
            "kva_error_out", "kva_error_device_off", "kva_error_no_code", "kva_error_limit", "kva_error_too_long",
            "kva_error_update", "kva_error_fair_use", "kva_error_too_often", "kva_error_paused", "kva_error_model_down",
            "kva_out_today", "kva_by_key", "kva_as_heard", "kva_report", "kva_report_title", "kva_report_inaccurate",
            "kva_report_offensive", "kva_report_harmful", "kva_report_other", "kva_report_attach", "kva_report_attach_note",
            "kva_report_sent", "kva_pending", "kva_others_off_done",
        )
        assertEquals(emptyList<String>(), names.filter { it !in english })
        assertEquals(emptyList<String>(), english.keys.filter { it.startsWith("ai_quota_") })
    }
}
