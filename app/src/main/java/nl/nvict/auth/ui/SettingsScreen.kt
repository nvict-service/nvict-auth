package nl.nvict.auth.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.AuthViewModel
import nl.nvict.auth.core.SyncKeys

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
    onPickBackupFolder: ((String?) -> Unit) -> Unit,
    onAutoBackupOn: (folder: String, password: String) -> Unit,
    onAutoBackupOff: () -> Unit,
    onAutoBackupNow: () -> Unit,
    onSyncConnect: (address: String, code: String) -> Unit,
    onFolderSync: (folder: String, password: String) -> Unit,
    onSyncNow: () -> Unit,
    onSyncOff: () -> Unit,
    onWipeAfter: (Int) -> Unit,
    onBack: () -> Unit
) {
    var confirmWipe by remember { mutableStateOf(false) }
    var changingCode by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var syncSetup by remember { mutableStateOf(false) }
    var showPairCode by remember { mutableStateOf(false) }
    var syncOff by remember { mutableStateOf(false) }
    // Map die net gekozen is voor het synchroniseren; daarna volgt het wachtwoord
    var syncFolder by remember { mutableStateOf<String?>(null) }
    // Map die net gekozen is voor de automatische back-up; daarna volgt het wachtwoord
    var backupFolder by remember { mutableStateOf<String?>(null) }
    var backupOff by remember { mutableStateOf(false) }
    val auto = state.autoBackup
    val sync = state.sync

    Column(Modifier.fillMaxSize()) {
        AppHeader("Instellingen", onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {

            SectionTitle("Beveiliging")
            AppCard {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Openen met vingerafdruk", color = NVictColors.Text, modifier = Modifier.weight(1f))
                        InfoButton("Openen met vingerafdruk", "Staat dit uit, dan open je de kluis alleen met de code. De code blijft altijd werken als reserve.")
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
                    Line()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Kluis wissen na ${AuthViewModel.WIPE_AFTER_CODES} foute codes", color = NVictColors.Text, modifier = Modifier.weight(1f))
                        InfoButton(
                            "Kluis wissen na foute codes",
                            "Wist alleen de kluis op dit toestel; wat gesynchroniseerd is blijft bestaan. Kan daarom alleen aan als synchroniseren is ingesteld."
                        )
                        Switch(
                            checked = state.wipeAfter > 0,
                            enabled = sync.configured || state.wipeAfter > 0,
                            onCheckedChange = { if (it) confirmWipe = true else onWipeAfter(0) }
                        )
                    }
                    Line()
                    ChoiceRow(
                        "Gekopieerde code wissen", state.clipSeconds,
                        listOf(30 to "Na 30 seconden", 60 to "Na 1 minuut", 0 to "Niet"),
                        onClipSeconds
                    )
                }
            }

            SectionTitle(
                "Synchroniseren",
                "Dezelfde codes op je telefoon en pc.\n\nVia een map: kies een map die op al je toestellen wordt bijgehouden, " +
                    "bijvoorbeeld van OneDrive, Google Drive of Synology Drive, en een wachtwoord. NVict Auth zet daar één versleuteld " +
                    "bestand in; zonder het wachtwoord is het niet te lezen. Op je andere toestel kies je dezelfde map en hetzelfde " +
                    "wachtwoord.\n\nEigen server: voor wie de server van NVict Auth op een eigen NAS heeft staan. Werkt alleen op je " +
                    "thuisnetwerk of via VPN.\n\nOnderweg werken je codes gewoon; wijzigingen gaan mee zodra de map of de server " +
                    "weer bereikbaar is."
            )
            AppCard {
                Column {
                    if (sync.configured) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(if (sync.folder.isNotEmpty()) "Via de map ${sync.folder}" else "Eigen server ${sync.url}", color = NVictColors.Text)
                            if (sync.status.isNotEmpty()) {
                                Text(
                                    if (sync.busy) "Bezig met synchroniseren…" else sync.status,
                                    color = if (sync.problem) NVictColors.Overdue else NVictColors.TextMuted, fontSize = 12.sp
                                )
                            }
                        }
                        Line()
                        LinkRow("Nu synchroniseren") { onSyncNow() }
                        if (sync.folder.isEmpty()) {
                            Line()
                            LinkRow("Koppelcode tonen") { showPairCode = true }
                        }
                        Line()
                        LinkRow("Synchronisatie uitzetten") { syncOff = true }
                    } else {
                        LinkRow("Via een map", "OneDrive, Google Drive, Synology Drive of een andere map") {
                            onPickBackupFolder { picked -> if (picked != null) syncFolder = picked }
                        }
                        if (sync.status.isNotEmpty() && sync.problem && !syncSetup) {
                            Text(sync.status, color = NVictColors.Overdue, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
                        }
                        Line()
                        LinkRow("Eigen server (geavanceerd)") { syncSetup = true }
                    }
                }
            }

            SectionTitle(
                "Back-up",
                "Een back-up is een versleuteld bestand met een eigen wachtwoord. Bewaar hem buiten je telefoon. " +
                    "Zonder back-up ben je bij een kapotte of verloren telefoon al je codes kwijt.\n\n" +
                    "Automatische back-up: kies één keer een map en een wachtwoord; daarna maakt de app na elke wijziging zelf een back-up " +
                    "(één bestand per dag, de laatste 10 blijven bewaard).\n\n" +
                    "Terugzetten of importeren kan met een back-up van NVict Auth of een tekstbestand met otpauth-regels."
            )
            AppCard {
                Column {
                    LinkRow(
                        "Back-up maken",
                        when {
                            state.vault.visible.isEmpty() -> null
                            state.backedUp == null -> "Nog geen back-upbestand gemaakt"
                            state.notBackedUp == 0 -> "Alle codes staan in je laatste back-upbestand"
                            state.notBackedUp == 1 -> "1 code staat nog niet in een back-upbestand"
                            else -> "${state.notBackedUp} codes staan nog niet in een back-upbestand"
                        }
                    ) { exporting = true }
                    Line()
                    if (auto.enabled) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text("Automatische back-up staat aan", color = NVictColors.Text)
                            Text("Map: ${auto.folder}", color = NVictColors.TextMuted, fontSize = 12.sp)
                            if (auto.status.isNotEmpty()) {
                                Text(auto.status, color = if (auto.problem) NVictColors.Overdue else NVictColors.TextMuted, fontSize = 12.sp)
                            }
                            TextButton(onClick = onAutoBackupNow, enabled = !auto.busy) { Text(if (auto.busy) "Bezig…" else "Nu een back-up maken") }
                            Row {
                                TextButton(onClick = { onPickBackupFolder { folder -> if (folder != null) backupFolder = folder } }) { Text("Andere map") }
                                TextButton(onClick = { backupOff = true }) { Text("Uitzetten", color = NVictColors.Overdue) }
                            }
                        }
                    } else {
                        LinkRow("Automatische back-up instellen") { onPickBackupFolder { folder -> if (folder != null) backupFolder = folder } }
                    }
                    Line()
                    LinkRow("Back-up terugzetten of importeren") { onImport() }
                }
            }
            AppearanceSection()

            SectionTitle(
                "Over",
                "De codes staan versleuteld op dit toestel. De app maakt alleen verbinding met een eigen server op je " +
                    "thuisnetwerk, en alleen als je dat zelf hebt ingesteld. Er gaat niets naar NVict of naar anderen."
            )
            AppCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("NVict Auth $version", color = NVictColors.Text)
                    val count = state.vault.visible.size
                    Text(if (count == 1) "1 code in de kluis" else "$count codes in de kluis", color = NVictColors.TextMuted, fontSize = 13.sp)
                }
            }
            // De teksten staan op de website; ze openen in de browser (de app zelf gaat niet het internet op)
            val links = LocalUriHandler.current
            AppCard(Modifier.padding(top = 8.dp)) {
                Column {
                    LinkRow("Privacyverklaring") { runCatching { links.openUri(LEGAL_URL + "privacy.html") } }
                    Line()
                    LinkRow("Disclaimer") { runCatching { links.openUri(LEGAL_URL + "disclaimer.html") } }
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

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Kluis wissen na foute codes?") },
            text = {
                Text(
                    "Na ${AuthViewModel.WIPE_AFTER_CODES} foute codes achter elkaar wordt de kluis op dit toestel gewist. Wat gesynchroniseerd is blijft " +
                        "bestaan, maar is alleen terug te halen met het wachtwoord van de map of de koppelcode van je eigen server. " +
                        "Noteer dat dus ergens buiten je telefoon, of zorg dat er een tweede toestel meedoet. Zonder dat en zonder " +
                        "back-upbestand ben je na het wissen alles kwijt."
                )
            },
            confirmButton = { TextButton(onClick = { confirmWipe = false; onWipeAfter(AuthViewModel.WIPE_AFTER_CODES) }) { Text("Aanzetten", color = NVictColors.Overdue) } },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Annuleren") } }
        )
    }

    if (syncSetup) {
        SyncSetupDialog(
            sync = sync,
            onConnect = onSyncConnect,
            onClose = { syncSetup = false }
        )
    }

    if (showPairCode) {
        AlertDialog(
            onDismissRequest = { showPairCode = false },
            title = { Text("Koppelcode") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectionContainer {
                        Text(SyncKeys.format(sync.code), color = NVictColors.Cyan, fontFamily = FontFamily.Monospace, fontSize = 18.sp)
                    }
                    Text(
                        "Vul deze code in op het andere toestel, samen met het adres van de server. Wie deze code heeft én bij " +
                            "je server kan, kan je codes lezen: deel hem met niemand.",
                        color = NVictColors.TextSecondary, fontSize = 13.sp
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showPairCode = false }) { Text("Sluiten") } }
        )
    }

    if (syncOff) {
        AlertDialog(
            onDismissRequest = { syncOff = false },
            title = { Text("Synchronisatie uitzetten?") },
            text = { Text("Dit toestel synchroniseert dan niet meer. De codes blijven op dit toestel staan, en ook in de map of op de server en op je andere toestellen.") },
            confirmButton = { TextButton(onClick = { syncOff = false; onSyncOff() }) { Text("Uitzetten", color = NVictColors.Overdue) } },
            dismissButton = { TextButton(onClick = { syncOff = false }) { Text("Annuleren") } }
        )
    }

    syncFolder?.let { folder ->
        PasswordDialog(
            title = "Synchroniseren via een map",
            text = "Kies het wachtwoord voor het bestand in deze map, of vul het wachtwoord in dat je op je andere toestel al " +
                "koos. Je hebt het op elk toestel één keer nodig; daarna onthoudt de app het versleuteld in de kluis. Bewaar het " +
                "goed: zonder dit wachtwoord is het bestand niet te lezen.",
            confirm = "Instellen",
            repeat = true,
            busy = false,
            minLength = 8,
            onConfirm = { password -> syncFolder = null; onFolderSync(folder, password) },
            onCancel = { syncFolder = null }
        )
    }

    backupFolder?.let { folder ->
        PasswordDialog(
            title = "Automatische back-up",
            text = "Kies het wachtwoord voor de automatische back-ups. Je hebt het nodig om een back-up terug te zetten, dus " +
                "bewaar het goed. De app onthoudt het versleuteld in de kluis en vraagt er niet meer om. Er komt één bestand " +
                "per dag met wijzigingen; de laatste 10 blijven bewaard.",
            confirm = "Aanzetten",
            repeat = true,
            busy = false,
            minLength = 8,
            onConfirm = { password -> backupFolder = null; onAutoBackupOn(folder, password) },
            onCancel = { backupFolder = null }
        )
    }

    if (backupOff) {
        AlertDialog(
            onDismissRequest = { backupOff = false },
            title = { Text("Automatische back-up uitzetten?") },
            text = { Text("Er worden geen nieuwe back-ups meer gemaakt. De bestanden die er al staan blijven staan.") },
            confirmButton = { TextButton(onClick = { backupOff = false; onAutoBackupOff() }) { Text("Uitzetten", color = NVictColors.Overdue) } },
            dismissButton = { TextButton(onClick = { backupOff = false }) { Text("Annuleren") } }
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

private const val LEGAL_URL = "https://www.nvict.nl/software/NVict_Auth/"

@Composable
private fun Line() {
    HorizontalDivider(color = NVictColors.Line)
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

/** Koppelen met de eigen server: adres, en óf een nieuwe koppeling (eerste toestel) óf de koppelcode van een ander toestel. */
@Composable
private fun SyncSetupDialog(sync: AuthViewModel.SyncUi, onConnect: (address: String, code: String) -> Unit, onClose: () -> Unit) {
    var address by rememberSaveable { mutableStateOf("") }
    var first by rememberSaveable { mutableStateOf(true) }
    var code by rememberSaveable { mutableStateOf("") }
    // Gelukt: het venster sluit vanzelf
    LaunchedEffect(sync.configured) { if (sync.configured) onClose() }
    val ready = address.isNotBlank() && (first || SyncKeys.isValid(code)) && !sync.busy
    AlertDialog(
        onDismissRequest = { if (!sync.busy) onClose() },
        title = { Text("Eigen server") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = address, onValueChange = { address = it }, label = { Text("Adres van de server (bijv. 192.168.1.50)") },
                    singleLine = true, enabled = !sync.busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth().clickable(enabled = !sync.busy) { first = true }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = first, onClick = { first = true }, enabled = !sync.busy)
                    Text("Dit is het eerste toestel (nieuwe koppeling)", color = NVictColors.Text)
                }
                Row(Modifier.fillMaxWidth().clickable(enabled = !sync.busy) { first = false }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = !first, onClick = { first = false }, enabled = !sync.busy)
                    Text("Ik heb een koppelcode van een ander toestel", color = NVictColors.Text)
                }
                if (!first) {
                    OutlinedTextField(
                        value = code, onValueChange = { code = it }, label = { Text("Koppelcode") },
                        singleLine = true, enabled = !sync.busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, capitalization = KeyboardCapitalization.Characters),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (sync.status.isNotEmpty() && (sync.busy || sync.problem)) {
                    Text(sync.status, color = if (sync.problem) NVictColors.Overdue else NVictColors.TextSecondary, fontSize = 13.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConnect(address, if (first) "" else code) }, enabled = ready) { Text("Koppelen") } },
        dismissButton = { TextButton(onClick = onClose, enabled = !sync.busy) { Text("Annuleren") } }
    )
}
