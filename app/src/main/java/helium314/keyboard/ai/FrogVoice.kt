// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import helium314.keyboard.latin.R
import kotlin.random.Random

/** The frog's words: how it croaks in each language and the verbs it shows while working. */
object FrogVoice {

    /** Keyed by the names in [AiPrefs.languages]. */
    private val croaks = mapOf(
        "English" to "ribbit",
        "Russian" to "ква-ква",
        "Ukrainian" to "ква-ква",
        "German" to "quak-quak",
        "French" to "croâ-croâ",
        "Spanish" to "croac-croac",
        "Italian" to "cra-cra",
        "Portuguese" to "croac",
        "Polish" to "kum-kum",
        "Turkish" to "vrak-vrak",
        "Chinese" to "呱呱",
        "Japanese" to "ケロケロ",
        "Korean" to "개굴개굴",
        "Arabic" to "نق نق",
        "Hindi" to "टर्र-टर्र",
        "Indonesian" to "kwok-kwok",
    )

    private val spaceCroaks = mapOf(
        "ru" to "ква", "uk" to "ква", "be" to "ква", "bg" to "ква", "en" to "ribbit", "es" to "croac", "pt" to "croac",
        "fr" to "coâ", "de" to "quak", "it" to "cra", "pl" to "kum", "tr" to "vrak", "zh" to "呱呱", "ja" to "ケロ",
        "ko" to "개굴", "ar" to "نق", "hi" to "टर्र", "in" to "kwok", "id" to "kwok",
    )

    /** The croak written on the space bar of a layout for [languageCode], an ISO code such as "ru". */
    fun spaceCroak(languageCode: String): String = spaceCroaks[languageCode.lowercase()] ?: "kva"

    fun croakFor(language: String): String = croaks[language] ?: "ква-ква"

    private val croakWords = setOf(
        "ква", "квак", "kva", "kwa", "ribbit", "croak",
        // what speech recognition makes of a lone "ква"
        "ка", "кв", "кова", "куа", "кваква", "квакв", "qua", "kua",
        "croac", "cuac", "croa", "croâ", "coa", "coâ", "quak", "kwok", "krok",
        "呱", "呱呱", "ケロ", "ケロケロ", "けろけろ", "टर्र", "टर", "نق", "نقنق",
    )

    /** True when the user only croaked at the frog: a few croaks and nothing else. */
    fun isCroak(transcript: String): Boolean {
        val words = wordsOf(transcript)
        return words.size in 1..4 && words.all { it in croakWords }
    }

    private fun wordsOf(transcript: String) = transcript.lowercase().split(notLetters).filter { it.isNotEmpty() }

    // marks belong to the word: without them Hindi and Arabic words fall apart at every vowel sign
    private val notLetters = Regex("[^\\p{L}\\p{M}]+")

    // said alone, and nothing else, these get an answer from the frog itself
    private val eggs = mapOf(
        "царевна лягушка" to "\uD83D\uDC51\uD83D\uDC38", "лягушка царевна" to "\uD83D\uDC51\uD83D\uDC38",
        "frog princess" to "\uD83D\uDC51\uD83D\uDC38",
        "болото" to "\uD83E\uDEB7\uD83D\uDC38\uD83C\uDF3F", "swamp" to "\uD83E\uDEB7\uD83D\uDC38\uD83C\uDF3F",
        "лягушка путешественница" to "\uD83E\uDD86\uD83D\uDC38\uD83E\uDD86",
        "головастик" to "\uD83D\uDCA7\uD83D\uDC38", "tadpole" to "\uD83D\uDCA7\uD83D\uDC38",
    ) + listOf("pantano", "pântano", "brejo", "marais", "rawa", "沼泽", "沼", "مستنقع", "दलदल").associateWith { "\uD83E\uDEB7\uD83D\uDC38\uD83C\uDF3F" } +
        listOf("renacuajo", "girino", "têtard", "kecebong", "berudu", "蝌蚪", "おたまじゃくし", "شرغوف", "टैडपोल").associateWith { "\uD83D\uDCA7\uD83D\uDC38" }

    // real words every recogniser knows, for when the croak itself is misheard
    private val frogNames = setOf("лягушка", "жабка", "frog")

    /** What the frog writes by itself when the user only said one of its secret words; null for ordinary speech. */
    fun egg(transcript: String): String? =
        if (isCroak(transcript) || wordsOf(transcript).joinToString(" ") in frogNames) "\uD83D\uDC38" else eggs[wordsOf(transcript).joinToString(" ")]

