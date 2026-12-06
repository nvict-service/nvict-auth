package nl.nvict.auth.desktop.ui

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import nl.nvict.auth.core.Entry
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.ImageIO

/** Huisstijl van de NVict-apps (zelfde kleuren als de Android-app). */
object NVictColors {
    val Header = Color(0xFF0D0D1A)
    val Background = Color(0xFF0F0F18)
    val Surface = Color(0xFF1E1E2E)
    val SurfaceHigh = Color(0xFF2A2A3C)
    val Card = Color(0xFF424242)
    val Cyan = Color(0xFF00D4F8)
    val CyanDark = Color(0xFF00B4D8)
    val Purple = Color(0xFF9B6FD0)
    val LogoPurple = Color(0xFF8559A6)
    val Text = Color(0xFFE0E0E0)
    val TextSecondary = Color(0xFFAAAAAA)
    val TextMuted = Color(0xFF777777)
    val Line = Color(0xFF2E2E40)
    val Red = Color(0xFFD32F2F)
    val Overdue = Color(0xFFFF6B6B)
    val Warn = Color(0xFFFFC94D)
    val Green = Color(0xFF4CAF50)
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
    background = NVictColors.Background,
    onBackground = NVictColors.Text,
    surface = NVictColors.Background,
    onSurface = NVictColors.Text,
    surfaceVariant = NVictColors.Card,
    onSurfaceVariant = NVictColors.TextSecondary,
    surfaceContainerLowest = NVictColors.Header,
    surfaceContainerLow = NVictColors.Surface,
    surfaceContainer = NVictColors.Surface,
    surfaceContainerHigh = NVictColors.SurfaceHigh,
    surfaceContainerHighest = Color(0xFF34344A),
    outline = NVictColors.TextMuted,
    outlineVariant = NVictColors.Line,
    error = NVictColors.Red,
    onError = Color.White,
    errorContainer = Color(0xFF5C1A1A),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun NVictTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun Gap(height: Dp) = Spacer(Modifier.height(height))

@Composable
fun GapW(width: Dp) = Spacer(Modifier.width(width))

@Composable
fun SectionTitle(text: String) {
    Text(text, color = NVictColors.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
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
        first.length < minLength -> if (first.isEmpty()) null else "Minstens $minLength tekens"
        repeat && second.isNotEmpty() && first != second -> "De twee zijn niet gelijk"
        else -> null
    }
    val ready = first.length >= minLength && (!repeat || first == second) && !busy
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text, color = NVictColors.TextSecondary, fontSize = 14.sp)
                SecretField(first, { first = it }, "Wachtwoord", enabled = !busy, onEnter = { if (ready && !repeat) onConfirm(first) })
                if (repeat) SecretField(second, { second = it }, "Nog een keer", enabled = !busy, onEnter = { if (ready) onConfirm(first) })
                if (problem != null) Text(problem, color = NVictColors.Overdue, fontSize = 13.sp)
                if (busy) Text("Even geduld…", color = NVictColors.TextSecondary, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(first) }, enabled = ready) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onCancel, enabled = !busy) { Text("Annuleren") } }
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
        dismissButton = { TextButton(onClick = onCancel) { Text("Annuleren") } }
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
