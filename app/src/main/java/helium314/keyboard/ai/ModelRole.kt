// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.annotation.StringRes
import helium314.keyboard.latin.R

/**
 * What a model is for, in words a person understands. The user pins a model to a role in the settings;
 * the recording screen then shows "Smart" in large letters and the model's real name in small ones.
 */
enum class ModelRole(@StringRes val title: Int) {
    FAST(R.string.ai_role_fast),
    SMART(R.string.ai_role_smart),
    CHEAP(R.string.ai_role_cheap),
}

/** One stop of the chip on the recording screen: a model, and its role when it has one. */
data class ModelChoice(val role: ModelRole?, val model: String)

/**
 * What the chip goes round. With two or more roles filled it is those roles only, so the list stays short
 * and every stop has a name. With fewer, the models picked lately join in, as before roles existed. The
 * model in use is always among them, or a tap could not tell where it stands.
 */
fun modelChoices(roles: Map<ModelRole, String>, current: String, recent: List<String>): List<ModelChoice> {
    val named = ModelRole.entries
        .mapNotNull { role -> roles[role]?.trim()?.takeIf { it.isNotEmpty() }?.let { ModelChoice(role, it) } }
        .distinctBy { it.model } // one model in two roles is one stop, under its first role
    val known = named.map { it.model }.toSet()
    val others = if (named.size >= 2) listOf(current) else listOf(current) + recent
    return named + others.map { it.trim() }.filter { it.isNotEmpty() && it !in known }.distinct().map { ModelChoice(null, it) }
}

/** The stop after [current], or null when there is nowhere to go. */
fun nextChoice(choices: List<ModelChoice>, current: String): ModelChoice? =
    if (choices.size < 2) null else choices[(choices.indexOfFirst { it.model == current.trim() } + 1) % choices.size]

/** The stop for the model in use. */
fun choiceOf(choices: List<ModelChoice>, current: String): ModelChoice =
    choices.firstOrNull { it.model == current.trim() } ?: ModelChoice(null, current.trim())