    private val translateStems = listOf(
        "перев", "переклад", "translat", "übersetz", "tradu", "terjemah", "翻译", "翻譯", "翻訳", "訳し", "ترجم", "अनुवाद", "çevir",
    )
    private val languageStems = mapOf(
        "англ" to "English", "english" to "English", "русск" to "Russian", "russian" to "Russian",
        "украин" to "Ukrainian", "ukrain" to "Ukrainian", "немец" to "German", "german" to "German",
        "франц" to "French", "french" to "French", "испан" to "Spanish", "spanish" to "Spanish",
        "итал" to "Italian", "italian" to "Italian", "португ" to "Portuguese", "portug" to "Portuguese",
        "польск" to "Polish", "polish" to "Polish", "турец" to "Turkish", "turkish" to "Turkish",
        "китай" to "Chinese", "chinese" to "Chinese", "япон" to "Japanese", "japan" to "Japanese",
        "корей" to "Korean", "korean" to "Korean", "араб" to "Arabic", "arab" to "Arabic", "хинди" to "Hindi", "hindi" to "Hindi",
        "индонез" to "Indonesian", "indones" to "Indonesian",
        // the same names as speakers of the other interface languages say them
        "inglés" to "English", "inglês" to "English", "anglais" to "English", "inggris" to "English",
        "英语" to "English", "英文" to "English", "英語" to "English", "إنجليزي" to "English", "انجليزي" to "English", "अंग्रेज़ी" to "English", "अंग्रेजी" to "English",
        "español" to "Spanish", "espanhol" to "Spanish", "espagnol" to "Spanish", "spanyol" to "Spanish",
        "西班牙" to "Spanish", "スペイン" to "Spanish", "إسباني" to "Spanish", "स्पेनिश" to "Spanish",
        "francés" to "French", "francês" to "French", "français" to "French", "prancis" to "French",
        "法语" to "French", "法文" to "French", "フランス" to "French", "فرنسي" to "French", "फ़्रेंच" to "French",
        "alemán" to "German", "alemão" to "German", "allemand" to "German", "jerman" to "German",
        "德语" to "German", "ドイツ" to "German", "ألماني" to "German", "जर्मन" to "German",
        "ruso" to "Russian", "russe" to "Russian", "rusia" to "Russian", "俄语" to "Russian", "ロシア" to "Russian", "روسي" to "Russian", "रूसी" to "Russian",
        "chino" to "Chinese", "chinês" to "Chinese", "chinois" to "Chinese", "mandarin" to "Chinese",
        "中文" to "Chinese", "汉语" to "Chinese", "中国語" to "Chinese", "صيني" to "Chinese", "चीनी" to "Chinese",
        "japonés" to "Japanese", "japonês" to "Japanese", "japonais" to "Japanese", "jepang" to "Japanese",
        "日语" to "Japanese", "日文" to "Japanese", "日本語" to "Japanese", "ياباني" to "Japanese", "जापानी" to "Japanese",
        "árabe" to "Arabic", "阿拉伯" to "Arabic", "アラビア" to "Arabic", "عربي" to "Arabic", "अरबी" to "Arabic",
        "印地" to "Hindi", "ヒンディー" to "Hindi", "هندي" to "Hindi", "हिंदी" to "Hindi", "हिन्दी" to "Hindi",
        "印尼" to "Indonesian", "インドネシア" to "Indonesian", "إندونيسي" to "Indonesian",
    )

    /**
     * After a translation the frog croaks the way frogs do in that language, which also tells the user
     * which language it went into. Null when the instruction was not about translating.
     */
    fun translationCroak(instruction: String, defaultLanguage: String): String? {
        val said = instruction.lowercase()
        if (translateStems.none { it in said }) return null
        val language = languageStems.entries.firstOrNull { it.key in said }?.value ?: defaultLanguage
        return croakFor(language)
    }

    /** An error in the frog's own words, each ending in what to do; null where the plain text carries details. */
    fun errorLine(error: AiException): Int? = when (error) {
        is AiException.NoApiKey -> R.string.ai_frog_error_no_key
        is AiException.Network -> R.string.ai_frog_error_network
        is AiException.Timeout -> R.string.ai_frog_error_timeout
        is AiException.Unauthorized -> R.string.ai_frog_error_unauthorized
        is AiException.RateLimited -> R.string.ai_frog_error_rate_limited
        is AiException.TextTooLong -> R.string.ai_frog_error_too_long
        is AiException.NothingToEdit -> R.string.ai_frog_error_nothing
        is AiException.EditorChanged -> R.string.ai_frog_error_changed
        is AiException.NoSpeech -> R.string.ai_frog_error_no_speech
        else -> null
    }

    /** "Done" in several voices: the last third of [words] are the rare ones and come up about one time in eight. */
    fun doneWord(words: List<String>, random: Random = Random.Default): String {
        if (words.isEmpty()) return ""
        val rareFrom = words.size - words.size / 3
        val rare = rareFrom < words.size && random.nextInt(8) == 0
        return if (rare) words[rareFrom + random.nextInt(words.size - rareFrom)] else words[random.nextInt(rareFrom)]
    }

    /** Shows the verbs in random order, never the same one twice in a row. */
    class VerbCycler(private val verbs: List<String>, private val random: Random = Random.Default) {
        private var last = -1

        fun next(): String {
            if (verbs.isEmpty()) return ""
            if (verbs.size == 1) return verbs[0]
            var index = random.nextInt(verbs.size - 1)
            if (index >= last && last >= 0) index++ // skip the previous one without retrying
            last = index
            return verbs[index]
        }
    }
}
