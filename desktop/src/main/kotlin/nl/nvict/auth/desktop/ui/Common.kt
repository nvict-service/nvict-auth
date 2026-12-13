package nl.nvict.auth.desktop.ui

import nl.nvict.auth.core.tr
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.core.Appearance
import nl.nvict.auth.core.Entry
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.ImageIO

/**
 * De kleuren van het programma. Ze volgen het gekozen thema en de accentkleur (Instellingen › Uiterlijk), met dezelfde
 * kleuren als NVict Pass. De namen zijn van vroeger gebleven: [Cyan] is de accentkleur, [Header] de zijbalk.
 */
object NVictColors {
    var Header by mutableStateOf(Color(0xFF262626))
        internal set
    var Background by mutableStateOf(Color(0xFF1E1E1E))
        internal set
    var Surface by mutableStateOf(Color(0xFF2D2D2D))
        internal set
    var SurfaceHigh by mutableStateOf(Color(0xFF363636))
        internal set
    var Card by mutableStateOf(Color(0xFF3A3A3A))
        internal set
    /** Accentkleur. */
    var Cyan by mutableStateOf(Color(0xFF10A2DD))
        internal set
    var CyanDark by mutableStateOf(Color(0xFF0B86B8))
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
    var Line by mutableStateOf(Color(0xFF3F3F3F))
        internal set
    var Red by mutableStateOf(Color(0xFFFF6B6E))
        internal set
    var Overdue by mutableStateOf(Color(0xFFFF6B6E))
        internal set
    val Warn = Color(0xFFFF8C00)
    val Green = Color(0xFF28A745)

    internal fun setFrom(scheme: ColorScheme) {
        Header = scheme.surfaceContainerLow
        Background = scheme.background
        Surface = scheme.surfaceContainer
        SurfaceHigh = scheme.surfaceContainerHigh
        Card = scheme.surfaceVariant
        Cyan = scheme.primary
        CyanDark = lerp(scheme.primary, Color.Black, 0.2f)
        Purple = scheme.secondary
        Text = scheme.onBackground
        Title = scheme.onBackground
        TextSecondary = scheme.onSurfaceVariant
        TextMuted = lerp(scheme.onSurfaceVariant, scheme.background, 0.25f)
        Line = scheme.outlineVariant
        Red = scheme.error
        Overdue = scheme.error
    }
}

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
        surfaceContainerLow = Color(0xFFE9E9E9),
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
        onPrimary = if (accent.darkTextOnDark) Color(0xFF14181D) else Color.White,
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

/** Thema van het programma: [look] = de keuzes uit Instellingen › Uiterlijk, [dark] = of dat nu donker uitkomt. */
@Composable
fun NVictTheme(look: Appearance, dark: Boolean, content: @Composable () -> Unit) {
    val scheme = remember(look.theme, look.accent, dark) {
        val accent = Appearance.accent(look.accent)
        val base = if (dark) darkScheme(accent) else lightScheme(accent)
        val chosen = if (dark && look.isBlack) base.black() else base
        // De eigen kleuren van de schermen volgen hetzelfde schema
        NVictColors.setFrom(chosen)
        chosen
    }
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * look.fontScale)) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

@Composable
fun Gap(height: Dp) = Spacer(Modifier.height(height))

@Composable
fun GapW(width: Dp) = Spacer(Modifier.width(width))

@Composable
fun SectionTitle(text: String, info: String = "") {
    Row(Modifier.padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = NVictColors.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (info.isNotEmpty()) InfoButton(text, info)
    }
}

/** Uitleg achter een i-symbool: pas zichtbaar na een klik. */
@Composable
fun InfoButton(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(28.dp)) {
        Icon(Icons.Outlined.Info, contentDescription = tr("Uitleg", "Explanation"), tint = NVictColors.TextMuted, modifier = Modifier.size(18.dp))
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(text, fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Sluiten", "Close")) } }
        )
    }
}

@Composable
fun Hint(text: String) {
    Text(text, color = NVictColors.TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
}

/** Invoerveld voor een code of wachtwoord (verborgen). [onEnter] = Enter in het veld. */
@Composable
fun SecretField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    visible: Boolean = false,
    onEnter: (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onEnter?.invoke() }),
        modifier = modifier
    )
}

/** Vraagt een wachtwoord (één of twee keer). */
@Composable
fun PasswordDialog(
    title: String,
    text: String,
    confirm: String,
    repeat: Boolean,
    busy: Boolean,
    minLength: Int = 1,
    onConfirm: (String) -> Unit,
    onCancel: () -> Unit
) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val problem = when {
        first.length < minLength -> if (first.isEmpty()) null else tr("Minstens $minLength tekens", "At least $minLength characters")
        repeat && second.isNotEmpty() && first != second -> tr("De twee zijn niet gelijk", "The two are not the same")
        else -> null
    }
    val ready = first.length >= minLength && (!repeat || first == second) && !busy
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text, color = NVictColors.TextSecondary, fontSize = 14.sp)
                SecretField(first, { first = it }, tr("Wachtwoord", "Password"), enabled = !busy, onEnter = { if (ready && !repeat) onConfirm(first) })
                if (repeat) SecretField(second, { second = it }, tr("Nog een keer", "Once more"), enabled = !busy, onEnter = { if (ready) onConfirm(first) })
                if (problem != null) Text(problem, color = NVictColors.Overdue, fontSize = 13.sp)
                if (busy) Text(tr("Even geduld…", "One moment…"), color = NVictColors.TextSecondary, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(first) }, enabled = ready) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onCancel, enabled = !busy) { Text(tr("Annuleren", "Cancel")) } }
    )
}

