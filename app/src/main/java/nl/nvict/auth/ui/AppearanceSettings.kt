package nl.nvict.auth.ui

import nl.nvict.auth.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.core.Appearance

private val DYNAMIC_LABEL = tr("Kleuren van je achtergrond", "Colours of your wallpaper")

/** Instellingen › Uiterlijk: thema, accentkleur en tekstgrootte, zoals in NVict Pass. Per toestel, meteen zichtbaar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceSection() {
    val look by Look.state.collectAsState()
    var dialog by remember { mutableStateOf<String?>(null) }

    SectionTitle(tr("Uiterlijk", "Appearance"))
    AppCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            LookRow(tr("Thema", "Theme"), Appearance.themeLabel(look.theme)) { dialog = "theme" }
            Text(tr("Accentkleur", "Accent colour"), color = NVictColors.Text, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Appearance.ACCENTS.forEach { accent ->
                    Swatch(look.accent == accent.key, accent.label, Brush.linearGradient(listOf(Color(accent.light), Color(accent.dark)))) {
                        Look.update { copy(accent = accent.key) }
                    }
                }
                if (dynamicColorAvailable) {
                    Swatch(
                        look.accent == Appearance.DYNAMIC, DYNAMIC_LABEL,
                        Brush.sweepGradient(listOf(Color(0xFFE57373), Color(0xFFFFD54F), Color(0xFF81C784), Color(0xFF64B5F6), Color(0xFFBA68C8), Color(0xFFE57373))),
                        icon = { Icon(Icons.Filled.Wallpaper, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                    ) { Look.update { copy(accent = Appearance.DYNAMIC) } }
                }
            }
            Text(
                if (look.accent == Appearance.DYNAMIC && dynamicColorAvailable) DYNAMIC_LABEL else Appearance.accent(look.accent).label,
                color = NVictColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
            )
            LookRow(tr("Tekstgrootte", "Text size"), Appearance.textSizeLabel(look.textSize)) { dialog = "text" }
        }
    }

    when (dialog) {
        "theme" -> OptionDialog(tr("Thema", "Theme"), Appearance.THEMES, look.theme, { dialog = null }) { v -> Look.update { copy(theme = v) } }
        "text" -> OptionDialog(tr("Tekstgrootte", "Text size"), Appearance.TEXT_SIZES, look.textSize, { dialog = null }) { v -> Look.update { copy(textSize = v) } }
    }
}

@Composable
private fun LookRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = NVictColors.Text, modifier = Modifier.weight(1f))
        Text(value, color = NVictColors.Cyan, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Swatch(selected: Boolean, label: String, brush: Brush, icon: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(brush)
            .then(if (selected) Modifier.border(3.dp, NVictColors.Title, CircleShape) else Modifier)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) Icon(Icons.Filled.Check, contentDescription = label, tint = Color.White) else icon?.invoke()
    }
}

@Composable
private fun OptionDialog(title: String, options: List<Appearance.Option>, current: String, onClose: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { onPick(option.key); onClose() }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = option.key == current, onClick = { onPick(option.key); onClose() })
                        Column {
                            Text(option.label)
                            if (option.hint.isNotEmpty()) Text(option.hint, color = NVictColors.TextMuted, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Sluiten", "Close")) } }
    )
}
