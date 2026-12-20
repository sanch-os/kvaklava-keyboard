// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R

private val FREE = Color(0xFF43A047)
private val EARNED = Color(0xFFF5A524)
private val EMPTY = Color(0xFFE5484D)

/**
 * The demo allowance, drawn: one bar where the green part is today's free requests and the orange part is
 * what the ads gave. See [Quota] for why this is a demo.
 */
@Composable
fun QuotaCard(quota: Quota, onAd: () -> Unit, onReset: () -> Unit) {
    var adShown by remember { mutableStateOf(false) }
    val left by animateIntAsState(quota.left, tween(500), label = "left")
    val whole = (Quota.DAILY + quota.bonus).coerceAtLeast(1).toFloat()
    val free by animateFloatAsState(quota.freeLeft / whole, tween(500), label = "free")
    val earned by animateFloatAsState(quota.bonus / whole, tween(500), label = "earned")
    val tone by animateColorAsState(
        when {
            quota.left == 0 -> EMPTY
            quota.left <= Quota.LOW -> EARNED
            else -> MaterialTheme.colorScheme.onSurface
        }, tween(300), label = "tone")
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.ai_quota_left, left), color = tone,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.ai_quota_demo), style = MaterialTheme.typography.labelMedium,
                    color = Color.Black,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(EARNED).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)) {
                if (free > 0.001f) Box(Modifier.fillMaxHeight().weight(free).background(FREE))
                if (earned > 0.001f) Box(Modifier.fillMaxHeight().weight(earned).background(EARNED))
                val rest = 1f - free - earned
                if (rest > 0.001f) Box(Modifier.fillMaxHeight().weight(rest))
            }
            Text(
                stringResource(R.string.ai_quota_parts, quota.freeLeft, Quota.DAILY, quota.bonus),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = { adShown = true; onAd() },
                colors = ButtonDefaults.buttonColors(containerColor = FREE, contentColor = Color.White),
            ) { Text(stringResource(R.string.ai_quota_ad, Quota.PER_AD)) }
            if (adShown) Text(stringResource(R.string.ai_quota_ad_done, Quota.PER_AD), style = MaterialTheme.typography.bodyMedium, color = EARNED)
            Text(stringResource(R.string.ai_quota_note), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { adShown = false; onReset() }) { Text(stringResource(R.string.ai_quota_reset)) }
        }
    }
}
