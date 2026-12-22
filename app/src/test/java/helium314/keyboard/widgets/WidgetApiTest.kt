// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import helium314.keyboard.ai.AiException
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** One description of what a widget can do: the bridge, the frog's rules, the guide for people and the file check agree. */
class WidgetApiTest {
    private val script = KeyboardWidget.withHelpers("")
    private val plain = FieldKind(password = false, incognito = false)
    private val password = FieldKind(password = true, incognito = false)

    private fun name(call: WidgetApi.Call) = call.helper ?: "KvaKlava.${call.name}"

    // ---- the calls ----

    @Test fun `the list of calls is the bridge's`() {
        val real = Class.forName("helium314.keyboard.widgets.WidgetBridge").declaredMethods
            .filter { it.isAnnotationPresent(android.webkit.JavascriptInterface::class.java) }.map { it.name }.toSet()
        assertEquals(real, WidgetApi.names)
    }

    @Test fun `no call is listed twice`() = assertEquals(WidgetApi.calls.size, WidgetApi.names.size)

    @Test fun `every helper on the list is defined for the page, and the page gets no other`() = assertEquals(
        WidgetApi.calls.mapNotNull { it.helper }.toSet(),
        Regex("window\\.(kva\\w+)=").findAll(script).map { it.groupValues[1] }.toSet())

    @Test fun `the file check knows the same calls`() = assertEquals(WidgetApi.names, WidgetCheck.BRIDGE)

    // ---- the two texts ----

    @Test fun `the frog's rules are the description`() = assertEquals(WidgetApi.forModel, WidgetMaker.system)

    @Test fun `the frog's model and people are told of every call`() {
        for (call in WidgetApi.calls) {
            assertTrue(name(call) in WidgetApi.forModel, "the model is not told of ${name(call)}")
            assertTrue(name(call) in WidgetApi.forPeople, "people are not told of ${name(call)}")
        }
    }

    @Test fun `both are told every word of kvaklava needs that can be given`() {
        for (permission in WidgetPermission.entries.filter { it.available }) {
            val word = Regex("\\b${permission.word}\\b")
            assertTrue(word.containsMatchIn(WidgetApi.forModel) && word.containsMatchIn(WidgetApi.forPeople), permission.word)
        }
    }

    @Test fun `both are told the same error words`() {
        for ((helper, errors) in WidgetApi.errors) for (word in errors.told) {
            assertTrue("\"$word\"" in WidgetApi.forModel, "the model is not told \"$word\" of $helper")
            assertTrue("`$word`" in WidgetApi.forPeople, "people are not told \"$word\" of $helper")
        }
    }

    @Test fun `both are told every place a widget can take`() {
        for (place in KeyboardWidget.Place.entries.map { it.name.lowercase() }) {
            assertTrue("content=\"$place\"" in WidgetApi.forModel, "the model is not told of the place $place")
            assertTrue("`$place`" in WidgetApi.forPeople, "people are not told of the place $place")
        }
    }

    @Test fun `both carry the limits in force`() {
        assertTrue("At most ${WidgetRules.FETCHES_PER_MINUTE} reads a minute" in WidgetApi.forModel)
        assertTrue("At most ${WidgetRules.ASKS_PER_MINUTE} a minute and ${WidgetRules.ASKS_PER_DAY} a day" in WidgetApi.forModel)
        assertTrue("Не больше ${WidgetRules.FETCHES_PER_MINUTE} чтений в минуту" in WidgetApi.forPeople)
        assertTrue("Не больше ${WidgetRules.ASKS_PER_MINUTE} в минуту и ${WidgetRules.ASKS_PER_DAY} в день" in WidgetApi.forPeople)
        assertTrue("after ${WidgetRules.UNDO_OFFER_MS / 1000} seconds" in WidgetApi.forModel.replace(Regex("\\s+"), " "))
        assertTrue("через ${WidgetRules.UNDO_OFFER_MS / 1000} секунд" in WidgetApi.forPeople)
    }

    @Test fun `how to refuse and how to ask are for the model only`() {
        assertTrue("CANNOT:" in WidgetApi.forModel && "ASK:" in WidgetApi.forModel)
        assertTrue("CANNOT:" !in WidgetApi.forPeople && "ASK:" !in WidgetApi.forPeople)
    }

