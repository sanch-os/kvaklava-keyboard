// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import helium314.keyboard.latin.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil

/** What the small moving picture of a step shows being pressed. */
enum class SceneKey { FROG_TAP, FROG_HOLD, SWIPE_FROGS, SWIPE_SIDE, WIDGETS, MODEL }

/**
 * One screen of the tutorial. The picture plays the step by itself: a finger presses [key], [say] is spoken,
 * and the field goes from [before] to [after]. The words under it only name what was just seen.
 */
data class TutorialStep(
    @StringRes val title: Int,
    @StringRes val text: Int,
    val accent: Color,
    val key: SceneKey,
    @StringRes val say: Int? = null,
    @StringRes val before: Int? = null,
    @StringRes val after: Int? = null,
)

/**
 * The lessons of 0.4 (2026-12-20): the three frogs and the four swipes on the frog key. The model lesson is only
 * for those with their own key: with Ква+ and Dictation there is no model to pick.
 */
fun lessonsFor(ownKey: Boolean): List<TutorialStep> = listOfNotNull(
    TutorialStep(R.string.ai_tutorial_1_title, R.string.ai_tutorial_1_text, Color(0xFF43A047), SceneKey.FROG_TAP,
        say = R.string.ai_tutorial_demo_say_1, after = R.string.ai_tutorial_demo_text_1),
    TutorialStep(R.string.ai_tutorial_2_title, R.string.ai_tutorial_2_text, Color(0xFF1E88E5), SceneKey.FROG_TAP,
        say = R.string.ai_tutorial_demo_say_2, before = R.string.ai_tutorial_demo_text_1, after = R.string.ai_tutorial_demo_text_2),
    TutorialStep(R.string.ai_tutorial_hold_title, R.string.ai_tutorial_hold_text, Color(0xFFFB8C00), SceneKey.FROG_HOLD,
        say = R.string.ai_tutorial_demo_say_hold, after = R.string.ai_tutorial_demo_say_hold),
    TutorialStep(R.string.ai_tutorial_frogs_title, R.string.ai_tutorial_frogs_text, Color(0xFF00897B), SceneKey.SWIPE_FROGS),
    TutorialStep(R.string.ai_tutorial_side_title, R.string.ai_tutorial_side_text, Color(0xFF5E35B1), SceneKey.SWIPE_SIDE),
    TutorialStep(R.string.ai_tutorial_widgets_title, R.string.ai_tutorial_widgets_text, Color(0xFFD81B60), SceneKey.WIDGETS),
    if (ownKey) TutorialStep(R.string.ai_tutorial_4_title, R.string.ai_tutorial_4_text, Color(0xFF8E24AA), SceneKey.MODEL) else null,
)

/** When, within one loop of the picture (0..1), the finger is down, the user speaks and the text is written. */
internal class Beat(val press: ClosedFloatingPointRange<Float>, val speak: ClosedFloatingPointRange<Float>,
                    val write: ClosedFloatingPointRange<Float>)

private val NEVER = 2f..3f

internal fun beatOf(key: SceneKey): Beat = when (key) {
    SceneKey.FROG_TAP -> Beat(press = 0.05f..0.12f, speak = 0.14f..0.50f, write = 0.56f..0.82f)
    SceneKey.FROG_HOLD -> Beat(press = 0.05f..0.80f, speak = 0.10f..0.78f, write = 0.14f..0.78f)
    // the swipes and the model chip repeat several times a loop: their ranges are within one turn
    SceneKey.SWIPE_FROGS -> Beat(press = 0.30f..0.62f, speak = NEVER, write = NEVER)
    SceneKey.SWIPE_SIDE -> Beat(press = 0.30f..0.62f, speak = NEVER, write = NEVER)
    SceneKey.WIDGETS -> Beat(press = 0.10f..0.18f, speak = NEVER, write = NEVER)
    SceneKey.MODEL -> Beat(press = 0.26f..0.33f, speak = NEVER, write = NEVER)
}

/** Where the frog key is in each of the four turns of the sideways lesson: before and after its swipe. */
internal val SIDE_TURNS = listOf(
    FrogSpot.FROG to FrogSpot.SETTINGS, FrogSpot.SETTINGS to FrogSpot.FROG,
    FrogSpot.FROG to FrogSpot.WIDGETS, FrogSpot.WIDGETS to FrogSpot.FROG,
)

/** Which way the finger goes in a sideways turn: -1 left, 1 right. */
internal fun sideWay(turn: Pair<FrogSpot, FrogSpot>): Int = if (turn.second.ordinal > turn.first.ordinal) 1 else -1

