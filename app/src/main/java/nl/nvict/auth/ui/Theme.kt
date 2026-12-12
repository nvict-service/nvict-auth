package nl.nvict.auth.ui

import android.app.Activity
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import nl.nvict.auth.core.Appearance

/**
 * De kleuren van de app. Ze volgen het gekozen thema en de accentkleur (Instellingen › Uiterlijk), met dezelfde
 * kleuren als NVict Pass. De namen zijn van vroeger gebleven: [Cyan] is de accentkleur, [Header] de kopbalk.
 */
object NVictColors {
    var Header by mutableStateOf(Color(0xFF1E1E1E))
        internal set
    var Background by mutableStateOf(Color(0xFF1E1E1E))
        internal set
    /** Kaarten en regels in een lijst. */
    var Surface by mutableStateOf(Color(0xFF2D2D2D))
        internal set
    var Card by mutableStateOf(Color(0xFF3A3A3A))
        internal set
    /** Vlakje achter een symbool of invoer. */
    var Field by mutableStateOf(Color(0xFF363636))
        internal set
    /** Accentkleur. */
    var Cyan by mutableStateOf(Color(0xFF10A2DD))
        internal set
    var CyanDark by mutableStateOf(Color(0xFF0B86B8))
        internal set
    /** Tekst op een vlak in de accentkleur. */
    var OnAccent by mutableStateOf(Color.White)
        internal set
    var Purple by mutableStateOf(Color(0xFFA77FC6))
        internal set
    val LogoPurple = Color(0xFF8559A6)
    var Text by mutableStateOf(Color(0xFFF0F0F0))
        internal set
    /** Titels: de sterkste tekstkleur. */
    var Title by mutableStateOf(Color(0xFFF0F0F0))
        internal set
    var TextSecondary by mutableStateOf(Color(0xFFA0A0A0))
        internal set
    var TextMuted by mutableStateOf(Color(0xFF808080))
        internal set
    var Link by mutableStateOf(Color(0xFF10A2DD))
        internal set
    var Red by mutableStateOf(Color(0xFFFF6B6E))
        internal set
    var Overdue by mutableStateOf(Color(0xFFFF6B6E))
        internal set
    /** Scheidingslijn en de baan van een voortgangsbalk. */
    var Line by mutableStateOf(Color(0xFF3F3F3F))
        internal set
    /** Achtergrond van een melding boven de lijst, en van een waarschuwing. */
    var Notice by mutableStateOf(Color(0xFF203640))
        internal set
    var Warn by mutableStateOf(Color(0xFF4A1F1F))
        internal set
    /** Regel die versleept wordt. */
    var Active by mutableStateOf(Color(0xFF203640))
        internal set

    internal fun setFrom(scheme: ColorScheme) {
        Header = scheme.background
        Background = scheme.background
        Surface = scheme.surfaceContainer
        Card = scheme.surfaceVariant
        Field = scheme.surfaceContainerHigh
        Cyan = scheme.primary
        CyanDark = lerp(scheme.primary, Color.Black, 0.2f)
        OnAccent = scheme.onPrimary
        Purple = scheme.secondary
        Text = scheme.onBackground
        Title = scheme.onBackground
        TextSecondary = scheme.onSurfaceVariant
        TextMuted = lerp(scheme.onSurfaceVariant, scheme.background, 0.25f)
        Link = scheme.primary
        Red = scheme.error
        Overdue = scheme.error
        Line = scheme.outlineVariant
        Notice = lerp(scheme.surfaceContainer, scheme.primary, 0.2f)
        Warn = lerp(scheme.surfaceContainer, scheme.error, 0.25f)
        Active = lerp(scheme.surfaceContainer, scheme.primary, 0.3f)
    }
}

/** De gekozen weergave van dit toestel (thema, accentkleur, tekstgrootte). */
object Look {
    private val _state = MutableStateFlow(Appearance())
    val state: StateFlow<Appearance> = _state
    private var prefs: SharedPreferences? = null

    fun init(p: SharedPreferences) {
        prefs = p
        _state.value = Appearance(
            theme = p.getString("look_theme", null) ?: "system",
            accent = p.getString("look_accent", null) ?: "blue",
            textSize = p.getString("look_text", null) ?: "normal"
        )
    }

