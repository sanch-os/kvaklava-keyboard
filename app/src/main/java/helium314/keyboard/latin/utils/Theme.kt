// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

@Composable
fun Theme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val material3 = Typography()
    // the frog's own green everywhere, as in the lessons: the wallpaper's colours made settings look like another app
    val colorScheme = if (dark) kvaDark else kvaLight
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(
            titleLarge = material3.titleLarge.copy(fontWeight = FontWeight.Bold),
            titleMedium = material3.titleMedium.copy(fontWeight = FontWeight.Bold),
            titleSmall = material3.titleSmall.copy(fontWeight = FontWeight.Bold)
        ),
        //shapes = Shapes(),
        content = content
    )
}

private val kvaLight = lightColorScheme(
    primary = Color(0xFF2E7D32), onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E6C9), onPrimaryContainer = Color(0xFF0B3D12),
    secondary = Color(0xFF4E6350), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD7E8D4), onSecondaryContainer = Color(0xFF0F1F11),
    tertiary = Color(0xFF8E24AA), onTertiary = Color.White,
    background = Color(0xFFFBFDF7), onBackground = Color(0xFF1A1C19),
    surface = Color(0xFFFBFDF7), onSurface = Color(0xFF1A1C19),
    surfaceVariant = Color(0xFFDEE5D9), onSurfaceVariant = Color(0xFF424940),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF3F6EF),
    surfaceContainer = Color(0xFFEEF2EA), surfaceContainerHigh = Color(0xFFE8ECE4),
    surfaceContainerHighest = Color(0xFFE2E7DF),
    outline = Color(0xFF727970), outlineVariant = Color(0xFFC2C9BD),
)

private val kvaDark = darkColorScheme(
    primary = Color(0xFF81C784), onPrimary = Color(0xFF0B3D12),
    primaryContainer = Color(0xFF1F5A27), onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Color(0xFFB5CCB3), onSecondary = Color(0xFF213524),
    secondaryContainer = Color(0xFF37493A), onSecondaryContainer = Color(0xFFD7E8D4),
    tertiary = Color(0xFFCE93D8), onTertiary = Color(0xFF3A0E47),
    background = Color(0xFF101410), onBackground = Color(0xFFE0E4DB),
    surface = Color(0xFF101410), onSurface = Color(0xFFE0E4DB),
    surfaceVariant = Color(0xFF424940), onSurfaceVariant = Color(0xFFC2C9BD),
    surfaceContainerLowest = Color(0xFF0B0F0B), surfaceContainerLow = Color(0xFF181D18),
    surfaceContainer = Color(0xFF1C211C), surfaceContainerHigh = Color(0xFF262B26),
    surfaceContainerHighest = Color(0xFF313630),
    outline = Color(0xFF8C9388), outlineVariant = Color(0xFF424940),
)

const val previewDark = true
