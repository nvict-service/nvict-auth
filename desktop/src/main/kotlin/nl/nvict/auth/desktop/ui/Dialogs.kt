package nl.nvict.auth.desktop.ui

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
            issuer.isBlank() && account.isBlank() -> "Vul de naam van de dienst of het account in"
            !Base32.isValid(secret) -> "De sleutel is niet geldig (alleen letters A–Z en cijfers 2–7)"
            periodValue == null || periodValue !in 5..300 -> "De tijd per code moet tussen 5 en 300 seconden zijn"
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
        title = { Text(if (isNew) "Code toevoegen" else "Code bewerken") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EntryIcon(preview, 44.dp)
                    GapW(12.dp)
                    TextButton(onClick = { icon = "" }) { Text("Letter") }
                    TextButton(onClick = { symbolPicker = true }) { Text("Symbool") }
                    TextButton(onClick = {
                        host.pickFile("Afbeelding als logo", "*.png;*.jpg;*.jpeg;*.bmp;*.gif")?.let { file ->
                            val made = IconImages.fromFile(file)
                            if (made == null) error = "Deze afbeelding is niet te lezen" else icon = made
                        }
                    }) { Text("Afbeelding…") }
                }
                OutlinedTextField(issuer, { issuer = it }, label = { Text("Dienst (bijvoorbeeld Microsoft)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(account, { account = it }, label = { Text("Account (bijvoorbeeld e-mailadres)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = secret,
                        onValueChange = { if (isNew) secret = it },
                        readOnly = !isNew,
                        label = { Text("Sleutel") },
                        singleLine = true,
                        visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showSecret = !showSecret }) { Text(if (showSecret) "Verbergen" else "Tonen") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Groep", color = NVictColors.TextSecondary, fontSize = 14.sp, modifier = Modifier.width(90.dp))
                    Choice(
                        current = groupId, options = listOf("") + groups.map { it.id },
                        label = { id -> groups.firstOrNull { it.id == id }?.name ?: "Geen groep" }, onPick = { groupId = it }
                    )
                    GapW(16.dp)
                    Checkbox(checked = favorite, onCheckedChange = { favorite = it })
                    Text("Vastzetten bovenaan", color = NVictColors.Text, fontSize = 14.sp)
                }
                // Alleen als IDP lite op deze pc in gebruik is; een klant die al gekoppeld is blijft te zien
                if (withClient) {
                    SectionTitle("Klant (IDP lite)")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(clientName, { clientName = it }, label = { Text("Klant") }, singleLine = true, modifier = Modifier.weight(1f))
                        GapW(8.dp)
                        OutlinedTextField(clientId, { clientId = it }, label = { Text("Klant-id") }, singleLine = true, modifier = Modifier.width(130.dp))
                    }
                    Row {
                        TextButton(onClick = { clientPicker = true }) { Text("Kiezen uit IDP lite…") }
                        if (clientId.isNotBlank() || clientName.isNotBlank()) {
                            TextButton(onClick = { clientId = ""; clientName = "" }) { Text("Geen klant") }
                        }
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Notitie") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Minder instellingen" else "Meer instellingen") }
                if (advanced) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Choice(current = digits, options = Totp.DIGIT_CHOICES, label = { "$it cijfers" }, onPick = { digits = it })
                        Choice(current = algorithm, options = Algorithm.entries.toList(), label = { it.name }, onPick = { algorithm = it })
                        OutlinedTextField(period, { period = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("Seconden") }, singleLine = true, modifier = Modifier.width(120.dp))
                    }
                    Hint("Laat dit staan zoals het is, tenzij de dienst iets anders opgeeft.")
                }
                if (error != null) Text(error ?: "", color = NVictColors.Overdue, fontSize = 13.sp)
            }
        },
        confirmButton = { Button(onClick = { save() }) { Text("Opslaan") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Annuleren") } }
    )

    if (symbolPicker) {
        AlertDialog(
            onDismissRequest = { symbolPicker = false },
            title = { Text("Symbool kiezen") },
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
            dismissButton = { TextButton(onClick = { symbolPicker = false }) { Text("Annuleren") } }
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
                if (image != null) Image(image, contentDescription = "QR-code", modifier = Modifier.size(300.dp).clip(RoundedCornerShape(8.dp)))
                else Text("De QR-code is niet te maken", color = NVictColors.Overdue)
                Gap(10.dp)
                Hint("Wie deze QR-code scant, krijgt dezelfde codes. Laat hem alleen zien als je de code wilt overzetten.")
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Sluiten") } }
    )
}

@Composable
fun GroupPickDialog(groups: List<Group>, current: String, onPick: (String) -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Naar groep") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                PickRow("Geen groep", selected = groups.none { it.id == current }) { onPick("") }
                groups.forEach { g -> PickRow(g.name, selected = g.id == current) { onPick(g.id) } }
                if (groups.isEmpty()) Hint("Er zijn nog geen groepen. Maak ze links onderin via Groepen beheren.")
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text("Annuleren") } }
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
        title = { Text("Klant kiezen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val result = loaded
                when {
                    result == null -> Text("Klanten ophalen uit IDP lite…", color = NVictColors.TextSecondary, fontSize = 14.sp)
                    result.isFailure -> {
                        Text(result.exceptionOrNull()?.message ?: "IDP lite is niet bereikbaar.", color = NVictColors.Overdue, fontSize = 14.sp)
                        Hint("Je kunt de klant en het Klant-id ook zelf invullen in het venster van de code.")
                        OutlinedButton(onClick = { attempt++ }) { Text("Opnieuw proberen") }
                    }
                    else -> {
                        val all = result.getOrDefault(emptyList())
                        OutlinedTextField(query, { query = it }, label = { Text("Zoeken op naam, plaats of Klant-id") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
                        val found = all.filter { c ->
                            val text = (c.name + " " + c.city + " " + c.id).lowercase()
                            words.all { it in text }
                        }.distinctBy { it.id + "|" + it.name }.take(200)
                        if (all.isEmpty()) Text("IDP lite heeft geen contacten met een Klant-id.", color = NVictColors.TextSecondary, fontSize = 14.sp)
                        LazyColumn(Modifier.height(340.dp)) {
                            items(found, key = { it.id + "|" + it.name }) { c ->
                                PickRow(c.name, listOf(c.id, c.city).filter { it.isNotBlank() }.joinToString(" · "), selected = c.id == current) { onPick(c.id, c.name) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { if (current.isNotBlank()) TextButton(onClick = { onPick("", "") }) { Text("Geen klant") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Annuleren") } }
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
        title = { Text("Groepen") },
        text = {
            Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newName, { newName = it }, label = { Text("Nieuwe groep") }, singleLine = true, modifier = Modifier.weight(1f))
                    GapW(8.dp)
                    Button(onClick = { add() }, enabled = newName.isNotBlank()) { Text("Toevoegen") }
                }
                vault.visibleGroups.forEach { group ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NVictColors.SurfaceHigh).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(group.color, 12.dp)
                            GapW(10.dp)
                            Column(Modifier.weight(1f)) {
                                Text(group.name, color = NVictColors.Text, fontSize = 14.sp)
                                val count = vault.inGroup(group.id).size
                                Text(if (count == 1) "1 code" else "$count codes", color = NVictColors.TextMuted, fontSize = 12.sp)
                            }
                            TextButton(onClick = { model.change { v, t -> v.moveGroup(group.id, true, t) } }) { Text("▲") }
                            TextButton(onClick = { model.change { v, t -> v.moveGroup(group.id, false, t) } }) { Text("▼") }
                            TextButton(onClick = {
                                if (editing == group.id) editing = null else { editing = group.id; editName = group.name }
                            }) { Text(if (editing == group.id) "Klaar" else "Wijzigen") }
                        }
                        if (editing == group.id) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(editName, { editName = it }, label = { Text("Naam") }, singleLine = true, modifier = Modifier.weight(1f))
                                GapW(8.dp)
                                TextButton(
                                    onClick = { val name = editName.trim(); model.change { v, t -> v.saveGroup(group.copy(name = name), t) } },
                                    enabled = editName.isNotBlank() && editName.trim() != group.name
                                ) { Text("Opslaan") }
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
                            TextButton(onClick = { deleting = group }) { Text("Groep verwijderen", color = NVictColors.Overdue) }
                        }
                    }
                }
                if (vault.visibleGroups.isEmpty()) Hint("Nog geen groepen. Met groepen verdeel je de codes, bijvoorbeeld per soort of per klant.")
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Sluiten") } }
    )
    deleting?.let { group ->
        ConfirmDialog(
            "Groep verwijderen", "De groep \"${group.name}\" gaat weg. De codes erin blijven bestaan, zonder groep.", "Verwijderen",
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
        title = { Text("Instellingen") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                SectionTitle("Openen en vergrendelen")
                when (state.helloAvailable) {
                    true -> SettingRow(
                        "Openen met Windows Hello",
                        info = "Vingerafdruk, gezicht of pincode van Windows. De code van de kluis blijft de reserve."
                    ) {
                        Switch(checked = state.helloEnabled, enabled = !state.busy, onCheckedChange = { if (it) model.enableHello() else model.disableHello() })
                    }
                    false -> SettingRow(
                        "Openen met Windows Hello",
                        info = "Stel Windows Hello eerst in bij Windows › Instellingen › Accounts › Aanmeldingsopties.",
                        status = "Niet ingesteld op deze pc"
                    ) {
                        if (state.helloEnabled) TextButton(onClick = { model.disableHello() }) { Text("Uitzetten") }
                    }
                    null -> SettingRow("Openen met Windows Hello", status = "Bezig met controleren…") {}
                }
                SettingRow("Code van de kluis") { OutlinedButton(onClick = { changingCode = true }) { Text("Wijzigen") } }
                SettingRow("Vergrendelen zonder activiteit") {
                    Choice(
                        current = state.lockMinutes, options = listOf(1, 5, 15, 60, 0),
                        label = { if (it == 0) "Niet" else if (it == 1) "Na 1 minuut" else "Na $it minuten" }, onPick = { model.setLockMinutes(it) }
                    )
                }
                SettingRow("Vergrendelen bij minimaliseren") {
                    Switch(checked = state.lockOnMinimize, onCheckedChange = { model.setLockOnMinimize(it) })
                }
                SettingRow("Verbergen voor schermopnames", info = "Het venster is niet te zien in schermafbeeldingen, opnames en gedeelde schermen.") {
                    Switch(checked = state.hideFromCapture, onCheckedChange = { model.setHideFromCapture(it) })
                }
                SettingRow(
                    "Kluis wissen na ${AuthModel.WIPE_AFTER_CODES} foute codes",
                    info = "Alleen de kluis op deze pc; wat gesynchroniseerd is en back-ups blijven. Kan alleen aan als synchroniseren is ingesteld."
                ) {
                    Switch(
                        checked = state.wipeAfter > 0, enabled = sync.configured || state.wipeAfter > 0,
                        onCheckedChange = { if (it) confirmWipe = true else model.setWipeAfter(0) }
                    )
                }
                SettingRow("Gekopieerde code wissen", info = "De code verdwijnt na deze tijd van het klembord. Staat de klembordgeschiedenis van Windows (Win+V) aan, dan blijft hij daar wel staan.") {
                    Choice(
                        current = state.clipSeconds, options = listOf(30, 60, 0),
                        label = { if (it == 0) "Niet" else if (it == 60) "Na 1 minuut" else "Na $it seconden" }, onPick = { model.setClipSeconds(it) }
                    )
                }

                SectionTitle(
                    "Synchroniseren",
                    "Dezelfde codes op je telefoon en pc.\n\nVia een map: kies een map die op al je toestellen wordt bijgehouden, " +
                        "bijvoorbeeld van OneDrive, Google Drive of Synology Drive, en een wachtwoord. NVict Auth zet daar één " +
                        "versleuteld bestand in; zonder het wachtwoord is het niet te lezen. Op je andere toestel kies je dezelfde " +
                        "map en hetzelfde wachtwoord.\n\nEigen server: voor wie de server van NVict Auth op een eigen NAS heeft " +
                        "staan (alleen thuis of via VPN). Vul het adres in en de koppelcode van je telefoon (NVict Auth › " +
                        "Instellingen › Synchroniseren › Koppelcode tonen); laat de koppelcode leeg als dit het eerste toestel is. " +
                        "Wie de koppelcode heeft en bij de server kan, kan je codes lezen."
                )
                if (sync.configured) {
                    Text(if (sync.folder.isNotEmpty()) "Via de map ${sync.folder}" else "Eigen server ${sync.url}", color = NVictColors.Text, fontSize = 14.sp)
                    if (sync.status.isNotEmpty()) Text(sync.status, color = if (sync.problem) NVictColors.Overdue else NVictColors.TextSecondary, fontSize = 13.sp)
                    if (showPairCode && sync.folder.isEmpty()) {
                        Gap(4.dp)
                        Text(SyncKeys.format(sync.code), color = NVictColors.Cyan, fontSize = 16.sp, fontFamily = FontFamily.Monospace)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { model.syncNow() }, enabled = !sync.busy) { Text(if (sync.busy) "Bezig…" else "Nu synchroniseren") }
                        if (sync.folder.isEmpty()) {
                            TextButton(onClick = { showPairCode = !showPairCode }) { Text(if (showPairCode) "Koppelcode verbergen" else "Koppelcode tonen") }
                        }
                        TextButton(onClick = { confirmDisconnect = true }) { Text("Uitzetten", color = NVictColors.Overdue) }
                    }
                } else {
                    if (sync.status.isNotEmpty()) Text(sync.status, color = if (sync.problem) NVictColors.Overdue else NVictColors.TextSecondary, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { host.pickFolder("Map voor het synchroniseren")?.let { syncFolder = it } }, enabled = !sync.busy) { Text("Via een map…") }
                        TextButton(onClick = { ownServer = !ownServer }, enabled = !sync.busy) { Text(if (ownServer) "Eigen server verbergen" else "Eigen server (geavanceerd)…") }
                    }
                    if (ownServer) {
                        OutlinedTextField(address, { address = it }, label = { Text("Adres van de server (bijvoorbeeld 192.168.1.50)") }, singleLine = true, enabled = !sync.busy, modifier = Modifier.fillMaxWidth())
                        Gap(6.dp)
                        OutlinedTextField(pairCode, { pairCode = it }, label = { Text("Koppelcode (20 tekens)") }, singleLine = true, enabled = !sync.busy, modifier = Modifier.fillMaxWidth())
                        Gap(6.dp)
                        Button(onClick = { model.syncConnect(address, pairCode) }, enabled = !sync.busy && address.isNotBlank()) { Text(if (sync.busy) "Bezig…" else "Koppelen") }
                    }
                }

                SectionTitle(
                    "Back-up",
                    "Een back-up is een versleuteld bestand met een eigen wachtwoord. Bewaar hem buiten deze pc.\n\n" +
                        "Automatisch: kies één keer een map en een wachtwoord; daarna maakt het programma na elke wijziging zelf een back-up " +
                        "(één bestand per dag, de laatste 10 blijven bewaard)."
                )
                Text(
                    when {
                        state.vault.visible.isEmpty() -> "Er staan nog geen codes in de kluis."
                        state.backedUp == null -> "Er is op deze pc nog geen back-upbestand gemaakt."
                        state.notBackedUp == 0 -> "Alle codes staan in het laatste back-upbestand van deze pc."
                        state.notBackedUp == 1 -> "1 code staat nog niet in een back-upbestand van deze pc."
                        else -> "${state.notBackedUp} codes staan nog niet in een back-upbestand van deze pc."
                    },
                    color = NVictColors.TextSecondary, fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { exporting = true }, enabled = state.vault.visible.isNotEmpty() && !state.busy) { Text("Back-up maken…") }
                    TextButton(onClick = { host.pickFile("Back-up of tekstbestand met codes", null)?.let { model.importFile(it) } }) { Text("Terugzetten of importeren…") }
                }

                Gap(6.dp)
                if (auto.enabled) {
                    Text("Automatische back-up staat aan", color = NVictColors.Text, fontSize = 14.sp)
                    Text("Map: ${auto.folder}", color = NVictColors.TextSecondary, fontSize = 13.sp)
                    if (auto.status.isNotEmpty()) Text(auto.status, color = if (auto.problem) NVictColors.Overdue else NVictColors.TextSecondary, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { model.autoBackupNow() }, enabled = !auto.busy) { Text(if (auto.busy) "Bezig…" else "Nu een back-up maken") }
                        TextButton(onClick = { host.pickFolder("Map voor de automatische back-up")?.let { backupFolder = it } }) { Text("Andere map…") }
                        TextButton(onClick = { confirmBackupOff = true }) { Text("Uitzetten", color = NVictColors.Overdue) }
                    }
                } else {
                    TextButton(onClick = { host.pickFolder("Map voor de automatische back-up")?.let { backupFolder = it } }) { Text("Automatische back-up instellen…") }
                }

                SectionTitle("Uiterlijk")
                val look = state.look
                SettingRow("Thema") {
                    Choice(
                        current = look.theme, options = Appearance.THEMES.map { it.key },
                        label = { Appearance.themeLabel(it) }, onPick = { model.setLook(look.copy(theme = it)) }
                    )
                }
                SettingRow("Accentkleur", status = Appearance.accent(look.accent).label) {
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
                SettingRow("Tekstgrootte") {
                    Choice(
                        current = look.textSize, options = Appearance.TEXT_SIZES.map { it.key },
                        label = { Appearance.textSizeLabel(it) }, onPick = { model.setLook(look.copy(textSize = it)) }
                    )
                }

                SectionTitle(
                    "Over",
                    "De codes staan versleuteld op deze pc. Het programma maakt alleen verbinding met een eigen server op je " +
                        "thuisnetwerk als je dat zelf instelt, en met www.nvict.nl om te zien of er een nieuwe versie is. Daarbij " +
                        "wordt niets over jou of je codes meegestuurd."
                )
                Hint("NVict Auth ${host.version} · gegevens in ${host.dataDir.path}")
                if (Updates.packaged) {
                    Hint("Deze versie wordt bijgewerkt via de Microsoft Store.")
                } else {
                    val update = state.update
                    SettingRow("Zoeken naar nieuwe versies", status = update.status) {
                        Switch(checked = state.checkUpdates, onCheckedChange = { model.setCheckUpdates(it) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { model.checkUpdates(manual = true) }, enabled = !update.busy) { Text(if (update.busy) "Bezig…" else "Nu zoeken") }
                        if (update.version.isNotEmpty()) {
                            TextButton(onClick = { model.installUpdate { kotlin.system.exitProcess(0) } }, enabled = !update.busy) { Text("Bijwerken naar ${update.version}") }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { Updates.browse(Updates.PRIVACY_URL) }) { Text("Privacyverklaring") }
                    TextButton(onClick = { Updates.browse(Updates.DISCLAIMER_URL) }) { Text("Disclaimer") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Sluiten") } }
    )

    if (changingCode) ChangeCodeDialog(state.busy, onChange = { old, new -> model.changeCode(old, new); changingCode = false }) { changingCode = false }
    if (exporting) {
        PasswordDialog(
            title = "Back-up maken",
            text = "Kies een wachtwoord voor dit back-upbestand. Je hebt het nodig om de back-up terug te zetten; " +
                "het mag hetzelfde zijn als je code, maar een langer wachtwoord is veiliger.",
            confirm = "Verder", repeat = true, busy = false, minLength = 8,
            onConfirm = { password ->
                exporting = false
                host.saveFile("Back-up opslaan", "NVict-Auth-${java.time.LocalDate.now()}.nvauth")?.let { model.exportBackup(password, it) }
            },
            onCancel = { exporting = false }
        )
    }
    syncFolder?.let { folder ->
        PasswordDialog(
            title = "Synchroniseren via een map",
            text = "Kies het wachtwoord voor het bestand in ${folder.path}, of vul het wachtwoord in dat je op je andere toestel al " +
                "koos. Je hebt het op elk toestel één keer nodig; daarna onthoudt het programma het versleuteld in de kluis. " +
                "Bewaar het goed: zonder dit wachtwoord is het bestand niet te lezen.",
            confirm = "Instellen", repeat = true, busy = false, minLength = 8,
            onConfirm = { password -> syncFolder = null; model.folderSyncConnect(folder.absolutePath, password) },
            onCancel = { syncFolder = null }
        )
    }
    backupFolder?.let { folder ->
        PasswordDialog(
            title = "Automatische back-up",
            text = "Kies het wachtwoord voor de automatische back-ups in ${folder.path}. Je hebt het nodig om een back-up terug te " +
                "zetten, dus bewaar het goed. Het programma onthoudt het versleuteld in de kluis en vraagt er niet meer om.",
            confirm = "Aanzetten", repeat = true, busy = false, minLength = 8,
            onConfirm = { password -> backupFolder = null; model.autoBackupEnable(folder, password) },
            onCancel = { backupFolder = null }
        )
    }
    if (confirmBackupOff) {
        ConfirmDialog(
            "Automatische back-up uitzetten", "Er worden geen nieuwe back-ups meer gemaakt. De bestanden die er al staan blijven staan.", "Uitzetten",
            onConfirm = { confirmBackupOff = false; model.autoBackupDisable() }, onCancel = { confirmBackupOff = false }
        )
    }
    if (confirmWipe) {
        ConfirmDialog(
            "Kluis wissen na foute codes",
            "Na ${AuthModel.WIPE_AFTER_CODES} foute codes achter elkaar wordt de kluis op deze pc gewist. Daarna stel je het synchroniseren opnieuw in om de codes terug te halen; daarvoor heb je het wachtwoord van de map of de koppelcode van je eigen server nodig.",
            "Aanzetten",
            onConfirm = { confirmWipe = false; model.setWipeAfter(AuthModel.WIPE_AFTER_CODES) }, onCancel = { confirmWipe = false }
        )
    }
    if (confirmDisconnect) {
        ConfirmDialog(
            "Synchronisatie uitzetten", "Deze pc synchroniseert dan niet meer. De codes op deze pc en in de map of op de server blijven staan.", "Uitzetten",
            onConfirm = { confirmDisconnect = false; model.syncDisconnect() }, onCancel = { confirmDisconnect = false }
        )
    }
}

/** [intro] = uitleg bovenaan (bij een code die niet meer aan de eisen voldoet); [cancel] = tekst van de tweede knop. */
@Composable
fun ChangeCodeDialog(
    busy: Boolean,
    intro: String? = null,
    cancel: String = "Annuleren",
    onChange: (old: String, new: String) -> Unit,
    onCancel: () -> Unit
) {
    var old by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val problem = when {
        first.isNotEmpty() && !CodeRule.ok(first) -> CodeRule.problem(first)
        second.isNotEmpty() && first != second -> "De twee nieuwe codes zijn niet gelijk"
        else -> null
    }
    val ready = old.isNotEmpty() && CodeRule.ok(first) && first == second && !busy
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Code wijzigen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (intro != null) Text(intro, color = NVictColors.TextSecondary, fontSize = 13.sp)
                SecretField(old, { old = it }, "Huidige code")
                SecretField(first, { first = it }, "Nieuwe code (minstens ${CodeRule.MIN_LENGTH} tekens)")
                SecretField(second, { second = it }, "Nieuwe code nog een keer", onEnter = { if (ready) onChange(old, first) })
                if (problem != null) Text(problem, color = NVictColors.Overdue, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onChange(old, first) }, enabled = ready) { Text("Wijzigen") } },
        dismissButton = { TextButton(onClick = onCancel) { Text(cancel) } }
    )
}
