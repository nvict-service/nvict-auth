package nl.nvict.auth.desktop.ui

import nl.nvict.auth.core.tr
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.nvict.auth.core.Algorithm
import nl.nvict.auth.core.Appearance
import nl.nvict.auth.core.Base32
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.Group
import nl.nvict.auth.core.OtpAuth
import nl.nvict.auth.core.SyncKeys
import nl.nvict.auth.core.Totp
import nl.nvict.auth.core.Vault
import nl.nvict.auth.desktop.AppDir
import nl.nvict.auth.desktop.AuthModel
import nl.nvict.auth.desktop.CodeRule
import nl.nvict.auth.desktop.IdpClient
import nl.nvict.auth.desktop.IdpLink
import nl.nvict.auth.desktop.Qr
import nl.nvict.auth.desktop.Updates

/** Code toevoegen of bewerken. Bij een bestaande code is de sleutel alleen te bekijken. */
@Composable
fun EditDialog(
    original: Entry,
    isNew: Boolean,
    groups: List<Group>,
    host: Host,
    onSave: (Entry) -> Unit,
    onCancel: () -> Unit
) {
    var issuer by remember { mutableStateOf(original.issuer) }
    var account by remember { mutableStateOf(original.account) }
    var secret by remember { mutableStateOf(original.secret) }
    var groupId by remember { mutableStateOf(original.groupId) }
    var icon by remember { mutableStateOf(original.icon) }
    var digits by remember { mutableStateOf(original.digits) }
    var period by remember { mutableStateOf(original.period.toString()) }
    var algorithm by remember { mutableStateOf(original.algorithm) }
    var note by remember { mutableStateOf(original.note) }
    var clientId by remember { mutableStateOf(original.clientId) }
    var clientName by remember { mutableStateOf(original.clientName) }
    var favorite by remember { mutableStateOf(original.favorite) }
    var advanced by remember { mutableStateOf(original.digits != 6 || original.period != 30 || original.algorithm != Algorithm.SHA1) }
    var showSecret by remember { mutableStateOf(isNew && original.secret.isEmpty()) }
    var symbolPicker by remember { mutableStateOf(false) }
    var clientPicker by remember { mutableStateOf(false) }
    val withClient = remember { AppDir.hasIdpLite || original.clientId.isNotEmpty() }
    var error by remember { mutableStateOf<String?>(null) }

    val preview = original.copy(issuer = issuer, account = account, icon = icon)

    fun save() {
        val periodValue = period.trim().toIntOrNull()
        error = when {
            issuer.isBlank() && account.isBlank() -> tr("Vul de naam van de dienst of het account in", "Enter the name of the service or the account")
            !Base32.isValid(secret) -> tr("De sleutel is niet geldig (alleen letters A–Z en cijfers 2–7)", "The key is not valid (only letters A–Z and digits 2–7)")
            periodValue == null || periodValue !in 5..300 -> tr("De tijd per code moet tussen 5 en 300 seconden zijn", "The time per code must be between 5 and 300 seconds")
            else -> null
        }
        if (error == null && periodValue != null) {
            onSave(
                original.copy(
                    issuer = issuer.trim(), account = account.trim(), secret = Base32.normalize(secret),
                    groupId = groupId, icon = icon, note = note.trim(),
                    clientId = clientId.trim(), clientName = clientName.trim(), favorite = favorite,
                    digits = digits, period = periodValue, algorithm = algorithm
                )
            )
        }
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(if (isNew) tr("Code toevoegen", "Add code") else tr("Code bewerken", "Edit code")) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EntryIcon(preview, 44.dp)
                    GapW(12.dp)
                    TextButton(onClick = { icon = "" }) { Text("Letter") }
                    TextButton(onClick = { symbolPicker = true }) { Text(tr("Symbool", "Symbol")) }
                    TextButton(onClick = {
                        host.pickFile(tr("Afbeelding als logo", "Image as logo"), "*.png;*.jpg;*.jpeg;*.bmp;*.gif")?.let { file ->
                            val made = IconImages.fromFile(file)
                            if (made == null) error = tr("Deze afbeelding is niet te lezen", "This image cannot be read") else icon = made
                        }
                    }) { Text(tr("Afbeelding…", "Image…")) }
                }
                OutlinedTextField(issuer, { issuer = it }, label = { Text(tr("Dienst (bijvoorbeeld Microsoft)", "Service (for example Microsoft)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(account, { account = it }, label = { Text(tr("Account (bijvoorbeeld e-mailadres)", "Account (for example email address)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = secret,
                        onValueChange = { if (isNew) secret = it },
                        readOnly = !isNew,
                        label = { Text(tr("Sleutel", "Key")) },
                        singleLine = true,
                        visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showSecret = !showSecret }) { Text(if (showSecret) tr("Verbergen", "Hide") else tr("Tonen", "Show")) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Groep", "Group"), color = NVictColors.TextSecondary, fontSize = 14.sp, modifier = Modifier.width(90.dp))
                    Choice(
                        current = groupId, options = listOf("") + groups.map { it.id },
                        label = { id -> groups.firstOrNull { it.id == id }?.name ?: tr("Geen groep", "No group") }, onPick = { groupId = it }
                    )
                    GapW(16.dp)
                    Checkbox(checked = favorite, onCheckedChange = { favorite = it })
                    Text(tr("Vastzetten bovenaan", "Pin to the top"), color = NVictColors.Text, fontSize = 14.sp)
                }
                // Alleen als IDP lite op deze pc in gebruik is; een klant die al gekoppeld is blijft te zien
                if (withClient) {
                    SectionTitle(tr("Klant (IDP lite)", "Client (IDP lite)"))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(clientName, { clientName = it }, label = { Text(tr("Klant", "Client")) }, singleLine = true, modifier = Modifier.weight(1f))
                        GapW(8.dp)
                        OutlinedTextField(clientId, { clientId = it }, label = { Text("Klant-id") }, singleLine = true, modifier = Modifier.width(130.dp))
                    }
                    Row {
                        TextButton(onClick = { clientPicker = true }) { Text(tr("Kiezen uit IDP lite…", "Choose from IDP lite…")) }
                        if (clientId.isNotBlank() || clientName.isNotBlank()) {
                            TextButton(onClick = { clientId = ""; clientName = "" }) { Text(tr("Geen klant", "No client")) }
                        }
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text(tr("Notitie", "Note")) }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) tr("Minder instellingen", "Fewer settings") else tr("Meer instellingen", "More settings")) }
                if (advanced) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Choice(current = digits, options = Totp.DIGIT_CHOICES, label = { tr("$it cijfers", "$it digits") }, onPick = { digits = it })
                        Choice(current = algorithm, options = Algorithm.entries.toList(), label = { it.name }, onPick = { algorithm = it })
                        OutlinedTextField(period, { period = it.filter { c -> c.isDigit() }.take(3) }, label = { Text(tr("Seconden", "Seconds")) }, singleLine = true, modifier = Modifier.width(120.dp))
                    }
                    Hint(tr("Laat dit staan zoals het is, tenzij de dienst iets anders opgeeft.", "Leave this as it is, unless the service says otherwise."))
                }
                if (error != null) Text(error ?: "", color = NVictColors.Overdue, fontSize = 13.sp)
            }
        },
        confirmButton = { Button(onClick = { save() }) { Text(tr("Opslaan", "Save")) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Annuleren", "Cancel")) } }
    )

    if (symbolPicker) {
        AlertDialog(
            onDismissRequest = { symbolPicker = false },
            title = { Text(tr("Symbool kiezen", "Choose symbol")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ICON_SYMBOLS.chunked(6).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { symbol ->
                                Box(
                                    Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(NVictColors.SurfaceHigh)
                                        .clickable { icon = "e:$symbol"; symbolPicker = false },
                                    contentAlignment = Alignment.Center
                                ) { Text(symbol, fontSize = 22.sp) }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { symbolPicker = false }) { Text(tr("Annuleren", "Cancel")) } }
        )
    }
    if (clientPicker) {
        ClientPickDialog(
            current = clientId,
            onPick = { id, name -> clientId = id; clientName = name; clientPicker = false },
            onCancel = { clientPicker = false }
        )
    }
}

/** QR-code van een code, om hem op een ander toestel te scannen. */
@Composable
fun QrDialog(entry: Entry, onClose: () -> Unit) {
    val image = remember(entry.id) { runCatching { Qr.encode(OtpAuth.toUri(entry)).toComposeImageBitmap() }.getOrNull() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(entry.title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (image != null) Image(image, contentDescription = tr("QR-code", "QR code"), modifier = Modifier.size(300.dp).clip(RoundedCornerShape(8.dp)))
                else Text(tr("De QR-code is niet te maken", "The QR code cannot be made"), color = NVictColors.Overdue)
                Gap(10.dp)
                Hint(tr("Wie deze QR-code scant, krijgt dezelfde codes. Laat hem alleen zien als je de code wilt overzetten.", "Whoever scans this QR code gets the same codes. Only show it when you want to move the code."))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Sluiten", "Close")) } }
    )
}

@Composable
fun GroupPickDialog(groups: List<Group>, current: String, onPick: (String) -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(tr("Naar groep", "To group")) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                PickRow(tr("Geen groep", "No group"), selected = groups.none { it.id == current }) { onPick("") }
                groups.forEach { g -> PickRow(g.name, selected = g.id == current) { onPick(g.id) } }
                if (groups.isEmpty()) Hint(tr("Er zijn nog geen groepen. Maak ze links onderin via Groepen beheren.", "There are no groups yet. Make them at the bottom left through Manage groups."))
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Annuleren", "Cancel")) } }
    )
}

/** Klant kiezen uit IDP lite (draait op deze pc). Er gaat niets van NVict Auth naar IDP lite. */
@Composable
fun ClientPickDialog(current: String, onPick: (id: String, name: String) -> Unit, onCancel: () -> Unit) {
    var attempt by remember { mutableStateOf(0) }
    val loaded by produceState<Result<List<IdpClient>>?>(null, attempt) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { IdpLink.clients() } }
    }
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(tr("Klant kiezen", "Choose client")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val result = loaded
                when {
                    result == null -> Text(tr("Klanten ophalen uit IDP lite…", "Getting clients from IDP lite…"), color = NVictColors.TextSecondary, fontSize = 14.sp)
                    result.isFailure -> {
                        Text(result.exceptionOrNull()?.message ?: tr("IDP lite is niet bereikbaar.", "IDP lite cannot be reached."), color = NVictColors.Overdue, fontSize = 14.sp)
                        Hint(tr("Je kunt de klant en het Klant-id ook zelf invullen in het venster van de code.", "You can also enter the client and the client ID yourself in the window of the code."))
                        OutlinedButton(onClick = { attempt++ }) { Text(tr("Opnieuw proberen", "Try again")) }
                    }
                    else -> {
                        val all = result.getOrDefault(emptyList())
                        OutlinedTextField(query, { query = it }, label = { Text(tr("Zoeken op naam, plaats of Klant-id", "Search by name, town or client ID")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
                        val found = all.filter { c ->
                            val text = (c.name + " " + c.city + " " + c.id).lowercase()
                            words.all { it in text }
                        }.distinctBy { it.id + "|" + it.name }.take(200)
                        if (all.isEmpty()) Text(tr("IDP lite heeft geen contacten met een Klant-id.", "IDP lite has no contacts with a client ID."), color = NVictColors.TextSecondary, fontSize = 14.sp)
                        LazyColumn(Modifier.height(340.dp)) {
                            items(found, key = { it.id + "|" + it.name }) { c ->
                                PickRow(c.name, listOf(c.id, c.city).filter { it.isNotBlank() }.joinToString(" · "), selected = c.id == current) { onPick(c.id, c.name) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { if (current.isNotBlank()) TextButton(onClick = { onPick("", "") }) { Text(tr("Geen klant", "No client")) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Annuleren", "Cancel")) } }
    )
}

/** Groepen beheren: toevoegen, hernoemen, kleur, volgorde, verwijderen. */
@Composable
fun GroupsDialog(vault: Vault, model: AuthModel, onClose: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Group?>(null) }
    fun add() {
        val name = newName.trim()
        if (name.isEmpty()) return
        model.change { v, t -> v.saveGroup(Group(name = name), t) }
        newName = ""
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Groepen", "Groups")) },
        text = {
            Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newName, { newName = it }, label = { Text(tr("Nieuwe groep", "New group")) }, singleLine = true, modifier = Modifier.weight(1f))
                    GapW(8.dp)
                    Button(onClick = { add() }, enabled = newName.isNotBlank()) { Text(tr("Toevoegen", "Add")) }
                }
                vault.visibleGroups.forEach { group ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NVictColors.SurfaceHigh).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(group.color, 12.dp)
                            GapW(10.dp)
                            Column(Modifier.weight(1f)) {
                                Text(group.name, color = NVictColors.Text, fontSize = 14.sp)
                                val count = vault.inGroup(group.id).size
                                Text(if (count == 1) tr("1 code", "1 code") else "$count codes", color = NVictColors.TextMuted, fontSize = 12.sp)
                            }
                            TextButton(onClick = { model.change { v, t -> v.moveGroup(group.id, true, t) } }) { Text("▲") }
                            TextButton(onClick = { model.change { v, t -> v.moveGroup(group.id, false, t) } }) { Text("▼") }
                            TextButton(onClick = {
                                if (editing == group.id) editing = null else { editing = group.id; editName = group.name }
                            }) { Text(if (editing == group.id) tr("Klaar", "Done") else tr("Wijzigen", "Change")) }
                        }
                        if (editing == group.id) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(editName, { editName = it }, label = { Text(tr("Naam", "Name")) }, singleLine = true, modifier = Modifier.weight(1f))
                                GapW(8.dp)
                                TextButton(
                                    onClick = { val name = editName.trim(); model.change { v, t -> v.saveGroup(group.copy(name = name), t) } },
                                    enabled = editName.isNotBlank() && editName.trim() != group.name
                                ) { Text(tr("Opslaan", "Save")) }
                            }
                            Gap(6.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                GROUP_COLORS.forEach { argb ->
                                    Box(
                                        Modifier.size(24.dp).clip(CircleShape).background(Color(argb))
                                            .border(2.dp, if (group.color == argb) NVictColors.Title else Color.Transparent, CircleShape)
                                            .clickable { model.change { v, t -> v.saveGroup(group.copy(color = argb), t) } }
                                    )
                                }
                            }
                            TextButton(onClick = { deleting = group }) { Text(tr("Groep verwijderen", "Delete group"), color = NVictColors.Overdue) }
                        }
                    }
                }
                if (vault.visibleGroups.isEmpty()) Hint(tr("Nog geen groepen. Met groepen verdeel je de codes, bijvoorbeeld per soort of per klant.", "No groups yet. Groups divide the codes, for example by kind or by client."))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Sluiten", "Close")) } }
    )
    deleting?.let { group ->
        ConfirmDialog(
            tr("Groep verwijderen", "Delete group"), tr("De groep \"${group.name}\" gaat weg. De codes erin blijven bestaan, zonder groep.", "The group \"${group.name}\" is removed. The codes in it stay, without a group."), tr("Verwijderen", "Delete"),
            onConfirm = { model.change { v, t -> v.deleteGroup(group.id, t) }; deleting = null; editing = null },
            onCancel = { deleting = null }
        )
    }
}

@Composable
private fun SettingRow(title: String, info: String = "", status: String = "", control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = NVictColors.Text, fontSize = 14.sp)
            if (status.isNotEmpty()) Hint(status)
        }
        if (info.isNotEmpty()) InfoButton(title, info)
        GapW(12.dp)
        control()
    }
}

