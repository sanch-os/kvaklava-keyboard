// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AppOffersTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val notes = AppOffers.Offer("org.notes", "org.notes.Give", "Вставить заметку", "Заметки")
    private val other = AppOffers.Offer("org.other", "org.other.Give", "Вставить адрес", "Адреса")

    @Test fun `text from an app is cleaned and cut`() {
        assertNull(AppOffers.cleanText(null))
        assertNull(AppOffers.cleanText("  \n "))
        assertEquals("Купить\nхлеб", AppOffers.cleanText(" Купить\u0000\nхлеб\u001B "))
        assertEquals(2000, AppOffers.cleanText("я".repeat(5000))!!.length)
    }

    @Test fun `allowed and new offers show, refused and the keyboard's own do not`() {
        val own = AppOffers.Offer("app.aiklava.keyboard", "x.Give", "Сама себе", "КваКлава")
        val shown = AppOffers.visible(listOf(notes, other, own), allowed = setOf(notes.key), refused = setOf(), ownPackage = own.packageName)
        assertEquals(listOf(notes to false, other to true), shown)
        assertEquals(listOf(notes to false), AppOffers.visible(listOf(notes, other), setOf(notes.key), setOf(other.key), "app.aiklava.keyboard"))
    }

    @Test fun `the answer is kept per app screen and can be changed`() {
        AppOffers.allow(context, notes.key)
        AppOffers.refuse(context, other.key)
        assertEquals(setOf(notes.key) to setOf(other.key), AppOffers.answers(context))
        AppOffers.allow(context, other.key)
        assertEquals(setOf(notes.key, other.key) to emptySet<String>(), AppOffers.answers(context))
    }
}
