// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava modules: puts an answer from StripAnswers into the suggestion strip
package helium314.keyboard.widgets

import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.dictionary.Dictionary
import java.time.LocalDate
import java.util.Locale

object StripAnswersHook {
    /**
     * [words] with an answer in front when there is one. A sum's answer leads the strip after «=»; the date
     * stands next to the word «дата» being typed and never becomes an autocorrection: a space keeps the word.
     */
    @JvmStatic
    fun withAnswer(words: SuggestedWords, before: CharSequence?, typed: String?, locale: Locale): SuggestedWords {
        val composing = !typed.isNullOrEmpty()
        val answer = (if (composing) StripAnswers.date(typed!!, LocalDate.now(), locale)
            else before?.let { StripAnswers.arithmetic(it.takeLast(48).toString()) }) ?: return words
        val list = ArrayList<SuggestedWordInfo>()
        for (i in 0 until words.size()) list += words.getInfo(i)
        if (list.any { it.mWord == answer }) return words
        val info = SuggestedWordInfo(answer, "", Int.MAX_VALUE,
            if (composing) SuggestedWordInfo.KIND_CORRECTION else SuggestedWordInfo.KIND_PREDICTION,
            Dictionary.DICTIONARY_HARDCODED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE)
        list.add(if (composing) minOf(1, list.size) else 0, info)
        return SuggestedWords(list, words.mRawSuggestions, words.mTypedWordInfo, words.mTypedWordValid,
            false, words.mIsObsoleteSuggestions, words.mInputStyle, words.mSequenceNumber)
    }
}