@Composable
fun SettingsDialog(state: AuthModel.UiState, model: AuthModel, host: Host, onClose: () -> Unit) {
    val sync = state.sync
    var changingCode by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var showPairCode by remember { mutableStateOf(false) }
    // Map die net gekozen is voor de automatische back-up; daarna volgt het wachtwoord
    var backupFolder by remember { mutableStateOf<java.io.File?>(null) }
    var confirmBackupOff by remember { mutableStateOf(false) }
    // Map die net gekozen is voor het synchroniseren; daarna volgt het wachtwoord
    var syncFolder by remember { mutableStateOf<java.io.File?>(null) }
    var ownServer by remember { mutableStateOf(false) }
    val auto = state.autoBackup
    var address by remember { mutableStateOf("") }
    var pairCode by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Instellingen", "Settings")) },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                SectionTitle(tr("Openen en vergrendelen", "Opening and locking"))
                when (state.helloAvailable) {
                    true -> SettingRow(
                        tr("Openen met Windows Hello", "Open with Windows Hello"),
                        info = tr("Vingerafdruk, gezicht of pincode van Windows. De code van de kluis blijft de reserve.", "Fingerprint, face or PIN of Windows. The code of the vault stays as the fallback.")
                    ) {
                        Switch(checked = state.helloEnabled, enabled = !state.busy, onCheckedChange = { if (it) model.enableHello() else model.disableHello() })
                    }
                    false -> SettingRow(
                        tr("Openen met Windows Hello", "Open with Windows Hello"),
                        info = tr("Stel Windows Hello eerst in bij Windows › Instellingen › Accounts › Aanmeldingsopties.", "First set up Windows Hello in Windows › Settings › Accounts › Sign-in options."),
                        status = tr("Niet ingesteld op deze pc", "Not set up on this PC")
                    ) {
                        if (state.helloEnabled) TextButton(onClick = { model.disableHello() }) { Text(tr("Uitzetten", "Turn off")) }
                    }
                    null -> SettingRow(tr("Openen met Windows Hello", "Open with Windows Hello"), status = tr("Bezig met controleren…", "Checking…")) {}
                }
                SettingRow(tr("Code van de kluis", "Code of the vault")) { OutlinedButton(onClick = { changingCode = true }) { Text(tr("Wijzigen", "Change")) } }
                SettingRow(tr("Vergrendelen zonder activiteit", "Lock when idle")) {
                    Choice(
                        current = state.lockMinutes, options = listOf(1, 5, 15, 60, 0),
                        label = { if (it == 0) tr("Niet", "Never") else if (it == 1) tr("Na 1 minuut", "After 1 minute") else tr("Na $it minuten", "After $it minutes") }, onPick = { model.setLockMinutes(it) }
                    )
                }
                SettingRow(tr("Vergrendelen bij minimaliseren", "Lock when minimised")) {
                    Switch(checked = state.lockOnMinimize, onCheckedChange = { model.setLockOnMinimize(it) })
                }
                SettingRow(tr("Verbergen voor schermopnames", "Hide from screen captures"), info = tr("Het venster is niet te zien in schermafbeeldingen, opnames en gedeelde schermen.", "The window cannot be seen in screenshots, recordings and shared screens.")) {
                    Switch(checked = state.hideFromCapture, onCheckedChange = { model.setHideFromCapture(it) })
                }
                SettingRow(
                    tr("Kluis wissen na ${AuthModel.WIPE_AFTER_CODES} foute codes", "Wipe vault after ${AuthModel.WIPE_AFTER_CODES} wrong codes"),
                    info = tr("Alleen de kluis op deze pc; wat gesynchroniseerd is en back-ups blijven. Kan alleen aan als synchroniseren is ingesteld.", "Only the vault on this PC; what has been synced and backups stay. Can only be turned on when sync is set up.")
                ) {
                    Switch(
                        checked = state.wipeAfter > 0, enabled = sync.configured || state.wipeAfter > 0,
                        onCheckedChange = { if (it) confirmWipe = true else model.setWipeAfter(0) }
                    )
                }
                SettingRow(tr("Gekopieerde code wissen", "Clear copied code"), info = tr("De code verdwijnt na deze tijd van het klembord. Staat de klembordgeschiedenis van Windows (Win+V) aan, dan blijft hij daar wel staan.", "The code disappears from the clipboard after this time. If the clipboard history of Windows (Win+V) is on, it does stay there.")) {
                    Choice(
                        current = state.clipSeconds, options = listOf(30, 60, 0),
                        label = { if (it == 0) tr("Niet", "Never") else if (it == 60) tr("Na 1 minuut", "After 1 minute") else tr("Na $it seconden", "After $it seconds") }, onPick = { model.setClipSeconds(it) }
                    )
                }

                SectionTitle(
                    tr("Synchroniseren", "Sync"),
                    tr("Dezelfde codes op je telefoon en pc.\n\nVia een map: kies een map die op al je toestellen wordt bijgehouden, ", "The same codes on your phone and PC.\n\nThrough a folder: choose a folder that is kept up to date on all your devices, ") +
                        tr("bijvoorbeeld van OneDrive, Google Drive of Synology Drive, en een wachtwoord. NVict Auth zet daar één ", "for example from OneDrive, Google Drive or Synology Drive, and a password. NVict Auth puts one ") +
                        tr("versleuteld bestand in; zonder het wachtwoord is het niet te lezen. Op je andere toestel kies je dezelfde ", "encrypted file there; without the password it cannot be read. On your other device you choose the same ") +
                        tr("map en hetzelfde wachtwoord.\n\nEigen server: voor wie de server van NVict Auth op een eigen NAS heeft ", "folder and the same password.\n\nOwn server: for those who run the NVict Auth server on their own NAS ") +
                        tr("staan (alleen thuis of via VPN). Vul het adres in en de koppelcode van je telefoon (NVict Auth › ", "(only at home or through VPN). Enter the address and the pairing code of your phone (NVict Auth › ") +
                        tr("Instellingen › Synchroniseren › Koppelcode tonen); laat de koppelcode leeg als dit het eerste toestel is. ", "Settings › Sync › Show pairing code); leave the pairing code empty if this is the first device. ") +
                        tr("Wie de koppelcode heeft en bij de server kan, kan je codes lezen.", "Whoever has the pairing code and can reach the server can read your codes.")
                )
                if (sync.configured) {
                    Text(if (sync.folder.isNotEmpty()) tr("Via de map ${sync.folder}", "Through the folder ${sync.folder}") else tr("Eigen server ${sync.url}", "Own server ${sync.url}"), color = NVictColors.Text, fontSize = 14.sp)
                    if (sync.status.isNotEmpty()) Text(sync.status, color = if (sync.problem) NVictColors.Overdue else NVictColors.TextSecondary, fontSize = 13.sp)
                    if (showPairCode && sync.folder.isEmpty()) {
                        Gap(4.dp)
                        Text(SyncKeys.format(sync.code), color = NVictColors.Cyan, fontSize = 16.sp, fontFamily = FontFamily.Monospace)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { model.syncNow() }, enabled = !sync.busy) { Text(if (sync.busy) tr("Bezig…", "Busy…") else tr("Nu synchroniseren", "Sync now")) }
                        if (sync.folder.isEmpty()) {
                            TextButton(onClick = { showPairCode = !showPairCode }) { Text(if (showPairCode) tr("Koppelcode verbergen", "Hide pairing code") else tr("Koppelcode tonen", "Show pairing code")) }
                        }
                        TextButton(onClick = { confirmDisconnect = true }) { Text(tr("Uitzetten", "Turn off"), color = NVictColors.Overdue) }
                    }
                } else {
                    if (sync.status.isNotEmpty()) Text(sync.status, color = if (sync.problem) NVictColors.Overdue else NVictColors.TextSecondary, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { host.pickFolder(tr("Map voor het synchroniseren", "Folder for syncing"))?.let { syncFolder = it } }, enabled = !sync.busy) { Text(tr("Via een map…", "Through a folder…")) }
                        TextButton(onClick = { ownServer = !ownServer }, enabled = !sync.busy) { Text(if (ownServer) tr("Eigen server verbergen", "Hide own server") else tr("Eigen server (geavanceerd)…", "Own server (advanced)…")) }
                    }
                    if (ownServer) {
                        OutlinedTextField(address, { address = it }, label = { Text(tr("Adres van de server (bijvoorbeeld 192.168.1.50)", "Address of the server (for example 192.168.1.50)")) }, singleLine = true, enabled = !sync.busy, modifier = Modifier.fillMaxWidth())
                        Gap(6.dp)
                        OutlinedTextField(pairCode, { pairCode = it }, label = { Text(tr("Koppelcode (20 tekens)", "Pairing code (20 characters)")) }, singleLine = true, enabled = !sync.busy, modifier = Modifier.fillMaxWidth())
                        Gap(6.dp)
                        Button(onClick = { model.syncConnect(address, pairCode) }, enabled = !sync.busy && address.isNotBlank()) { Text(if (sync.busy) tr("Bezig…", "Busy…") else tr("Koppelen", "Pair")) }
                    }
                }

                SectionTitle(
                    "Back-up",
                    tr("Een back-up is een versleuteld bestand met een eigen wachtwoord. Bewaar hem buiten deze pc.\n\n", "A backup is an encrypted file with its own password. Keep it somewhere other than this PC.\n\n") +
                        tr("Automatisch: kies één keer een map en een wachtwoord; daarna maakt het programma na elke wijziging zelf een back-up ", "Automatic: choose a folder and a password once; after that the program makes a backup itself after every change ") +
                        tr("(één bestand per dag, de laatste 10 blijven bewaard).", "(one file per day, the last 10 are kept).")
                )
                Text(
                    when {
                        state.vault.visible.isEmpty() -> tr("Er staan nog geen codes in de kluis.", "There are no codes in the vault yet.")
                        state.backedUp == null -> tr("Er is op deze pc nog geen back-upbestand gemaakt.", "No backup file has been made on this PC yet.")
                        state.notBackedUp == 0 -> tr("Alle codes staan in het laatste back-upbestand van deze pc.", "All codes are in the last backup file of this PC.")
                        state.notBackedUp == 1 -> tr("1 code staat nog niet in een back-upbestand van deze pc.", "1 code is not in a backup file of this PC yet.")
                        else -> tr("${state.notBackedUp} codes staan nog niet in een back-upbestand van deze pc.", "${state.notBackedUp} codes are not in a backup file of this PC yet.")
                    },
                    color = NVictColors.TextSecondary, fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { exporting = true }, enabled = state.vault.visible.isNotEmpty() && !state.busy) { Text(tr("Back-up maken…", "Make backup…")) }
                    TextButton(onClick = { host.pickFile(tr("Back-up of tekstbestand met codes", "Backup or text file with codes"), null)?.let { model.importFile(it) } }) { Text(tr("Terugzetten of importeren…", "Restore or import…")) }
                }

                Gap(6.dp)
                if (auto.enabled) {
                    Text(tr("Automatische back-up staat aan", "Automatic backup is on"), color = NVictColors.Text, fontSize = 14.sp)
                    Text(tr("Map: ${auto.folder}", "Folder: ${auto.folder}"), color = NVictColors.TextSecondary, fontSize = 13.sp)
                    if (auto.status.isNotEmpty()) Text(auto.status, color = if (auto.problem) NVictColors.Overdue else NVictColors.TextSecondary, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { model.autoBackupNow() }, enabled = !auto.busy) { Text(if (auto.busy) tr("Bezig…", "Busy…") else tr("Nu een back-up maken", "Make a backup now")) }
                        TextButton(onClick = { host.pickFolder(tr("Map voor de automatische back-up", "Folder for the automatic backup"))?.let { backupFolder = it } }) { Text(tr("Andere map…", "Other folder…")) }
                        TextButton(onClick = { confirmBackupOff = true }) { Text(tr("Uitzetten", "Turn off"), color = NVictColors.Overdue) }
                    }
                } else {
                    TextButton(onClick = { host.pickFolder(tr("Map voor de automatische back-up", "Folder for the automatic backup"))?.let { backupFolder = it } }) { Text(tr("Automatische back-up instellen…", "Set up automatic backup…")) }
                }

                SectionTitle(tr("Uiterlijk", "Appearance"))
                val look = state.look
                SettingRow(tr("Thema", "Theme")) {
                    Choice(
                        current = look.theme, options = Appearance.THEMES.map { it.key },
                        label = { Appearance.themeLabel(it) }, onPick = { model.setLook(look.copy(theme = it)) }
                    )
                }
                SettingRow(tr("Accentkleur", "Accent colour"), status = Appearance.accent(look.accent).label) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Appearance.ACCENTS.chunked(6).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                row.forEach { accent ->
                                    Box(
                                        Modifier.size(26.dp).clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(Color(accent.light), Color(accent.dark))))
                                            .border(2.dp, if (look.accent == accent.key) NVictColors.Title else Color.Transparent, CircleShape)
                                            .clickable { model.setLook(look.copy(accent = accent.key)) }
                                    )
                                }
                            }
                        }
                    }
                }
                SettingRow(tr("Tekstgrootte", "Text size")) {
                    Choice(
                        current = look.textSize, options = Appearance.TEXT_SIZES.map { it.key },
                        label = { Appearance.textSizeLabel(it) }, onPick = { model.setLook(look.copy(textSize = it)) }
                    )
                }

                SectionTitle(
                    tr("Over", "About"),
                    tr("De codes staan versleuteld op deze pc. Het programma maakt alleen verbinding met een eigen server op je ", "The codes are stored encrypted on this PC. The program only connects to your own server on your ") +
                        tr("thuisnetwerk als je dat zelf instelt, en met www.nvict.nl om te zien of er een nieuwe versie is. Daarbij ", "home network if you set that up yourself, and to www.nvict.nl to see whether there is a new version. Nothing ") +
                        tr("wordt niets over jou of je codes meegestuurd.", "about you or your codes is sent along.")
                )
                Hint(tr("NVict Auth ${host.version} · gegevens in ${host.dataDir.path}", "NVict Auth ${host.version} · data in ${host.dataDir.path}"))
                if (Updates.packaged) {
                    Hint(tr("Deze versie wordt bijgewerkt via de Microsoft Store.", "This version is updated through the Microsoft Store."))
                } else {
                    val update = state.update
                    SettingRow(tr("Zoeken naar nieuwe versies", "Check for new versions"), status = update.status) {
                        Switch(checked = state.checkUpdates, onCheckedChange = { model.setCheckUpdates(it) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { model.checkUpdates(manual = true) }, enabled = !update.busy) { Text(if (update.busy) tr("Bezig…", "Busy…") else tr("Nu zoeken", "Check now")) }
                        if (update.version.isNotEmpty()) {
                            TextButton(onClick = { model.installUpdate { kotlin.system.exitProcess(0) } }, enabled = !update.busy) { Text(tr("Bijwerken naar ${update.version}", "Update to ${update.version}")) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { Updates.browse(Updates.PRIVACY_URL) }) { Text(tr("Privacyverklaring", "Privacy statement")) }
                    TextButton(onClick = { Updates.browse(Updates.DISCLAIMER_URL) }) { Text("Disclaimer") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Sluiten", "Close")) } }
    )

    if (changingCode) ChangeCodeDialog(state.busy, onChange = { old, new -> model.changeCode(old, new); changingCode = false }) { changingCode = false }
    if (exporting) {
        PasswordDialog(
            title = tr("Back-up maken", "Make backup"),
            text = tr("Kies een wachtwoord voor dit back-upbestand. Je hebt het nodig om de back-up terug te zetten; ", "Choose a password for this backup file. You need it to restore the backup; ") +
                tr("het mag hetzelfde zijn als je code, maar een langer wachtwoord is veiliger.", "it may be the same as your code, but a longer password is safer."),
            confirm = tr("Verder", "Continue"), repeat = true, busy = false, minLength = 8,
            onConfirm = { password ->
                exporting = false
                host.saveFile(tr("Back-up opslaan", "Save backup"), "NVict-Auth-${java.time.LocalDate.now()}.nvauth")?.let { model.exportBackup(password, it) }
            },
            onCancel = { exporting = false }
        )
    }
    syncFolder?.let { folder ->
        PasswordDialog(
            title = tr("Synchroniseren via een map", "Sync through a folder"),
            text = tr("Kies het wachtwoord voor het bestand in ${folder.path}, of vul het wachtwoord in dat je op je andere toestel al ", "Choose the password for the file in ${folder.path}, or enter the password you already chose on your other ") +
                tr("koos. Je hebt het op elk toestel één keer nodig; daarna onthoudt het programma het versleuteld in de kluis. ", "device. You need it once on every device; after that the program remembers it encrypted in the vault. ") +
                tr("Bewaar het goed: zonder dit wachtwoord is het bestand niet te lezen.", "Keep it safe: without this password the file cannot be read."),
            confirm = tr("Instellen", "Set up"), repeat = true, busy = false, minLength = 8,
            onConfirm = { password -> syncFolder = null; model.folderSyncConnect(folder.absolutePath, password) },
            onCancel = { syncFolder = null }
        )
    }
    backupFolder?.let { folder ->
        PasswordDialog(
            title = tr("Automatische back-up", "Automatic backup"),
            text = tr("Kies het wachtwoord voor de automatische back-ups in ${folder.path}. Je hebt het nodig om een back-up terug te ", "Choose the password for the automatic backups in ${folder.path}. You need it to restore a backup, ") +
                tr("zetten, dus bewaar het goed. Het programma onthoudt het versleuteld in de kluis en vraagt er niet meer om.", "so keep it safe. The program remembers it encrypted in the vault and does not ask for it again."),
            confirm = tr("Aanzetten", "Turn on"), repeat = true, busy = false, minLength = 8,
            onConfirm = { password -> backupFolder = null; model.autoBackupEnable(folder, password) },
            onCancel = { backupFolder = null }
        )
    }
    if (confirmBackupOff) {
        ConfirmDialog(
            tr("Automatische back-up uitzetten", "Turn automatic backup off"), tr("Er worden geen nieuwe back-ups meer gemaakt. De bestanden die er al staan blijven staan.", "No new backups will be made. The files that are already there stay."), tr("Uitzetten", "Turn off"),
            onConfirm = { confirmBackupOff = false; model.autoBackupDisable() }, onCancel = { confirmBackupOff = false }
        )
    }
    if (confirmWipe) {
        ConfirmDialog(
            tr("Kluis wissen na foute codes", "Wipe vault after wrong codes"),
            tr("Na ${AuthModel.WIPE_AFTER_CODES} foute codes achter elkaar wordt de kluis op deze pc gewist. Daarna stel je het synchroniseren opnieuw in om de codes terug te halen; daarvoor heb je het wachtwoord van de map of de koppelcode van je eigen server nodig.", "After ${AuthModel.WIPE_AFTER_CODES} wrong codes in a row the vault on this PC is wiped. After that you set up sync again to get the codes back; for that you need the password of the folder or the pairing code of your own server."),
            tr("Aanzetten", "Turn on"),
            onConfirm = { confirmWipe = false; model.setWipeAfter(AuthModel.WIPE_AFTER_CODES) }, onCancel = { confirmWipe = false }
        )
    }
    if (confirmDisconnect) {
        ConfirmDialog(
            tr("Synchronisatie uitzetten", "Turn sync off"), tr("Deze pc synchroniseert dan niet meer. De codes op deze pc en in de map of op de server blijven staan.", "This PC will no longer sync. The codes on this PC and in the folder or on the server stay."), tr("Uitzetten", "Turn off"),
            onConfirm = { confirmDisconnect = false; model.syncDisconnect() }, onCancel = { confirmDisconnect = false }
        )
    }
}

/** [intro] = uitleg bovenaan (bij een code die niet meer aan de eisen voldoet); [cancel] = tekst van de tweede knop. */
@Composable
fun ChangeCodeDialog(
    busy: Boolean,
    intro: String? = null,
    cancel: String = tr("Annuleren", "Cancel"),
    onChange: (old: String, new: String) -> Unit,
    onCancel: () -> Unit
) {
    var old by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val problem = when {
        first.isNotEmpty() && !CodeRule.ok(first) -> CodeRule.problem(first)
        second.isNotEmpty() && first != second -> tr("De twee nieuwe codes zijn niet gelijk", "The two new codes are not the same")
        else -> null
    }
    val ready = old.isNotEmpty() && CodeRule.ok(first) && first == second && !busy
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(tr("Code wijzigen", "Change code")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (intro != null) Text(intro, color = NVictColors.TextSecondary, fontSize = 13.sp)
                SecretField(old, { old = it }, tr("Huidige code", "Current code"))
                SecretField(first, { first = it }, tr("Nieuwe code (minstens ${CodeRule.MIN_LENGTH} tekens)", "New code (at least ${CodeRule.MIN_LENGTH} characters)"))
                SecretField(second, { second = it }, tr("Nieuwe code nog een keer", "New code once more"), onEnter = { if (ready) onChange(old, first) })
                if (problem != null) Text(problem, color = NVictColors.Overdue, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onChange(old, first) }, enabled = ready) { Text(tr("Wijzigen", "Change")) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(cancel) } }
    )
}
