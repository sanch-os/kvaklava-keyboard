// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Keeps the first run one path: the steps that switch the keyboard on come first and greet the user
 * themselves, the lessons follow once those steps are closed and do not greet a second time.
 */
object FirstRun {
    /** the steps that switch the keyboard on are on screen */
    var wizardOpen by mutableStateOf(false)
    /** they were shown since the app started, so the greeting has been said */
    var wizardShown by mutableStateOf(false)
}
