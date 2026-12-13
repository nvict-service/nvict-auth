package nl.nvict.auth.ui

import nl.nvict.auth.core.tr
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
        AppHeader(tr("Instellingen", "Settings"), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {

            SectionTitle(tr("Beveiliging", "Security"))
            AppCard {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Openen met vingerafdruk", "Open with fingerprint"), color = NVictColors.Text, modifier = Modifier.weight(1f))
                        InfoButton(tr("Openen met vingerafdruk", "Open with fingerprint"), tr("Staat dit uit, dan open je de kluis alleen met de code. De code blijft altijd werken als reserve.", "If this is off, you only open the vault with the code. The code always keeps working as a fallback."))
                        Switch(checked = state.bioEnabled, onCheckedChange = { if (it) onBioOn() else onBioOff() })
                    }
                    Line()
                    LinkRow(tr("Code wijzigen", "Change code")) { changingCode = true }
                    Line()
                    ChoiceRow(
                        tr("Vergrendelen", "Lock"), state.lockDelay,
                        listOf(0 to tr("Zodra de app sluit", "As soon as the app closes"), 60 to tr("Na 1 minuut", "After 1 minute"), 300 to tr("Na 5 minuten", "After 5 minutes")),
                        onLockDelay
                    )
                    Line()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Kluis wissen na ${AuthViewModel.WIPE_AFTER_CODES} foute codes", "Wipe vault after ${AuthViewModel.WIPE_AFTER_CODES} wrong codes"), color = NVictColors.Text, modifier = Modifier.weight(1f))
                        InfoButton(
                            tr("Kluis wissen na foute codes", "Wipe vault after wrong codes"),
                            tr("Wist alleen de kluis op dit toestel; wat gesynchroniseerd is blijft bestaan. Kan daarom alleen aan als synchroniseren is ingesteld.", "Only wipes the vault on this device; what has been synced stays. That is why it can only be turned on when sync is set up.")
                        )
                        Switch(
                            checked = state.wipeAfter > 0,
                            enabled = sync.configured || state.wipeAfter > 0,
                            onCheckedChange = { if (it) confirmWipe = true else onWipeAfter(0) }
                        )
                    }
                    Line()
                    ChoiceRow(
                        tr("Gekopieerde code wissen", "Clear copied code"), state.clipSeconds,
                        listOf(30 to tr("Na 30 seconden", "After 30 seconds"), 60 to tr("Na 1 minuut", "After 1 minute"), 0 to tr("Niet", "Never")),
                        onClipSeconds
                    )
                }
            }

            SectionTitle(
                tr("Synchroniseren", "Sync"),
                tr("Dezelfde codes op je telefoon en pc.\n\nVia een map: kies een map die op al je toestellen wordt bijgehouden, ", "The same codes on your phone and PC.\n\nThrough a folder: choose a folder that is kept up to date on all your devices, ") +
                    tr("bijvoorbeeld van OneDrive, Google Drive of Synology Drive, en een wachtwoord. NVict Auth zet daar één versleuteld ", "for example from OneDrive, Google Drive or Synology Drive, and a password. NVict Auth puts one encrypted ") +
                    tr("bestand in; zonder het wachtwoord is het niet te lezen. Op je andere toestel kies je dezelfde map en hetzelfde ", "file there; without the password it cannot be read. On your other device you choose the same folder and the same ") +
                    tr("wachtwoord.\n\nEigen server: voor wie de server van NVict Auth op een eigen NAS heeft staan. Werkt alleen op je ", "password.\n\nOwn server: for those who run the NVict Auth server on their own NAS. Only works on your ") +
                    tr("thuisnetwerk of via VPN.\n\nOnderweg werken je codes gewoon; wijzigingen gaan mee zodra de map of de server ", "home network or through VPN.\n\nOn the road your codes simply work; changes are synced as soon as the folder or the server ") +
                    tr("weer bereikbaar is.", "can be reached again.")
            )
            AppCard {
                Column {
                    if (sync.configured) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(if (sync.folder.isNotEmpty()) tr("Via de map ${sync.folder}", "Through the folder ${sync.folder}") else tr("Eigen server ${sync.url}", "Own server ${sync.url}"), color = NVictColors.Text)
                            if (sync.status.isNotEmpty()) {
                                Text(
                                    if (sync.busy) tr("Bezig met synchroniseren…", "Syncing…") else sync.status,
                                    color = if (sync.problem) NVictColors.Overdue else NVictColors.TextMuted, fontSize = 12.sp
                                )
                            }
                        }
                        Line()
                        LinkRow(tr("Nu synchroniseren", "Sync now")) { onSyncNow() }
                        if (sync.folder.isEmpty()) {
                            Line()
                            LinkRow(tr("Koppelcode tonen", "Show pairing code")) { showPairCode = true }
                        }
                        Line()
                        LinkRow(tr("Synchronisatie uitzetten", "Turn sync off")) { syncOff = true }
                    } else {
                        LinkRow(tr("Via een map", "Through a folder"), tr("OneDrive, Google Drive, Synology Drive of een andere map", "OneDrive, Google Drive, Synology Drive or another folder")) {
                            onPickBackupFolder { picked -> if (picked != null) syncFolder = picked }
                        }
                        if (sync.status.isNotEmpty() && sync.problem && !syncSetup) {
                            Text(sync.status, color = NVictColors.Overdue, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
                        }
                        Line()
                        LinkRow(tr("Eigen server (geavanceerd)", "Own server (advanced)")) { syncSetup = true }
                    }
                }
            }

            SectionTitle(
                "Back-up",
                tr("Een back-up is een versleuteld bestand met een eigen wachtwoord. Bewaar hem buiten je telefoon. ", "A backup is an encrypted file with its own password. Keep it somewhere other than your phone. ") +
                    tr("Zonder back-up ben je bij een kapotte of verloren telefoon al je codes kwijt.\n\n", "Without a backup you lose all your codes when your phone breaks or gets lost.\n\n") +
                    tr("Automatische back-up: kies één keer een map en een wachtwoord; daarna maakt de app na elke wijziging zelf een back-up ", "Automatic backup: choose a folder and a password once; after that the app makes a backup itself after every change ") +
                    tr("(één bestand per dag, de laatste 10 blijven bewaard).\n\n", "(one file per day, the last 10 are kept).\n\n") +
                    tr("Terugzetten of importeren kan met een back-up van NVict Auth of een tekstbestand met otpauth-regels.", "You can restore or import a backup of NVict Auth or a text file with otpauth lines.")
            )
            AppCard {
                Column {
                    LinkRow(
                        tr("Back-up maken", "Make backup"),
                        when {
                            state.vault.visible.isEmpty() -> null
                            state.backedUp == null -> tr("Nog geen back-upbestand gemaakt", "No backup file made yet")
                            state.notBackedUp == 0 -> tr("Alle codes staan in je laatste back-upbestand", "All codes are in your last backup file")
                            state.notBackedUp == 1 -> tr("1 code staat nog niet in een back-upbestand", "1 code is not in a backup file yet")
                            else -> tr("${state.notBackedUp} codes staan nog niet in een back-upbestand", "${state.notBackedUp} codes are not in a backup file yet")
                        }
                    ) { exporting = true }
                    Line()
                    if (auto.enabled) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(tr("Automatische back-up staat aan", "Automatic backup is on"), color = NVictColors.Text)
                            Text(tr("Map: ${auto.folder}", "Folder: ${auto.folder}"), color = NVictColors.TextMuted, fontSize = 12.sp)
                            if (auto.status.isNotEmpty()) {
                                Text(auto.status, color = if (auto.problem) NVictColors.Overdue else NVictColors.TextMuted, fontSize = 12.sp)
                            }
                            TextButton(onClick = onAutoBackupNow, enabled = !auto.busy) { Text(if (auto.busy) tr("Bezig…", "Busy…") else tr("Nu een back-up maken", "Make a backup now")) }
                            Row {
                                TextButton(onClick = { onPickBackupFolder { folder -> if (folder != null) backupFolder = folder } }) { Text(tr("Andere map", "Other folder")) }
                                TextButton(onClick = { backupOff = true }) { Text(tr("Uitzetten", "Turn off"), color = NVictColors.Overdue) }
                            }
                        }
                    } else {
                        LinkRow(tr("Automatische back-up instellen", "Set up automatic backup")) { onPickBackupFolder { folder -> if (folder != null) backupFolder = folder } }
                    }
                    Line()
                    LinkRow(tr("Back-up terugzetten of importeren", "Restore or import a backup")) { onImport() }
                }
            }
            AppearanceSection()

            SectionTitle(
                tr("Over", "About"),
                tr("De codes staan versleuteld op dit toestel. De app maakt alleen verbinding met een eigen server op je ", "The codes are stored encrypted on this device. The app only connects to your own server on your ") +
                    tr("thuisnetwerk, en alleen als je dat zelf hebt ingesteld. Er gaat niets naar NVict of naar anderen.", "home network, and only if you set that up yourself. Nothing goes to NVict or to anyone else.")
            )
            AppCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("NVict Auth $version", "NVict Auth $version"), color = NVictColors.Text)
                    val count = state.vault.visible.size
                    Text(if (count == 1) tr("1 code in de kluis", "1 code in the vault") else tr("$count codes in de kluis", "$count codes in the vault"), color = NVictColors.TextMuted, fontSize = 13.sp)
                }
            }
            // De teksten staan op de website; ze openen in de browser (de app zelf gaat niet het internet op)
            val links = LocalUriHandler.current
            AppCard(Modifier.padding(top = 8.dp)) {
                Column {
                    LinkRow(tr("Privacyverklaring", "Privacy statement")) { runCatching { links.openUri(LEGAL_URL + tr("privacy.html", "privacy_en.html")) } }
                    Line()
                    LinkRow("Disclaimer") { runCatching { links.openUri(LEGAL_URL + tr("disclaimer.html", "disclaimer_en.html")) } }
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
            title = { Text(tr("Kluis wissen na foute codes?", "Wipe vault after wrong codes?")) },
            text = {
                Text(
                    tr("Na ${AuthViewModel.WIPE_AFTER_CODES} foute codes achter elkaar wordt de kluis op dit toestel gewist. Wat gesynchroniseerd is blijft ", "After ${AuthViewModel.WIPE_AFTER_CODES} wrong codes in a row the vault on this device is wiped. What has been synced ") +
                        tr("bestaan, maar is alleen terug te halen met het wachtwoord van de map of de koppelcode van je eigen server. ", "stays, but can only be brought back with the password of the folder or the pairing code of your own server. ") +
                        tr("Noteer dat dus ergens buiten je telefoon, of zorg dat er een tweede toestel meedoet. Zonder dat en zonder ", "So write that down somewhere other than your phone, or make sure a second device takes part. Without that and without ") +
                        tr("back-upbestand ben je na het wissen alles kwijt.", "a backup file you lose everything after the wipe.")
                )
            },
            confirmButton = { TextButton(onClick = { confirmWipe = false; onWipeAfter(AuthViewModel.WIPE_AFTER_CODES) }) { Text(tr("Aanzetten", "Turn on"), color = NVictColors.Overdue) } },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text(tr("Annuleren", "Cancel")) } }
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
            title = { Text(tr("Koppelcode", "Pairing code")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectionContainer {
                        Text(SyncKeys.format(sync.code), color = NVictColors.Cyan, fontFamily = FontFamily.Monospace, fontSize = 18.sp)
                    }
                    Text(
                        tr("Vul deze code in op het andere toestel, samen met het adres van de server. Wie deze code heeft én bij ", "Enter this code on the other device, together with the address of the server. Whoever has this code and can reach ") +
                            tr("je server kan, kan je codes lezen: deel hem met niemand.", "your server can read your codes: do not share it with anyone."),
                        color = NVictColors.TextSecondary, fontSize = 13.sp
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showPairCode = false }) { Text(tr("Sluiten", "Close")) } }
        )
    }

    if (syncOff) {
        AlertDialog(
            onDismissRequest = { syncOff = false },
            title = { Text(tr("Synchronisatie uitzetten?", "Turn sync off?")) },
            text = { Text(tr("Dit toestel synchroniseert dan niet meer. De codes blijven op dit toestel staan, en ook in de map of op de server en op je andere toestellen.", "This device will no longer sync. The codes stay on this device, and also in the folder or on the server and on your other devices.")) },
            confirmButton = { TextButton(onClick = { syncOff = false; onSyncOff() }) { Text(tr("Uitzetten", "Turn off"), color = NVictColors.Overdue) } },
            dismissButton = { TextButton(onClick = { syncOff = false }) { Text(tr("Annuleren", "Cancel")) } }
        )
    }

    syncFolder?.let { folder ->
        PasswordDialog(
            title = tr("Synchroniseren via een map", "Sync through a folder"),
            text = tr("Kies het wachtwoord voor het bestand in deze map, of vul het wachtwoord in dat je op je andere toestel al ", "Choose the password for the file in this folder, or enter the password you already chose on your other ") +
                tr("koos. Je hebt het op elk toestel één keer nodig; daarna onthoudt de app het versleuteld in de kluis. Bewaar het ", "device. You need it once on every device; after that the app remembers it encrypted in the vault. Keep it ") +
                tr("goed: zonder dit wachtwoord is het bestand niet te lezen.", "safe: without this password the file cannot be read."),
            confirm = tr("Instellen", "Set up"),
            repeat = true,
            busy = false,
            minLength = 8,
            onConfirm = { password -> syncFolder = null; onFolderSync(folder, password) },
            onCancel = { syncFolder = null }
        )
    }

    backupFolder?.let { folder ->
        PasswordDialog(
            title = tr("Automatische back-up", "Automatic backup"),
            text = tr("Kies het wachtwoord voor de automatische back-ups. Je hebt het nodig om een back-up terug te zetten, dus ", "Choose the password for the automatic backups. You need it to restore a backup, so ") +
                tr("bewaar het goed. De app onthoudt het versleuteld in de kluis en vraagt er niet meer om. Er komt één bestand ", "keep it safe. The app remembers it encrypted in the vault and does not ask for it again. There is one file ") +
                tr("per dag met wijzigingen; de laatste 10 blijven bewaard.", "per day with changes; the last 10 are kept."),
            confirm = tr("Aanzetten", "Turn on"),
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
            title = { Text(tr("Automatische back-up uitzetten?", "Turn automatic backup off?")) },
            text = { Text(tr("Er worden geen nieuwe back-ups meer gemaakt. De bestanden die er al staan blijven staan.", "No new backups will be made. The files that are already there stay.")) },
            confirmButton = { TextButton(onClick = { backupOff = false; onAutoBackupOff() }) { Text(tr("Uitzetten", "Turn off"), color = NVictColors.Overdue) } },
            dismissButton = { TextButton(onClick = { backupOff = false }) { Text(tr("Annuleren", "Cancel")) } }
        )
    }

    if (exporting) {
        PasswordDialog(
            title = tr("Back-up maken", "Make backup"),
            text = tr("Kies een wachtwoord voor dit back-upbestand. Je hebt het nodig om de back-up terug te zetten; ", "Choose a password for this backup file. You need it to restore the backup; ") +
                tr("het mag hetzelfde zijn als je code, maar een langer wachtwoord is veiliger.", "it may be the same as your code, but a longer password is safer."),
            confirm = tr("Verder", "Continue"),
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
        first.isNotEmpty() && first.length < MIN_CODE_LENGTH -> tr("Minstens $MIN_CODE_LENGTH tekens", "At least $MIN_CODE_LENGTH characters")
        second.isNotEmpty() && first != second -> tr("De twee nieuwe codes zijn niet gelijk", "The two new codes are not the same")
        else -> null
    }
    val ready = old.isNotEmpty() && first.length >= MIN_CODE_LENGTH && first == second && !busy
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(tr("Code wijzigen", "Change code")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SecretField(old, { old = it }, tr("Huidige code", "Current code"), enabled = !busy)
                SecretField(first, { first = it }, tr("Nieuwe code", "New code"), enabled = !busy)
                SecretField(second, { second = it }, tr("Nieuwe code nog een keer", "New code once more"), enabled = !busy)
                if (problem != null) Text(problem, color = NVictColors.Overdue, fontSize = 13.sp)
                if (busy) Text(tr("Even geduld…", "One moment…"), color = NVictColors.TextSecondary, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { sent = true; onConfirm(old, first) }, enabled = ready) { Text(tr("Wijzigen", "Change")) } },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text(tr("Annuleren", "Cancel")) } }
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
        title = { Text(tr("Eigen server", "Own server")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = address, onValueChange = { address = it }, label = { Text(tr("Adres van de server (bijv. 192.168.1.50)", "Address of the server (e.g. 192.168.1.50)")) },
                    singleLine = true, enabled = !sync.busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth().clickable(enabled = !sync.busy) { first = true }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = first, onClick = { first = true }, enabled = !sync.busy)
                    Text(tr("Dit is het eerste toestel (nieuwe koppeling)", "This is the first device (new pairing)"), color = NVictColors.Text)
                }
                Row(Modifier.fillMaxWidth().clickable(enabled = !sync.busy) { first = false }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = !first, onClick = { first = false }, enabled = !sync.busy)
                    Text(tr("Ik heb een koppelcode van een ander toestel", "I have a pairing code from another device"), color = NVictColors.Text)
                }
                if (!first) {
                    OutlinedTextField(
                        value = code, onValueChange = { code = it }, label = { Text(tr("Koppelcode", "Pairing code")) },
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
        confirmButton = { TextButton(onClick = { onConnect(address, if (first) "" else code) }, enabled = ready) { Text(tr("Koppelen", "Pair")) } },
        dismissButton = { TextButton(onClick = onClose, enabled = !sync.busy) { Text(tr("Annuleren", "Cancel")) } }
    )
}
