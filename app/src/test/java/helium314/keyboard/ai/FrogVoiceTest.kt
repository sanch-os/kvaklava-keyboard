// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FrogVoiceTest {

    @Test fun `every language in the settings has its own croak`() {
        for (language in AiPrefs.languages) assertTrue(language, FrogVoice.croakFor(language).isNotBlank())
        assertEquals("croâ-croâ", FrogVoice.croakFor("French"))
        assertEquals("ribbit", FrogVoice.croakFor("English"))
    }

    @Test fun `an unknown language croaks in russian`() {
        assertEquals("ква-ква", FrogVoice.croakFor("Klingon"))
    }

    @Test fun `only croaking counts as a croak`() {
        assertTrue(FrogVoice.isCroak("Ква"))
        assertTrue(FrogVoice.isCroak("ква-ква, ква!"))
        assertTrue(FrogVoice.isCroak("ribbit ribbit"))
        assertFalse(FrogVoice.isCroak(""))
        assertFalse(FrogVoice.isCroak("ква ква ква ква ква"))
        assertEquals("\uD83D\uDC38", FrogVoice.egg("Ква!"))
        assertEquals("\uD83D\uDC51\uD83D\uDC38", FrogVoice.egg("Царевна-лягушка"))
        assertEquals(null, FrogVoice.egg("болото было глубоким"))
        assertEquals("ケロケロ", FrogVoice.translationCroak("переведи на японский", "English"))
        assertEquals("ribbit", FrogVoice.translationCroak("translate this", "English"))
        assertEquals(null, FrogVoice.translationCroak("исправь ошибки", "English"))
        val words = listOf("a", "b", "c", "d", "e", "f")
        assertTrue((1..200).all { FrogVoice.doneWord(words, kotlin.random.Random(it)) in words })
        assertFalse(FrogVoice.isCroak("напиши ква"))
        assertFalse(FrogVoice.isCroak("квартира"))
    }

    @Test fun `verbs never repeat back to back`() {
        val cycler = FrogVoice.VerbCycler(listOf("a", "b", "c"), Random(1))
        var previous = cycler.next()
        val seen = mutableSetOf(previous)
        repeat(200) {
            val next = cycler.next()
            assertNotEquals(previous, next)
            seen += next
            previous = next
        }
        assertEquals(setOf("a", "b", "c"), seen)
    }

    @Test fun `a single verb or none is fine`() {
        assertEquals("a", FrogVoice.VerbCycler(listOf("a")).next())
        assertEquals("", FrogVoice.VerbCycler(emptyList()).next())
    }

    @Test fun `the frog answers a croak in the other interface languages`() {
        for (croak in listOf("croac", "Coâ!", "kwok kwok", "呱呱", "ケロケロ", "टर्र", "نق نق"))
            assertEquals(croak, "\uD83D\uDC38", FrogVoice.egg(croak))
        assertEquals(null, FrogVoice.egg("टर्र करके दिखाओ"))
        assertEquals("\uD83D\uDCA7\uD83D\uDC38", FrogVoice.egg("Renacuajo"))
    }

    @Test fun `a translation asked for in another language is croaked in the right one`() {
        assertEquals("ribbit", FrogVoice.translationCroak("traduce al inglés", "Russian"))
        assertEquals("ケロケロ", FrogVoice.translationCroak("terjemahkan ke bahasa Jepang", "English"))
        assertEquals("ribbit", FrogVoice.translationCroak("翻译成英语", "Chinese"))
        assertEquals("croac-croac", FrogVoice.translationCroak("ترجم إلى الإسبانية", "English"))
        assertEquals("kwok-kwok", FrogVoice.translationCroak("अनुवाद करो", "Indonesian"))
    }

    @Test fun `the space bar croaks in the language of the layout`() {
        assertEquals("ква", FrogVoice.spaceCroak("ru"))
        assertEquals("ribbit", FrogVoice.spaceCroak("en"))
        assertEquals("ケロ", FrogVoice.spaceCroak("ja"))
        assertEquals("kva", FrogVoice.spaceCroak("sw"))
    }

    @Test fun `the phone model is spoken to in russian only for cyrillic`() {
        assertEquals(LocalPunctuation.SYSTEM, LocalPunctuation.systemFor("привет как дела"))
        assertNotEquals(LocalPunctuation.SYSTEM, LocalPunctuation.systemFor("hola cómo estás"))
        assertNotEquals(LocalPunctuation.SYSTEM, LocalPunctuation.systemFor("こんにちは"))
    }

    @Test fun `a misheard croak and the frog's own name still wake the secret`() {
        for (heard in listOf("ка", "Ква-ква", "кова", "Лягушка", "жабка"))
            assertEquals(heard, "\uD83D\uDC38", FrogVoice.egg(heard))
        assertEquals(null, FrogVoice.egg("лягушка сидит"))
        assertEquals(null, FrogVoice.egg("как"))
    }
}