/** How far [t] is through [range]: 0 before it, 1 after it. */
internal fun progress(t: Float, range: ClosedFloatingPointRange<Float>): Float =
    ((t - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)

/** The field's text at this moment: [before] until writing starts, then [after] letter by letter. */
internal fun demoText(before: String, after: String, written: Float): String =
    if (written <= 0f || after.isEmpty()) before else after.take(ceil(written * after.length).toInt())

/** The basics, one thing per screen: a moving picture shows it, a few large words name it. */
@Composable
fun TutorialDialog(welcome: Boolean = false, onDone: () -> Unit) {
    var started by remember { androidx.compose.runtime.mutableStateOf(!welcome) }
    var page by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val skin = FrogSkin.of(context)
    val lessons = remember { lessonsFor(ownKey = Frog.OWN_KEY in frogsOn(context)) }
    val accent by animateColorAsState(lessons[page].accent, tween(500), label = "accent")
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            androidx.compose.animation.Crossfade(started, animationSpec = tween(450), label = "welcome") { go ->
            if (!go) Welcome(skin) { started = true } else Column(
                Modifier.fillMaxSize()
                    .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.14f), Color.Transparent)))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDone) { Text(stringResource(R.string.ai_tutorial_skip), fontSize = 16.sp, color = accent) }
                }
                AnimatedContent(
                    targetState = page,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        val way = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(380)) { it * way / 2 } + fadeIn(tween(380))) togetherWith
                            (slideOutHorizontally(tween(260)) { -it * way / 2 } + fadeOut(tween(200)))
                    },
                    label = "page",
                ) { shown ->
                    val step = lessons[shown]
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Scene(step, skin)
                        Spacer(Modifier.height(22.dp))
                        Text(stringResource(step.title), fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(step.text), fontSize = 19.sp, lineHeight = 28.sp, textAlign = TextAlign.Center)
                    }
                }
                Dots(lessons.size, page, accent) { page = it }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { page-- }, enabled = page > 0) {
                        Text(stringResource(R.string.ai_tutorial_back), fontSize = 17.sp)
                    }
                    Button(
                        onClick = { if (page == lessons.lastIndex) onDone() else page++ },
                        colors = ButtonDefaults.buttonColors(containerColor = FROG_DARK, contentColor = Color.White),
                    ) {
                        Text(
                            stringResource(if (page == lessons.lastIndex) R.string.ai_tutorial_done else R.string.ai_tutorial_next),
                            fontSize = 18.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            }
        }
    }
}

/** The very first screen: the frog drops in, says who it is and offers to show how it works. */
@Composable
private fun Welcome(skin: FrogSkin, onStart: () -> Unit) {
    val drop = remember { androidx.compose.animation.core.Animatable(0f) }
    var stage by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        launch { drop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessLow)) }
        repeat(3) {
            delay(500)
            stage = it + 1
        }
    }
    val t by rememberInfiniteTransition(label = "welcome")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "t")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(FROG_GREEN.copy(alpha = 0.38f), FROG_GREEN.copy(alpha = 0.06f))))) {
        Bubbles(FROG_GREEN) { t }
        Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Image(painterResource(if ((t * 12).toInt() % 4 == 0) skin.open else skin.happy), contentDescription = null,
                modifier = Modifier.size(176.dp).graphicsLayer {
                    val bob = kotlin.math.sin(t * 2 * Math.PI).toFloat() * 7.dp.toPx()
                    translationY = (drop.value - 1f) * 420.dp.toPx() + bob
                    scaleX = 0.5f + 0.5f * drop.value
                    scaleY = scaleX
                })
            Spacer(Modifier.height(26.dp))
            Rise(stage >= 1) {
                Text(stringResource(R.string.ai_welcome_title), fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(14.dp))
            Rise(stage >= 2) {
                Text(stringResource(R.string.ai_welcome_text), fontSize = 20.sp, lineHeight = 29.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(30.dp))
            Rise(stage >= 3) {
                Button(onClick = onStart, colors = ButtonDefaults.buttonColors(containerColor = FROG_DARK, contentColor = Color.White)) {
                    Text(stringResource(R.string.ai_welcome_start), fontSize = 20.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                }
            }
        }
    }
}

/** Drifts up into place; keeps its room while hidden, so nothing above it jumps. */
@Composable
private fun Rise(visible: Boolean, content: @Composable () -> Unit) {
    val shown by animateFloatAsState(if (visible) 1f else 0f, tween(450), label = "rise")
    Box(Modifier.graphicsLayer { alpha = shown; translationY = (1f - shown) * 26.dp.toPx() }) { content() }
}

/** Where we are: the current step is a long pill, the others are dots; a dot is also a way to jump. */
@Composable
private fun Dots(count: Int, page: Int, accent: Color, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        (0 until count).forEach { index ->
            val width by animateDpAsState(if (index == page) 28.dp else 9.dp, spring(dampingRatio = 0.6f), label = "dot")
            val color by animateColorAsState(
                if (index == page) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f), label = "dotColor")
            Box(Modifier.height(9.dp).width(width).clip(CircleShape).background(color).clickable { onPick(index) })
        }
    }
}

