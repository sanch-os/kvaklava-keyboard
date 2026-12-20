// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import helium314.keyboard.latin.R

/**
 * Two ways to see the keyboard as a newcomer does: watch the greeting and the lessons again, which changes
 * nothing, or wipe the app. Wiping is asked about twice, because nothing brings the data back.
 */
@Composable
fun StartOverDialog(onReplay: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var sure by remember { mutableStateOf(false) }
    if (sure) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.ai_reset_confirm_title)) },
            text = { Text(stringResource(R.string.ai_reset_confirm_text)) },
            confirmButton = {
                TextButton(onClick = { wipeApp(context) }) {
                    Text(stringResource(R.string.ai_reset_confirm_yes), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_start_over)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OptionCard(
                    title = stringResource(R.string.ai_replay_title),
                    summary = stringResource(R.string.ai_replay_summary),
                    badges = emptyList(), selected = true, onClick = onReplay,
                )
                OptionCard(
                    title = stringResource(R.string.ai_reset_title),
                    summary = stringResource(R.string.ai_reset_summary),
                    badges = emptyList(), selected = false, onClick = { sure = true },
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** Erases everything the app keeps, as "Clear storage" in the phone's settings does. The system closes the app. */
private fun wipeApp(context: Context) {
    ContextCompat.getSystemService(context, ActivityManager::class.java)?.clearApplicationUserData()
}
