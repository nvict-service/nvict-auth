package nl.nvict.auth.ui

import nl.nvict.auth.core.tr
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.core.Entry
import java.io.ByteArrayOutputStream

/** Kopbalk van een scherm. Met [onBack] een pijl terug; [actions] staan rechts. */
@Composable
fun AppHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(NVictColors.Header).height(56.dp).padding(start = if (onBack != null) 4.dp else 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Terug", "Back"), tint = NVictColors.Text)
            }
        }
        Text(
            title,
            color = NVictColors.Title,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        actions()
    }
}

/** Kopje van een groep instellingen of velden. */
@Composable
fun SectionTitle(text: String, info: String = "") {
    Row(Modifier.padding(top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), color = NVictColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        if (info.isNotEmpty()) InfoButton(text, info)
    }
}

/** Uitleg achter een i-symbool: pas zichtbaar na een tik. */
@Composable
fun InfoButton(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(32.dp)) {
        Icon(Icons.Outlined.Info, contentDescription = tr("Uitleg", "Explanation"), tint = NVictColors.TextMuted, modifier = Modifier.size(20.dp))
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Sluiten", "Close")) } }
        )
    }
}

/** Kaart in de kleur van de NVict-apps. */
@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NVictColors.Surface)) { content() }
}

/** Regel met een keuzelijst: label links, gekozen waarde rechts. */
@Composable
fun <T> ChoiceRow(label: String, value: T, choices: List<Pair<T, String>>, onChoose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = NVictColors.Text, modifier = Modifier.weight(1f))
        Box {
            Text(choices.firstOrNull { it.first == value }?.second ?: "", color = NVictColors.Cyan)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                choices.forEach { (v, text) ->
                    DropdownMenuItem(text = { Text(text) }, onClick = { open = false; onChoose(v) })
                }
            }
        }
    }
}

private val LETTER_COLORS = listOf(
    Color(0xFF8559A6), Color(0xFF0288D1), Color(0xFF2E7D32), Color(0xFFC2185B),
    Color(0xFFEF6C00), Color(0xFF00838F), Color(0xFF5D4037), Color(0xFF455A64)
)

/** Symbolen waaruit een logo gekozen kan worden. */
val ICON_SYMBOLS = listOf(
    "🏦", "💳", "🛒", "📧", "☁️", "🖥️",
    "🔒", "🔑", "🎮", "💬", "📱", "🌐",
    "🏠", "💼", "🧾", "📦", "🎵", "📷",
    "🛡️", "⚙️", "🏛️", "✈️", "🚗", "🎓",
    "❤️", "⭐", "🔧", "📊", "🗄️", "📡"
)

/** Logo van een code: eigen afbeelding, gekozen symbool of anders de beginletter op een kleurvlak. */
@Composable
fun EntryIcon(entry: Entry, size: Dp, modifier: Modifier = Modifier) {
    val icon = entry.icon
    when {
        icon.startsWith("i:") -> {
            val bitmap = remember(icon) { IconImages.decode(icon) }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = modifier.size(size).clip(RoundedCornerShape(10.dp))
                )
            } else LetterIcon(entry, size, modifier)
        }
        icon.startsWith("e:") -> Box(
            modifier.size(size).clip(RoundedCornerShape(10.dp)).background(NVictColors.Field),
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

/** Eigen afbeelding als logo: verkleind tot 96 px en als tekst in de (versleutelde) kluis bewaard. */
object IconImages {
    private const val SIZE = 96

    fun decode(icon: String): Bitmap? =
        try {
            val bytes = Base64.decode(icon.substring(2), Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        }

    fun fromUri(context: Context, uri: Uri): String? =
        try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val largest = maxOf(info.size.width, info.size.height).coerceAtLeast(1)
                val scale = SIZE.toFloat() / largest
                if (scale < 1f) {
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1)
                    )
                }
            }
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, out)
            "i:" + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
}

/** Invoerveld voor een code of wachtwoord (verborgen). */
@Composable
fun SecretField(value: String, onValue: (String) -> Unit, label: String, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * Venster dat om een wachtwoord vraagt. Met [repeat] moet het twee keer ingevuld worden (nieuw wachtwoord).
 * Geeft het wachtwoord aan [onConfirm]; het venster blijft open tot de aanroeper het sluit.
 */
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
    var first by rememberSaveable { mutableStateOf("") }
    var second by rememberSaveable { mutableStateOf("") }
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
                SecretField(first, { first = it }, tr("Wachtwoord", "Password"), enabled = !busy)
                if (repeat) SecretField(second, { second = it }, tr("Nog een keer", "Once more"), enabled = !busy)
                if (problem != null) Text(problem, color = NVictColors.Overdue, fontSize = 13.sp)
                if (busy) Text(tr("Even geduld…", "One moment…"), color = NVictColors.TextSecondary, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(first) }, enabled = ready) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onCancel, enabled = !busy) { Text(tr("Annuleren", "Cancel")) } }
    )
}

/** Venster met één tekstveld (naam van een groep). */
@Composable
fun NameDialog(title: String, initial: String, confirm: String, onConfirm: (String) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(tr("Naam", "Name")) }, singleLine = true)
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Annuleren", "Cancel")) } }
    )
}

@Composable
fun Gap(height: Dp) {
    Spacer(Modifier.height(height))
}

@Composable
fun GapW(width: Dp) {
    Spacer(Modifier.width(width))
}