/** The moving picture: it loops by itself and needs no touch. */
@Composable
private fun Scene(step: TutorialStep, skin: FrogSkin) {
    val t by rememberInfiniteTransition(label = "scene")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(LOOP_MS, easing = LinearEasing)), label = "t")
    val beat = beatOf(step.key)
    val accent = step.accent
    Box(
        Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.10f)))),
    ) {
        Bubbles(accent) { t }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly) {
            if (step.say != null) Spoken(stringResource(step.say), accent, speaking = t in beat.speak)
            if (step.before != null || step.after != null) {
                val before = step.before?.let { stringResource(it) }.orEmpty()
                val after = step.after?.let { stringResource(it) }.orEmpty()
                DemoField(demoText(before, after, progress(t, beat.write)), caret = (t * 12).toInt() % 2 == 0)
            }
            when (step.key) {
                SceneKey.FROG_TAP, SceneKey.FROG_HOLD -> FrogRow(step.key, beat, t, accent, skin)
                SceneKey.SWIPE_FROGS -> FrogsRow(t, accent, skin)
                SceneKey.SWIPE_SIDE -> SideRow(t, accent, skin)
                SceneKey.WIDGETS -> WidgetsRow(beat, t, accent)
                SceneKey.MODEL -> ModelRow(t, accent)
            }
        }
    }
}

/** Soft circles that float up behind the picture. */
@Composable
private fun Bubbles(accent: Color, time: () -> Float) = Canvas(Modifier.fillMaxSize()) {
    val t = time()
    for (i in 0 until 7) {
        val phase = (t + i * 0.143f) % 1f
        drawCircle(
            accent.copy(alpha = 0.20f * (1f - phase)),
            radius = (7 + i % 3 * 5).dp.toPx(),
            center = Offset(size.width * (0.08f + 0.14f * i), size.height * (1.05f - 1.1f * phase)),
        )
    }
}

/** What the user says, as a speech bubble that pops up while they talk. */
@Composable
private fun Spoken(words: String, accent: Color, speaking: Boolean) {
    val shown by animateFloatAsState(if (speaking) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "spoken")
    Box(Modifier.height(42.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp),
            color = accent,
            modifier = Modifier.graphicsLayer { alpha = shown.coerceIn(0f, 1f); scaleX = 0.6f + 0.4f * shown; scaleY = scaleX },
        ) {
            Text("«$words»", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = Color.White, fontSize = 16.sp,
                fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun DemoField(text: String, caret: Boolean) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, fontSize = 18.sp, maxLines = 1)
            Box(Modifier.padding(start = 2.dp).width(2.dp).height(22.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (caret) 0.8f else 0f)))
        }
    }
}

/** The strip above the keys with the frog on the right; a finger taps or holds it. */
@Composable
private fun FrogRow(key: SceneKey, beat: Beat, t: Float, accent: Color, skin: FrogSkin) {
    val pressed = t in beat.press
    // after a tap the frog listens until the words are written; while held it listens as long as the finger is down
    val listening = if (key == SceneKey.FROG_HOLD) pressed else t > beat.press.endInclusive && t < beat.write.start
    val face = when {
        listening -> if ((t * 14).toInt() % 2 == 0) skin.open else skin.closed
        t >= beat.write.endInclusive -> skin.happy
        else -> skin.closed
    }
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(4) {
                Box(Modifier.padding(end = 8.dp).size(30.dp, 34.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)))
            }
            Spacer(Modifier.weight(1f))
            Target(pressed, near = near(t, beat)) {
                if (listening) Rings(accent) { t }
                if (key == SceneKey.FROG_HOLD && pressed) HoldArc(accent, progress(t, beat.press))
                val bounce by animateFloatAsState(if (pressed) 0.86f else 1f, spring(dampingRatio = 0.4f), label = "frog")
                Image(painterResource(face), contentDescription = null,
                    modifier = Modifier.size(44.dp).graphicsLayer { scaleX = bounce; scaleY = bounce })
            }
        }
    }
}

