// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R

/**
 * The three roles and the model pinned to each. "Put here" pins the model now in the field; a tap on a
 * filled row takes its model into use; the cross frees the role.
 */
@Composable
fun ModelRoles(
    roles: Map<ModelRole, String>, current: String,
    onPin: (ModelRole) -> Unit, onFree: (ModelRole) -> Unit, onUse: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.ai_roles_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.ai_roles_hint), style = MaterialTheme.typography.bodySmall)
            ModelRole.entries.forEach { role ->
                val model = roles[role].orEmpty()
                val inUse = model.isNotEmpty() && model == current.trim()
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).clickable(enabled = model.isNotEmpty()) { onUse(model) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(role.title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                            color = if (inUse) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text(model.ifEmpty { stringResource(R.string.ai_role_empty) }, style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    }
                    if (current.isNotBlank() && !inUse) TextButton(onClick = { onPin(role) }) { Text(stringResource(R.string.ai_role_pin)) }
                    if (model.isNotEmpty()) Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.ai_role_free, stringResource(role.title)),
                        modifier = Modifier.padding(start = 4.dp).size(28.dp).clickable { onFree(role) },
                    )
                }
            }
        }
    }
}
