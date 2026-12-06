package nl.nvict.auth.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.AuthViewModel

@Composable
fun SettingsScreen(
    state: AuthViewModel.UiState,
    version: String,
    onBioOn: () -> Unit,
    onBioOff: () -> Unit,
    onChangeCode: (old: String, new: String) -> Unit,
    onLockDelay: (Int) -> Unit,
    onClipSeconds: (Int) -> Unit,
    onExport: (password: String) -> Unit,
    onImport: () -> Unit,
    onBack: () -> Unit
) {
    var changingCode by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        AppHeader("Instellingen", onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {

            SectionTitle("Beveiliging")
            AppCard {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Openen met vingerafdruk", color = NVictColors.Text)
                            Text("Anders alleen met de code", color = NVictColors.TextMuted, fontSize = 12.sp)
                        }
                        Switch(checked = state.bioEnabled, onCheckedChange = { if (it) onBioOn() else onBioOff() })
                    }
                    Line()
                    LinkRow("Code wijzigen") { changingCode = true }
                    Line()
                    ChoiceRow(
                        "Vergrendelen", state.lockDelay,
                        listOf(0 to "Zodra de app sluit", 60 to "Na 1 minuut", 300 to "Na 5 minuten"),
                        onLockDelay
                    )
                }
            }

            SectionTitle("Klembord")
            AppCard {
                ChoiceRow(
                    "Gekopieerde code wissen", state.clipSeconds,
                    listOf(30 to "Na 30 seconden", 60 to "Na 1 minuut", 0 to "Niet"),
                    onClipSeconds
                )
            }

            SectionTitle("Back-up")
            AppCard {
                Column {
                    LinkRow("Back-up maken", "Versleuteld bestand met een eigen wachtwoord") { exporting = true }
                    Line()
                    LinkRow("Back-up terugzetten of importeren", "Een back-up van NVict Auth, of een tekstbestand met otpauth-regels") { onImport() }
                }
            }
            Text(
                "Bewaar de back-up buiten je telefoon (bijvoorbeeld op de NAS). Zonder back-up ben je bij een kapotte " +
                    "of verloren telefoon al je codes kwijt. Maak een nieuwe back-up nadat je codes hebt toegevoegd.",
                color = NVictColors.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)
            )

            SectionTitle("Over")
            AppCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("NVict Auth $version", color = NVictColors.Text)
                    val count = state.vault.visible.size
                    Text(if (count == 1) "1 code in de kluis" else "$count codes in de kluis", color = NVictColors.TextMuted, fontSize = 13.sp)
                    Text(
                        "De codes staan versleuteld op dit toestel. De app heeft geen toegang tot internet.",
                        color = NVictColors.TextMuted, fontSize = 13.sp
                    )
                }
            }
        }
    }

    if (changingCode) {
        ChangeCodeDialog(
            busy = state.busy,
            onConfirm = onChangeCode,
            onClose = { changingCode = false }
        )
    }

    if (exporting) {
        PasswordDialog(
            title = "Back-up maken",
            text = "Kies een wachtwoord voor dit back-upbestand. Je hebt het nodig om de back-up terug te zetten; " +
                "het mag hetzelfde zijn als je code, maar een langer wachtwoord is veiliger.",
            confirm = "Verder",
            repeat = true,
            busy = false,
            minLength = 8,
            onConfirm = { password -> exporting = false; onExport(password) },
            onCancel = { exporting = false }
        )
    }
}

@Composable
private fun Line() {
    HorizontalDivider(color = Color(0xFF2E2E40))
}

@Composable
private fun LinkRow(title: String, text: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title, color = NVictColors.Text)
        if (text != null) Text(text, color = NVictColors.TextMuted, fontSize = 12.sp)
    }
}

/** Code wijzigen: huidige code en twee keer de nieuwe. Sluit vanzelf als het wijzigen klaar is. */
@Composable
private fun ChangeCodeDialog(busy: Boolean, onConfirm: (old: String, new: String) -> Unit, onClose: () -> Unit) {
    var old by rememberSaveable { mutableStateOf("") }
    var first by rememberSaveable { mutableStateOf("") }
    var second by rememberSaveable { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    // Het resultaat komt als melding onderin; het venster sluit zodra het wijzigen afgelopen is
    LaunchedEffect(busy) { if (sent && !busy) onClose() }
    val problem = when {
        first.isNotEmpty() && first.length < MIN_CODE_LENGTH -> "Minstens $MIN_CODE_LENGTH tekens"
        second.isNotEmpty() && first != second -> "De twee nieuwe codes zijn niet gelijk"
        else -> null
    }
    val ready = old.isNotEmpty() && first.length >= MIN_CODE_LENGTH && first == second && !busy
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Code wijzigen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SecretField(old, { old = it }, "Huidige code", enabled = !busy)
                SecretField(first, { first = it }, "Nieuwe code", enabled = !busy)
                SecretField(second, { second = it }, "Nieuwe code nog een keer", enabled = !busy)
                if (problem != null) Text(problem, color = NVictColors.Overdue, fontSize = 13.sp)
                if (busy) Text("Even geduld…", color = NVictColors.TextSecondary, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { sent = true; onConfirm(old, first) }, enabled = ready) { Text("Wijzigen") } },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("Annuleren") } }
    )
}