/** The model chip: every tap rolls in the next name. */
@Composable
private fun ModelRow(t: Float, accent: Color) {
    val names = listOf(R.string.ai_tutorial_demo_model_1, R.string.ai_tutorial_demo_model_2, R.string.ai_tutorial_demo_model_3)
    val third = t * 3 % 1f
    val beat = beatOf(SceneKey.MODEL)
    val index = ((t * 3).toInt() + if (third > beat.press.endInclusive) 1 else 0) % names.size
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Target(pressed = third in beat.press, near = near(third, beat)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp,
                border = androidx.compose.foundation.BorderStroke(2.dp, accent)) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("⇄", fontSize = 20.sp, color = accent)
                    Spacer(Modifier.width(10.dp))
                    AnimatedContent(index, transitionSpec = {
                        (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                    }, label = "model") {
                        // as on the real screen: what the model is for, and its own name underneath
                        Column {
                            Text(stringResource(names[it]), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            Text(DEMO_MODEL_IDS[it], fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** The strip as it is now: an empty plate with the frog key alone at its end. [key] is what stands there. */
@Composable
private fun LoneKeyStrip(key: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp, 34.dp).clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)))
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) { key() }
        }
    }
}

/** The frog's face with the round sign of [frog] in its corner, as on the strip. */
@Composable
private fun BadgedFrog(frog: Frog, skin: FrogSkin) {
    Box(Modifier.size(48.dp)) {
        Image(painterResource(skin.closed), contentDescription = null, modifier = Modifier.size(44.dp))
        Box(Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(Color(FrogBadge.colorOf(frog)))
            .border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Image(painterResource(FrogBadge.iconOf(frog)), contentDescription = null, modifier = Modifier.size(13.dp),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White))
        }
    }
}

/** Up and down: three swipes a loop, and the sign in the frog's corner goes through the three frogs. */
@Composable
private fun FrogsRow(t: Float, accent: Color, skin: FrogSkin) {
    val frogs = Frog.entries
    val third = t * 3 % 1f
    val beat = beatOf(SceneKey.SWIPE_FROGS)
    val index = ((t * 3).toInt() + if (third > beat.press.endInclusive) 1 else 0) % frogs.size
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LoneKeyStrip {
            AnimatedContent(index, transitionSpec = {
                (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
            }, label = "frog") { BadgedFrog(frogs[it], skin) }
            Swipe(progress(third, beat.press), near = near(third, beat), dx = 0f, dy = -1f)
        }
        Spacer(Modifier.height(10.dp))
        NamePill(stringResource(FrogBadge.name(frogs[index])), accent)
    }
}

/** Sideways: left the key becomes the gear, back is the frog, right the plus, back the frog again. */
@Composable
private fun SideRow(t: Float, accent: Color, skin: FrogSkin) {
    val quarter = t * 4 % 1f
    val beat = beatOf(SceneKey.SWIPE_SIDE)
    val turn = SIDE_TURNS[(t * 4).toInt() % SIDE_TURNS.size]
    val spot = if (quarter > beat.press.endInclusive) turn.second else turn.first
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LoneKeyStrip {
            AnimatedContent(spot, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "spot") {
                when (it) {
                    FrogSpot.FROG -> Image(painterResource(skin.closed), contentDescription = null, modifier = Modifier.size(44.dp))
                    FrogSpot.SETTINGS -> SpotIcon(R.drawable.sym_keyboard_settings_rounded)
                    FrogSpot.WIDGETS -> SpotIcon(R.drawable.ic_plus)
                }
            }
            Swipe(progress(quarter, beat.press), near = near(quarter, beat), dx = sideWay(turn).toFloat(), dy = 0f)
        }
        Spacer(Modifier.height(10.dp))
        NamePill(when (spot) {
            FrogSpot.SETTINGS -> stringResource(R.string.settings)
            FrogSpot.WIDGETS -> stringResource(R.string.widgets)
            FrogSpot.FROG -> stringResource(R.string.ai_tutorial_frog_name)
        }, accent)
    }
}

@Composable
private fun SpotIcon(icon: Int) = Image(painterResource(icon), contentDescription = null, modifier = Modifier.size(36.dp),
    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onSurface))

