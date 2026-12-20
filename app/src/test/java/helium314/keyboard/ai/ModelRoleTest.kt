// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelRoleTest {
    private val three = mapOf(ModelRole.FAST to "mini", ModelRole.SMART to "pro", ModelRole.CHEAP to "lite")

    @Test fun `three roles go round in their order`() {
        val choices = modelChoices(three, "mini", listOf("old"))
        assertEquals(listOf("mini", "pro", "lite"), choices.map { it.model })
        assertEquals(ModelRole.SMART, nextChoice(choices, "mini")?.role)
        assertEquals(ModelRole.FAST, nextChoice(choices, "lite")?.role)
    }

    @Test fun `with roles filled the old list stays out`() =
        assertEquals(3, modelChoices(three, "pro", listOf("old-1", "old-2")).size)

    @Test fun `a model typed by hand keeps its place in the round`() {
        val choices = modelChoices(three, "typed", emptyList())
        assertEquals(ModelChoice(null, "typed"), choiceOf(choices, "typed"))
        assertEquals("mini", nextChoice(choices, "typed")?.model)
    }

    @Test fun `one role is joined by the models picked lately`() {
        val choices = modelChoices(mapOf(ModelRole.FAST to "mini"), "mini", listOf("mini", "other"))
        assertEquals(listOf(ModelChoice(ModelRole.FAST, "mini"), ModelChoice(null, "other")), choices)
    }

    @Test fun `no roles is the old round of recent models`() =
        assertEquals("b", nextChoice(modelChoices(emptyMap(), "a", listOf("a", "b")), "a")?.model)

    @Test fun `a single model has nowhere to go`() =
        assertNull(nextChoice(modelChoices(mapOf(ModelRole.FAST to "mini"), "mini", emptyList()), "mini"))

    @Test fun `one model in two roles is one stop`() =
        assertEquals(2, modelChoices(mapOf(ModelRole.FAST to "mini", ModelRole.CHEAP to "mini", ModelRole.SMART to "pro"), "mini", emptyList()).size)

    @Test fun `blank roles do not count`() =
        assertEquals(listOf(ModelChoice(null, "a")), modelChoices(mapOf(ModelRole.SMART to "  "), "a", emptyList()))
}
