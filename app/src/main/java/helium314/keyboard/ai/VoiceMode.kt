// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

/** What the speech is for; the controller picks it from the text field, the user never chooses. */
enum class VoiceMode {
    /** Speech becomes new text at the cursor: dictated as is, or written to the spoken request. */
    INPUT,
    /** Speech is an instruction applied to the text already in the field. */
    EDIT,
}
