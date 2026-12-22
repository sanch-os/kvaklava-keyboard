// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import kotlin.math.abs

/**
 * Who the frog works with, picked by the person with a swipe on it. Nothing moves from one to another on its own:
 * a subscription that ran out does not quietly spend the person's key.
 */
enum class Frog { KVA, OWN_KEY, DICTATION }

/** In the order a swipe goes through them. Dictation on the phone needs nothing, so it is always there. */
fun availableFrogs(subscriptionOn: Boolean, ownKey: Boolean): List<Frog> = buildList {
    if (subscriptionOn) add(Frog.KVA)
    if (ownKey) add(Frog.OWN_KEY)
    add(Frog.DICTATION)
}

/** The [saved] frog while it can be used; otherwise the first one that can. */
fun currentFrog(saved: Frog?, available: List<Frog>): Frog =
    saved?.takeIf { it in available } ?: available.first()

/** One [step] (+1 or -1) round [available] from [current]. */
fun nextFrog(current: Frog, available: List<Frog>, step: Int): Frog {
    val at = available.indexOf(current).coerceAtLeast(0)
    return available[Math.floorMod(at + step, available.size)]
}

enum class FrogSwipe { UP, DOWN, LEFT, RIGHT }

/**
 * What the frog key is, picked with a sideways swipe: settings ← frog → widgets' plus. It stays so until the
 * opposite swipe brings the frog back (user, 2026-12-20). Up and down pick the frog only while it is the frog.
 */
enum class FrogSpot { SETTINGS, FROG, WIDGETS }

/** Where a [swipe] takes the key from [current]; null past either end and for up or down. */
fun nextSpot(current: FrogSpot, swipe: FrogSwipe): FrogSpot? {
    val step = when (swipe) {
        FrogSwipe.LEFT -> -1
        FrogSwipe.RIGHT -> 1
        else -> return null
    }
    return FrogSpot.entries.getOrNull(current.ordinal + step)
}

/** A saved place; anything unknown is the frog. */
fun spotOf(saved: String?): FrogSpot = FrogSpot.entries.firstOrNull { it.name == saved } ?: FrogSpot.FROG

/** What the held frog key shows while its run goes on. */
enum class HeldLook { SINGING, THINKING, HAPPY, FAILED }

/** A finger that moved less than [slop] tapped or held; otherwise it swiped the way it went furthest. y grows downwards. */
fun frogSwipe(dx: Float, dy: Float, slop: Float): FrogSwipe? = when {
    dx * dx + dy * dy < slop * slop -> null
    abs(dy) > abs(dx) -> if (dy < 0) FrogSwipe.UP else FrogSwipe.DOWN
    else -> if (dx < 0) FrogSwipe.LEFT else FrogSwipe.RIGHT
}

/** The frogs this phone can use now. */
fun frogsOn(context: Context): List<Frog> =
    availableFrogs(KvaBuild.available && kvaStore(context).state().on, AiPrefs.load(context).hasOwnModel)

/** The frog in use now on this phone: the picked one while it can be used. */
fun pickedFrog(context: Context): Frog = currentFrog(AiPrefs.savedFrog(context), frogsOn(context))
