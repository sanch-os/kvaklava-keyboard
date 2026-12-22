// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class WidgetAccessTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun widget(name: String, vararg needs: WidgetPermission) =
        KeyboardWidget("$name.html", name, "🧩", KeyboardWidget.Place.FULL, File("$name.html"), needs.toSet())

    @Test fun `a new widget has no answer and is asked`() {
        val w = widget("fresh", WidgetPermission.INTERNET)
        assertNull(WidgetAccess.answer(context, w, WidgetPermission.INTERNET))
        assertEquals(listOf(WidgetPermission.INTERNET), WidgetAccess.unanswered(context, w))
        assertFalse(WidgetAccess.allowed(context, w, WidgetPermission.INTERNET))
    }

    @Test fun `yes allows and is not asked again`() {
        val w = widget("yes", WidgetPermission.INTERNET)
        WidgetAccess.setAnswer(context, w, WidgetPermission.INTERNET, true)
        assertTrue(WidgetAccess.allowed(context, w, WidgetPermission.INTERNET))
        assertEquals(emptyList<WidgetPermission>(), WidgetAccess.unanswered(context, w))
    }

    @Test fun `no is an answer too`() {
        val w = widget("no", WidgetPermission.INTERNET)
        WidgetAccess.setAnswer(context, w, WidgetPermission.INTERNET, false)
        assertFalse(WidgetAccess.allowed(context, w, WidgetPermission.INTERNET))
        assertEquals(emptyList<WidgetPermission>(), WidgetAccess.unanswered(context, w))
    }

    @Test fun `an answer given before the list existed still counts`() {
        val w = widget("old", WidgetPermission.INTERNET)
        context.getSharedPreferences("kvaklava_widget_net", Context.MODE_PRIVATE).edit().putBoolean("u:old.html", true).commit()
        assertEquals(true, WidgetAccess.answer(context, w, WidgetPermission.INTERNET))
        assertEquals(emptyList<WidgetPermission>(), WidgetAccess.unanswered(context, w))
        assertTrue(WidgetAccess.online(context, w))
    }

    @Test fun `what the keyboard cannot give yet is neither asked nor allowed`() {
        val w = widget("early", WidgetPermission.LOCATION)
        assertEquals(emptyList<WidgetPermission>(), WidgetAccess.unanswered(context, w))
        assertEquals(emptyList<WidgetPermission>(), WidgetAccess.asked(w))
        WidgetAccess.setAnswer(context, w, WidgetPermission.LOCATION, true)
        assertFalse(WidgetAccess.allowed(context, w, WidgetPermission.LOCATION))
    }

    @Test fun `what the file does not ask for is never allowed`() {
        val w = widget("quiet")
        WidgetAccess.setAnswer(context, w, WidgetPermission.INTERNET, true)
        assertFalse(WidgetAccess.allowed(context, w, WidgetPermission.INTERNET))
    }

    @Test fun `forgetting a widget takes its answers, old and new, and its memory`() {
        val w = widget("gone", WidgetPermission.INTERNET)
        context.getSharedPreferences("kvaklava_widget_net", Context.MODE_PRIVATE).edit().putBoolean("u:gone.html", true).commit()
        WidgetAccess.setAnswer(context, w, WidgetPermission.INTERNET, true)
        WidgetAccess.save(context, w, "k", "v")
        WidgetAccess.forget(context, w)
        assertNull(WidgetAccess.answer(context, w, WidgetPermission.INTERNET))
        assertEquals("", WidgetAccess.load(context, w, "k"))
    }

    @Test fun `memory is counted and can be emptied`() {
        val w = widget("memo")
        WidgetAccess.save(context, w, "a", "1"); WidgetAccess.save(context, w, "b", "2")
        assertEquals(2, WidgetAccess.memoryCount(context, w))
        WidgetAccess.clearMemory(context, w)
        assertEquals(0, WidgetAccess.memoryCount(context, w))
    }

    @Test fun `the model is paid for thirty times a day and no more`() {
        val w = widget("spender", WidgetPermission.AI)
        repeat(WidgetRules.ASKS_PER_DAY) { assertTrue(WidgetAccess.spendAi(context, w, day = 500)) }
        assertFalse(WidgetAccess.spendAi(context, w, day = 500))
        assertEquals(AiBudget(500, 30, 30), WidgetAccess.aiBudget(context, w, day = 500))
    }

    @Test fun `the next day the model can be asked again`() {
        val w = widget("tomorrow", WidgetPermission.AI)
        repeat(WidgetRules.ASKS_PER_DAY) { WidgetAccess.spendAi(context, w, day = 500) }
        assertTrue(WidgetAccess.spendAi(context, w, day = 501))
        assertEquals(AiBudget(501, 1, 31), WidgetAccess.aiBudget(context, w, day = 501))
    }

    @Test fun `forgetting a widget forgets its count`() {
        val w = widget("counted", WidgetPermission.AI)
        WidgetAccess.spendAi(context, w, day = 500)
        WidgetAccess.forget(context, w)
        assertEquals(AiBudget(500, 0, 0), WidgetAccess.aiBudget(context, w, day = 500))
    }


    // "u:Aa.html" and "u:BB.html" give the same short number: a file from outside could pick its name for that
    @Test fun `two widgets whose names give the same number do not share a memory`() {
        val mine = widget("Aa")
        val other = widget("BB")
        assertEquals(mine.id.hashCode(), other.id.hashCode())
        assertTrue(WidgetAccess.save(context, mine, "phrase", "my address"))
        assertEquals("", WidgetAccess.load(context, other, "phrase"))
        assertEquals("my address", WidgetAccess.load(context, mine, "phrase"))
    }

    @Test fun `what a widget remembered before moves to its own place`() {
        val w = widget("kept")
        val old = context.getSharedPreferences("kvaklava_widget_mem_" + Integer.toHexString(w.id.hashCode()), Context.MODE_PRIVATE)
        old.edit().putString("list", "milk, bread").commit()
        assertEquals("milk, bread", WidgetAccess.load(context, w, "list"))
        assertEquals(1, WidgetAccess.memoryCount(context, w))
        assertTrue(old.all.isEmpty())
        // still there the next time, and cleared with the widget
        assertEquals("milk, bread", WidgetAccess.load(context, w, "list"))
        WidgetAccess.forget(context, w)
        assertEquals("", WidgetAccess.load(context, w, "list"))
    }
}
