// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import kotlin.test.Test
import kotlin.test.assertEquals

class WidgetCheckerTest {
    private fun calls(className: String) = Class.forName(className).declaredMethods
        .filter { it.isAnnotationPresent(android.webkit.JavascriptInterface::class.java) }
        .map { "${it.name}(${it.parameterTypes.joinToString { p -> p.simpleName }}): ${it.returnType.simpleName}" }.toSet()

    // a correct widget must run in the test exactly as it will for the person: a call that is missing here, or
    // takes other arguments, would throw and send a good widget to be "fixed"
    @Test fun `the test run offers the same calls as the keyboard`() =
        assertEquals(calls("helium314.keyboard.widgets.WidgetBridge"), calls("helium314.keyboard.widgets.WidgetChecker\$DryBridge"))

    // the test run must not be able to type, save, open or send anything: it is given only a way to answer a callback
    @Test fun `the test run holds nothing of the keyboard`() {
        val held = Class.forName("helium314.keyboard.widgets.WidgetChecker\$DryBridge").declaredFields
            .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.type.name }
        assertEquals(listOf("kotlin.jvm.functions.Function2"), held)
    }
}
