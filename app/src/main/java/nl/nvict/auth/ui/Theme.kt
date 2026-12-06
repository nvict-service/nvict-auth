package nl.nvict.auth.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Huisstijl van de NVict-apps (zelfde kleuren als NVict Guard en IDP lite). */
object NVictColors {
    val Header = Color(0xFF0D0D1A)
    val Background = Color(0xFF0F0F18)
    val Surface = Color(0xFF1E1E2E)
    val Card = Color(0xFF424242)
    val Cyan = Color(0xFF00D4F8)
    val CyanDark = Color(0xFF00B4D8)
    val Purple = Color(0xFF9B6FD0)
    val LogoPurple = Color(0xFF8559A6)
    val Text = Color(0xFFE0E0E0)
    val TextSecondary = Color(0xFFAAAAAA)
    val TextMuted = Color(0xFF777777)
    val Link = Color(0xFF0288D1)
    val Red = Color(0xFFD32F2F)
    val Overdue = Color(0xFFFF6B6B)
}

private val scheme = darkColorScheme(
    primary = NVictColors.Cyan,
    onPrimary = NVictColors.Header,
    primaryContainer = NVictColors.CyanDark,
    onPrimaryContainer = NVictColors.Header,
    secondary = NVictColors.Purple,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF3A2D52),
    onSecondaryContainer = Color(0xFFE6D8FA),
    tertiary = NVictColors.Link,
    background = NVictColors.Background,
    onBackground = NVictColors.Text,
    surface = NVictColors.Background,
    onSurface = NVictColors.Text,
    surfaceVariant = NVictColors.Card,
    onSurfaceVariant = NVictColors.TextSecondary,
    surfaceContainerLowest = NVictColors.Header,
    surfaceContainerLow = NVictColors.Surface,
    surfaceContainer = NVictColors.Surface,
    surfaceContainerHigh = Color(0xFF2A2A3C),
    surfaceContainerHighest = Color(0xFF34344A),
    outline = NVictColors.TextMuted,
    outlineVariant = Color(0xFF2E2E40),
    error = NVictColors.Red,
    onError = Color.White,
    errorContainer = Color(0xFF5C1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = NVictColors.Text,
    inverseOnSurface = NVictColors.Header,
    inversePrimary = NVictColors.CyanDark
)

@Composable
fun NVictTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
