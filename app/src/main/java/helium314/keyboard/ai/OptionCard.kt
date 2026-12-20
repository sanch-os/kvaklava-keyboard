// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What a badge says about an option at a glance. */
enum class BadgeKind { GOOD, PLAIN, CAUTION }

data class Badge(val text: String, val kind: BadgeKind = BadgeKind.PLAIN)

private val FROG = Color(0xFF43A047)
private val CAUTION = Color(0xFFE08A00)

/**
 * One choice among several, as a card: a title, one line of explanation and a few badges that say what choosing it
 * costs ("needs a key", "no download", "recommended"). The template for every "pick one of these" setting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OptionCard(
    title: String, summary: String, badges: List<Badge>, selected: Boolean,
    @androidx.annotation.DrawableRes picture: Int? = null,
    /** false for a card that reports a state instead of offering a choice: no radio button, [selected] means "on" */
    choice: Boolean = true, onClick: () -> Unit,
) {
    // the chosen card lights up and settles with a small bounce instead of switching in one frame
    val border by animateColorAsState(if (selected) FROG else Color.Transparent, tween(250), label = "border")
    val scale by animateFloatAsState(
        if (selected) 1f else 0.98f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow), label = "scale")
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(2.dp, border),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .animateContentSize()
            .then(if (choice) Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                else Modifier.clickable(onClick = onClick)),
    ) {
        Row(Modifier.padding(start = if (choice) 6.dp else 18.dp, end = 16.dp, top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.Top) {
            if (choice) RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                if (summary.isNotEmpty()) Text(summary, fontSize = 15.sp, lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f))
                if (badges.isNotEmpty()) FlowRow(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    badges.forEach { badge ->
                        val tint = when (badge.kind) {
                            BadgeKind.GOOD -> FROG
                            BadgeKind.CAUTION -> CAUTION
                            BadgeKind.PLAIN -> MaterialTheme.colorScheme.onSurface
                        }
                        Surface(shape = RoundedCornerShape(10.dp), color = tint.copy(alpha = 0.16f)) {
                            Text(badge.text, Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                color = if (badge.kind == BadgeKind.PLAIN) tint else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            if (picture != null) androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(picture), contentDescription = null,
                modifier = Modifier.padding(start = 8.dp).size(56.dp),
            )
        }
    }
}

/** A block of a settings screen that drifts in when the screen opens, each one a moment after the one above. */
@Composable
fun Appear(order: Int, content: @Composable () -> Unit) {
    val state = androidx.compose.runtime.remember {
        androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true }
    }
    val spec = tween<Float>(380, delayMillis = order * 80)
    androidx.compose.animation.AnimatedVisibility(
        visibleState = state,
        enter = androidx.compose.animation.fadeIn(spec) +
            androidx.compose.animation.slideInVertically(tween(380, delayMillis = order * 80)) { 70 },
    ) { content() }
}

/** A download bar that glides to each new value instead of jumping there. */
@Composable
fun SmoothProgress(share: Float, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(share, tween(400), label = "progress")
    androidx.compose.material3.LinearProgressIndicator(progress = { shown }, modifier = modifier, color = FROG)
}