    fun update(change: Appearance.() -> Appearance) {
        val value = _state.value.change()
        _state.value = value
        prefs?.edit()?.putString("look_theme", value.theme)?.putString("look_accent", value.accent)
            ?.putString("look_text", value.textSize)?.apply()
    }
}

/** "Kleuren van je achtergrond" (Material You) kan pas vanaf Android 12. */
val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private val BlueAccent = Color(0xFF10A2DD)

private fun lightScheme(accent: Appearance.Accent): ColorScheme {
    val primary = Color(accent.light)
    val secondary = if (accent.key == "purple") BlueAccent else Color(0xFF8559A5)
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = lerp(primary, Color.White, 0.82f),
        onPrimaryContainer = lerp(primary, Color.Black, 0.65f),
        secondary = secondary,
        onSecondary = Color.White,
        secondaryContainer = lerp(secondary, Color.White, 0.82f),
        onSecondaryContainer = lerp(secondary, Color.Black, 0.65f),
        background = Color(0xFFF3F3F3),
        onBackground = Color(0xFF1C1C1C),
        surface = Color(0xFFF3F3F3),
        onSurface = Color(0xFF1C1C1C),
        surfaceVariant = Color(0xFFE6E6E6),
        onSurfaceVariant = Color(0xFF737373),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAFAFA),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFEDEDED),
        surfaceContainerHighest = Color(0xFFE4E4E4),
        outline = Color(0xFFB0B0B0),
        outlineVariant = Color(0xFFDADADA),
        error = Color(0xFFD13438),
        onError = Color.White
    )
}

private fun darkScheme(accent: Appearance.Accent): ColorScheme {
    val primary = Color(accent.dark)
    val secondary = if (accent.key == "purple") BlueAccent else Color(0xFFA77FC6)
    return darkColorScheme(
        primary = primary,
        onPrimary = if (accent.key == "graphite") Color(0xFF14181D) else Color.White,
        primaryContainer = lerp(primary, Color.Black, 0.45f),
        onPrimaryContainer = Color.White,
        secondary = secondary,
        onSecondary = Color.White,
        secondaryContainer = lerp(secondary, Color.Black, 0.55f),
        onSecondaryContainer = lerp(secondary, Color.White, 0.75f),
        background = Color(0xFF1E1E1E),
        onBackground = Color(0xFFF0F0F0),
        surface = Color(0xFF1E1E1E),
        onSurface = Color(0xFFF0F0F0),
        surfaceVariant = Color(0xFF3A3A3A),
        onSurfaceVariant = Color(0xFFA0A0A0),
        surfaceContainerLowest = Color(0xFF181818),
        surfaceContainerLow = Color(0xFF262626),
        surfaceContainer = Color(0xFF2D2D2D),
        surfaceContainerHigh = Color(0xFF363636),
        surfaceContainerHighest = Color(0xFF404040),
        outline = Color(0xFF777777),
        outlineVariant = Color(0xFF3F3F3F),
        error = Color(0xFFFF6B6E),
        onError = Color.White
    )
}

/** Echt zwart: de achtergrond helemaal zwart, kaarten net iets lichter. */
private fun ColorScheme.black(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = Color(0xFF262626),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1A1A1A),
    surfaceContainerHighest = Color(0xFF222222),
    outlineVariant = Color(0xFF2A2A2A)
)

@Suppress("DEPRECATION")
@Composable
fun NVictTheme(content: @Composable () -> Unit) {
    val look by Look.state.collectAsState()
    val isDark = look.isDark(isSystemInDarkTheme())
    val context = LocalContext.current
    val scheme = remember(look.theme, look.accent, isDark) {
        val base = if (look.accent == Appearance.DYNAMIC && dynamicColorAvailable) {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            val accent = Appearance.accent(look.accent)
            if (isDark) darkScheme(accent) else lightScheme(accent)
        }
        val chosen = if (isDark && look.isBlack) base.black() else base
        // De eigen kleuren van de schermen volgen hetzelfde schema
        NVictColors.setFrom(chosen)
        chosen
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = scheme.background.toArgb()
            window.navigationBarColor = scheme.background.toArgb()
            window.decorView.setBackgroundColor(scheme.background.toArgb())
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * look.fontScale)) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