    @Test fun `people get a numbered list with no gaps`() {
        val numbers = Regex("(?m)^(\\d+)\\. ").findAll(WidgetApi.forPeople).map { it.groupValues[1].toInt() }.toList()
        assertEquals((1..WidgetApi.sections.count { it.people != null }).toList(), numbers)
    }

    // ---- the error words ----

    private val known = WidgetApi.errors.values.flatMap { it.told + it.quiet }.toSet()

    @Test fun `every refusal the rules can give is on record`() {
        val bools = listOf(true, false)
        val given = buildSet {
            for (allowed in bools) for (length in listOf(0, 5, WidgetRules.MAX_PROMPT + 1)) for (since in listOf(0L, WidgetRules.ACT_WINDOW_MS + 1))
                WidgetRules.askRefusal(allowed, length, since)?.let(::add)
            for (error in listOf(AiException.NoApiKey(), AiException.Network(java.io.IOException()), AiException.Timeout(), AiException.Unauthorized(),
                AiException.RateLimited(), AiException.Server(500, ""), AiException.BadResponse(""), AiException.Unexpected(IllegalStateException())))
                add(WidgetRules.askError(error))
            for (permission in listOf(WidgetPermission.TEXT, WidgetPermission.CLIPBOARD)) for (allowed in bools) for (field in listOf(plain, password))
                for (since in listOf(0L, WidgetRules.TAP_WINDOW_MS + 1)) WidgetRules.readRefusal(permission, allowed, field, since)?.let(::add)
            for (read in bools) for (since in listOf(0L, WidgetRules.ACT_WINDOW_MS + 1)) WidgetRules.replaceRefusal(read, since)?.let(::add)
            for (allowed in bools) for (canSend in bools) for (since in listOf(0L, WidgetRules.TAP_WINDOW_MS + 1))
                WidgetRules.sendRefusal(allowed, canSend, since)?.let(::add)
        }
        assertTrue(given.size >= 15, given.toString())
        assertEquals(emptySet(), given - known)
    }

    @Test fun `every refusal written in the parts is on record`() {
        val shapes = listOf(
            Regex("refuse\\(\"([a-z ]+)\"\\)"), Regex("\"\", \"([a-z ]+)\"\\)"), Regex("(?:->|else|\\)) \"([a-z ]+)\""), Regex("error = \"([a-z ]+)\""))
        val written = listOf("WidgetText", "WidgetVoice", "WidgetNet").flatMap { part ->
            val source = File("src/main/java/helium314/keyboard/widgets/$part.kt").readText()
            shapes.flatMap { shape -> shape.findAll(source).map { it.groupValues[1] } }
        }.toSet()
        assertTrue(written.size >= 15, written.toString())
        assertEquals(emptySet(), written - known)
    }

    // ---- the guide ----

    @Test fun `the guide carries the rules as the code has them`() {
        val guide = File("../docs/widgets/KAK-SDELAT-VIDZHET.md").readText()
        val rules = guide.substringAfter(WidgetApi.GUIDE_START, "").substringBefore(WidgetApi.GUIDE_END).trim()
        if (rules != WidgetApi.forPeople.trim()) {
            val out = File("build/widget-guide-rules.md").apply { parentFile.mkdirs(); writeText(WidgetApi.forPeople.trim() + "\n") }
            assertEquals(WidgetApi.forPeople.trim(), rules, "the rules in docs/widgets/KAK-SDELAT-VIDZHET.md are not the ones in WidgetApi.kt; the right text is in ${out.path}")
        }
    }

    @Test fun `both are told the tags a file says about itself with`() {
        for (tag in listOf("kvaklava:about", "kvaklava:version", "kvaklava:author")) {
            assertTrue(tag in WidgetApi.forModel, "the model is not told of $tag")
            assertTrue(tag in WidgetApi.forPeople, "people are not told of $tag")
        }
    }

    @Test fun `both texts say how a widget plays a sound`() {
        assertTrue("AudioContext" in WidgetApi.forModel && "data:audio/wav" in WidgetApi.forModel)
        assertTrue("AudioContext" in WidgetApi.forPeople && "Звук" in WidgetApi.forPeople)
    }
}