/** Vraag met Ja/Nee. */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Text(text, color = NVictColors.TextSecondary, fontSize = 14.sp) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Annuleren", "Cancel")) } }
    )
}

/** Keuzelijst: knop met de huidige keuze, klik opent de lijst. */
@Composable
fun <T> Choice(current: T, options: List<T>, label: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }) { Text(label(current) + "  ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = { open = false; onPick(option) })
            }
        }
    }
}

private val LETTER_COLORS = listOf(
    Color(0xFF8559A6), Color(0xFF0288D1), Color(0xFF2E7D32), Color(0xFFC2185B),
    Color(0xFFEF6C00), Color(0xFF00838F), Color(0xFF5D4037), Color(0xFF455A64)
)

/** Symbolen waaruit een logo gekozen kan worden (zelfde als op Android). */
val ICON_SYMBOLS = listOf(
    "🏦", "💳", "🛒", "📧", "☁️", "🖥️",
    "🔒", "🔑", "🎮", "💬", "📱", "🌐",
    "🏠", "💼", "🧾", "📦", "🎵", "📷",
    "🛡️", "⚙️", "🏛️", "✈️", "🚗", "🎓",
    "❤️", "⭐", "🔧", "📊", "🗄️", "📡"
)

/** Kleuren voor een groep (zelfde als op Android). */
val GROUP_COLORS = listOf(
    0xFF00D4F8, 0xFF9B6FD0, 0xFF4CAF50, 0xFFFFC94D, 0xFFFF8A3D,
    0xFFFF6B6B, 0xFFE667AF, 0xFF4385C1, 0xFF26A69A, 0xFF9E9E9E
)

/** Logo van een code: eigen afbeelding, gekozen symbool of anders de beginletter op een kleurvlak. */
@Composable
fun EntryIcon(entry: Entry, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val icon = entry.icon
    when {
        icon.startsWith("i:") -> {
            val bitmap = remember(icon) { IconImages.decode(icon) }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = modifier.size(size).clip(RoundedCornerShape(10.dp))
                )
            } else LetterIcon(entry, size, modifier)
        }
        icon.startsWith("e:") -> Box(
            modifier.size(size).clip(RoundedCornerShape(10.dp)).background(NVictColors.SurfaceHigh),
            contentAlignment = Alignment.Center
        ) { Text(icon.substring(2), fontSize = (size.value * 0.5f).sp) }
        else -> LetterIcon(entry, size, modifier)
    }
}

@Composable
private fun LetterIcon(entry: Entry, size: Dp, modifier: Modifier) {
    val letter = entry.title.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
    val color = LETTER_COLORS[Math.floorMod(entry.title.lowercase().hashCode(), LETTER_COLORS.size)]
    Box(modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Text(letter, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.45f).sp)
    }
}

/** Eigen afbeelding als logo: verkleind tot 96 punten en als tekst in de (versleutelde) kluis bewaard. */
object IconImages {
    private const val SIZE = 96

    fun decode(icon: String): ImageBitmap? =
        try {
            val bytes = Base64.getDecoder().decode(icon.substring(2))
            org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
        } catch (e: Throwable) {
            null
        }

    fun fromFile(file: File): String? =
        try {
            val source = ImageIO.read(file) ?: return null
            val largest = maxOf(source.width, source.height).coerceAtLeast(1)
            val scale = minOf(1.0, SIZE.toDouble() / largest)
            val width = (source.width * scale).toInt().coerceAtLeast(1)
            val height = (source.height * scale).toInt().coerceAtLeast(1)
            val small = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            val g = small.createGraphics()
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.drawImage(source, 0, 0, width, height, null)
            g.dispose()
            val out = ByteArrayOutputStream()
            ImageIO.write(small, "png", out)
            "i:" + Base64.getEncoder().encodeToString(out.toByteArray())
        } catch (e: Exception) {
            null
        }
}

/** Rondje in de kleur van een groep. */
@Composable
fun ColorDot(argb: Long, size: Dp = 10.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(if (argb == 0L) NVictColors.TextMuted else Color(argb)))
}

/** Regel in een keuzevenster. */
@Composable
fun PickRow(text: String, sub: String = "", selected: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (selected) NVictColors.SurfaceHigh else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, color = NVictColors.Text, fontSize = 14.sp)
            if (sub.isNotEmpty()) Text(sub, color = NVictColors.TextMuted, fontSize = 12.sp)
        }
        if (selected) Text("✓", color = NVictColors.Cyan)
    }
}