/** The plus is tapped, and the row of widgets slides in under the strip. */
@Composable
private fun WidgetsRow(beat: Beat, t: Float, accent: Color) {
    val open = t > beat.press.endInclusive && t < 0.92f
    // two fit side by side in every language; the words under the picture name the others
    val names = listOf(R.string.ai_tutorial_demo_widget_1, R.string.ai_tutorial_demo_widget_2)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LoneKeyStrip {
            Target(pressed = t in beat.press, near = near(t, beat)) {
                val scale by animateFloatAsState(if (t in beat.press) 0.86f else 1f, spring(dampingRatio = 0.4f), label = "plus")
                Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) { SpotIcon(R.drawable.ic_plus) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            names.forEachIndexed { i, name ->
                // one after another, as the real menu fills
                val shown by animateFloatAsState(if (open) 1f else 0f, tween(300, delayMillis = if (open) i * 120 else 0), label = "chip")
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp,
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, accent),
                    modifier = Modifier.graphicsLayer { alpha = shown; translationY = (1f - shown) * 18.dp.toPx() }) {
                    Text(stringResource(name), Modifier.padding(horizontal = 12.dp, vertical = 8.dp), fontSize = 16.sp, maxLines = 1)
                }
            }
        }
    }
}

/** The name of what the key is now, as the short note the keyboard shows after a swipe. */
@Composable
private fun NamePill(name: String, accent: Color) {
    AnimatedContent(name, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, label = "name") {
        Surface(shape = CircleShape, color = accent) {
            Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Color.White, fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** A finger sliding over the key: it lands, moves [dx], [dy] (in key widths) while [share] goes 0..1, and lifts. */
@Composable
private fun Swipe(share: Float, near: Boolean, dx: Float, dy: Float) {
    val alpha by animateFloatAsState(if (near) 1f else 0f, tween(200), label = "swipeAlpha")
    val ink = MaterialTheme.colorScheme.onSurface
    Box(Modifier.offset(x = 10.dp, y = 12.dp).size(36.dp).graphicsLayer {
        this.alpha = alpha
        // starts a little to the other side, so the path crosses the key
        translationX = (share - 0.3f) * dx * 52.dp.toPx()
        translationY = (share - 0.3f) * dy * 40.dp.toPx()
    }.background(ink.copy(alpha = 0.22f), CircleShape).border(2.dp, ink.copy(alpha = 0.65f), CircleShape))
}

/** The finger is shown a moment before it lands and a moment after it lifts. */
private fun near(t: Float, beat: Beat): Boolean = t > beat.press.start - 0.07f && t < beat.press.endInclusive + 0.04f

/** Something a finger presses: the finger comes, pushes and leaves on top of [content]. */
@Composable
private fun Target(pressed: Boolean, near: Boolean, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (near) 1f else 0f, tween(220), label = "fingerAlpha")
    val size by animateFloatAsState(if (pressed) 0.75f else 1.25f, spring(dampingRatio = 0.5f), label = "fingerSize")
    val ink = MaterialTheme.colorScheme.onSurface
    Box(contentAlignment = Alignment.Center) {
        content()
        Box(Modifier.offset(x = 12.dp, y = 14.dp).size(38.dp)
            .graphicsLayer { this.alpha = alpha; scaleX = size; scaleY = size }
            .background(ink.copy(alpha = 0.22f), CircleShape).border(2.dp, ink.copy(alpha = 0.65f), CircleShape))
    }
}

/** Rings that spread from the frog while it listens, as on the real recording screen. */
@Composable
private fun Rings(accent: Color, time: () -> Float) = Canvas(Modifier.size(44.dp)) {
    val t = time() * 5f
    for (i in 0 until 3) {
        val phase = (t + i / 3f) % 1f
        drawCircle(accent.copy(alpha = 0.7f * (1f - phase)), radius = size.minDimension * (0.55f + 0.6f * phase),
            style = Stroke(2.dp.toPx()))
    }
}

/** A circle that closes around the frog while the finger stays down: "keep holding". */
@Composable
private fun HoldArc(accent: Color, share: Float) = Canvas(Modifier.size(58.dp)) {
    drawArc(accent, startAngle = -90f, sweepAngle = 360f * share, useCenter = false,
        size = Size(size.width, size.height), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
}

private const val LOOP_MS = 5600
private val DEMO_MODEL_IDS = listOf("quick-mini", "smart-pro", "light-lite") // made up: real names go out of date
private val FROG_GREEN = Color(0xFF43A047)
/** buttons with white words: the frog's own green gives them only 3.3:1, this one 5.1:1 (R.color.ai_frog_dark) */
private val FROG_DARK = Color(0xFF2E7D32)
