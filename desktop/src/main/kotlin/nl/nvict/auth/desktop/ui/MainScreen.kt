package nl.nvict.auth.desktop.ui

import nl.nvict.auth.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.Group
import nl.nvict.auth.core.Totp
import nl.nvict.auth.core.Vault
import nl.nvict.auth.desktop.AppDir
import nl.nvict.auth.desktop.AuthModel
import nl.nvict.auth.desktop.Qr
import java.io.File
import nl.nvict.auth.desktop.CodeRule

/** Wat het scherm van het venster nodig heeft (bestanden kiezen, klembord, schermopname). */
class Host(
    val logo: Painter?,
    val version: String,
    val dataDir: File,
    val copy: (String) -> Unit,
    /** Bestand kiezen om te openen; [pattern] bijvoorbeeld "*.png;*.jpg". */
    val pickFile: (title: String, pattern: String?) -> File?,
    val saveFile: (title: String, name: String) -> File?,
    /** Map kiezen (voor de automatische back-up). */
    val pickFolder: (title: String) -> File?,
    /** Venster even weg, QR-code op het scherm zoeken, venster terug. */
    val scanScreen: () -> Unit
)

private const val TAB_ALL = ""
private const val TAB_NONE = "#geen"
private const val TAB_TRASH = "#prullenbak"

private sealed interface Dlg {
    data class Edit(val entry: Entry, val isNew: Boolean) : Dlg
    data class ShowQr(val entry: Entry) : Dlg
    data class Move(val entry: Entry) : Dlg
    data class Client(val entry: Entry) : Dlg
    data class Trash(val entry: Entry) : Dlg
    data object Groups : Dlg
    data object Settings : Dlg
}

@Composable
fun MainScreen(state: AuthModel.UiState, model: AuthModel, host: Host) {
    val vault = state.vault
    var tab by remember { mutableStateOf(TAB_ALL) }
    var query by remember { mutableStateOf("") }
    var dialog by remember { mutableStateOf<Dlg?>(null) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(500)
        }
    }

    // Een groep die (op een ander toestel) verwijderd is: terug naar alles
    LaunchedEffect(vault.visibleGroups.map { it.id }) {
        if (tab != TAB_ALL && tab != TAB_NONE && tab != TAB_TRASH && vault.group(tab) == null) tab = TAB_ALL
    }
    // Gescande of geplakte code: eerst aanvullen in het invoervenster
    LaunchedEffect(state.draft) {
        val draft = state.draft
        if (draft != null) {
            val groupId = if (tab != TAB_ALL && tab != TAB_NONE && tab != TAB_TRASH) tab else ""
            val client = state.clientFilter
            dialog = Dlg.Edit(
                draft.copy(groupId = groupId, clientId = client?.id ?: "", clientName = client?.name ?: ""),
                isNew = true
            )
            model.setDraft(null)
        }
    }

    val filter = state.clientFilter
    val base = when {
        filter != null -> vault.forClient(filter.id)
        tab == TAB_NONE -> vault.ungrouped
        tab == TAB_ALL || tab == TAB_TRASH -> vault.visible
        else -> vault.inGroup(tab)
    }
    val shown = vault.ordered(if (query.isBlank()) base else vault.search(query, base), state.sortCustom)

    fun newEntry() {
        val groupId = if (tab != TAB_ALL && tab != TAB_NONE && tab != TAB_TRASH) tab else ""
        dialog = Dlg.Edit(Entry(groupId = groupId, clientId = filter?.id ?: "", clientName = filter?.name ?: ""), isNew = true)
    }

    fun move(entry: Entry, delta: Int) {
        val ids = shown.map { it.id }.toMutableList()
        val from = ids.indexOf(entry.id)
        val to = from + delta
        if (from < 0 || to !in ids.indices || shown[to].favorite != entry.favorite) return
        ids[from] = ids[to]
        ids[to] = entry.id
        model.reorder(ids)
    }

    Row(Modifier.fillMaxSize().background(NVictColors.Background)) {
        Sidebar(
            vault = vault, tab = if (filter != null) "#klant" else tab, logo = host.logo,
            onTab = { tab = it; model.clearClient() },
            onGroups = { dialog = Dlg.Groups }
        )
        Column(Modifier.weight(1f).fillMaxHeight()) {
            TopBar(
                state = state, query = query, onQuery = { query = it }, host = host, model = model,
                onNew = { newEntry() }, onSettings = { dialog = Dlg.Settings }
            )
            Column(Modifier.padding(horizontal = 16.dp)) {
                if (filter != null) {
                    Notice(tr("Codes van ${filter.name} (${filter.id})", "Codes of ${filter.name} (${filter.id})"), NVictColors.Cyan, tr("Alle codes", "All codes")) { model.clearClient() }
                }
                if (state.update.version.isNotEmpty()) {
                    Notice(
                        if (state.update.problem || state.update.busy) state.update.status
                        else tr("NVict Auth ${state.update.version} is beschikbaar (je gebruikt ${host.version}).", "NVict Auth ${state.update.version} is available (you are using ${host.version})."),
                        if (state.update.problem) NVictColors.Warn else NVictColors.Cyan,
                        if (state.update.busy) null else tr("Bijwerken", "Update")
                    ) { model.installUpdate { kotlin.system.exitProcess(0) } }
                }
                if (state.clockOffset != 0L) {
                    val seconds = kotlin.math.abs(state.clockOffset)
                    Notice(
                        tr("De klok van deze pc loopt $seconds seconden ${if (state.clockOffset > 0) "achter" else "voor"} op je eigen server. ", "The clock of this PC is $seconds seconds ${if (state.clockOffset > 0) "behind" else "ahead of"} your own server. ") +
                            tr("Codes kunnen daardoor geweigerd worden; zet de tijd van Windows op automatisch.", "Codes may be refused because of that; set the time of Windows to automatic."),
                        NVictColors.Warn, null
                    ) {}
                }
                if (state.sync.problem && state.sync.status.isNotEmpty()) {
                    Notice("Synchroniseren: ${state.sync.status}", NVictColors.Overdue, tr("Opnieuw", "Again")) { model.syncNow() }
                }
            }
            if (tab == TAB_TRASH && filter == null) {
                TrashPane(vault, now, model)
            } else if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when {
                                query.isNotBlank() -> tr("Niets gevonden voor \"$query\"", "Nothing found for \"$query\"")
                                filter != null -> tr("Nog geen codes bij deze klant", "No codes for this client yet")
                                vault.visible.isEmpty() -> tr("Nog geen codes op deze pc", "No codes on this PC yet")
                                else -> tr("Geen codes in deze groep", "No codes in this group")
                            },
                            color = NVictColors.TextSecondary, fontSize = 15.sp
                        )
                        if (vault.visible.isEmpty() && !state.sync.configured) {
                            Gap(8.dp)
                            Text(
                                tr("Stel synchroniseren in om de codes van je telefoon op te halen, of voeg een code toe.", "Set up sync to get the codes of your phone, or add a code."),
                                color = NVictColors.TextMuted, fontSize = 13.sp
                            )
                            Gap(12.dp)
                            Button(onClick = { dialog = Dlg.Settings }) { Text(tr("Synchroniseren instellen", "Set up sync")) }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(330.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(shown, key = { it.id }) { entry ->
                        EntryCard(
                            entry = entry,
                            group = vault.group(entry.groupId),
                            now = now,
                            onCopy = { code ->
                                host.copy(code)
                                model.message(tr("Code van ${entry.title} gekopieerd", "Code of ${entry.title} copied"))
                            }
                        ) { close ->
                            DropdownMenuItem(text = { Text(tr("Bewerken", "Edit")) }, onClick = { close(); dialog = Dlg.Edit(entry, isNew = false) })
                            DropdownMenuItem(
                                text = { Text(if (entry.favorite) tr("Niet meer vastzetten", "Unpin") else tr("Vastzetten", "Pin")) },
                                onClick = { close(); model.setFavorite(setOf(entry.id), !entry.favorite) }
                            )
                            DropdownMenuItem(text = { Text(tr("Naar groep…", "To group…")) }, onClick = { close(); dialog = Dlg.Move(entry) })
                            if (AppDir.hasIdpLite || entry.clientId.isNotEmpty()) {
                                DropdownMenuItem(text = { Text(tr("Klant…", "Client…")) }, onClick = { close(); dialog = Dlg.Client(entry) })
                            }
                            DropdownMenuItem(text = { Text(tr("QR-code tonen", "Show QR code")) }, onClick = { close(); dialog = Dlg.ShowQr(entry) })
                            if (query.isBlank()) {
                                DropdownMenuItem(text = { Text(tr("Omhoog", "Up")) }, onClick = { close(); move(entry, -1) })
                                DropdownMenuItem(text = { Text(tr("Omlaag", "Down")) }, onClick = { close(); move(entry, 1) })
                            }
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text(tr("Verwijderen", "Delete")) }, onClick = { close(); dialog = Dlg.Trash(entry) })
                        }
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        null -> {}
        is Dlg.Edit -> EditDialog(
            original = d.entry, isNew = d.isNew, groups = vault.visibleGroups, host = host,
            onSave = { model.saveEntry(it); dialog = null },
            onCancel = { dialog = null }
        )
        is Dlg.ShowQr -> QrDialog(d.entry) { dialog = null }
        is Dlg.Move -> GroupPickDialog(vault.visibleGroups, d.entry.groupId, onPick = { model.moveToGroup(setOf(d.entry.id), it); dialog = null }) { dialog = null }
        is Dlg.Client -> ClientPickDialog(
            current = d.entry.clientId,
            onPick = { id, name -> model.setClient(setOf(d.entry.id), id, name); dialog = null },
            onCancel = { dialog = null }
        )
        is Dlg.Trash -> ConfirmDialog(
            tr("Code verwijderen", "Delete code"), tr("\"${d.entry.title}\" gaat naar de prullenbak en is daar 30 dagen terug te halen.", "\"${d.entry.title}\" goes to the trash and can be restored from there for 30 days."), tr("Verwijderen", "Delete"),
            onConfirm = { model.trash(setOf(d.entry.id)); dialog = null }, onCancel = { dialog = null }
        )
        Dlg.Groups -> GroupsDialog(vault, model) { dialog = null }
        Dlg.Settings -> SettingsDialog(state, model, host) { dialog = null }
    }

    // De code van de kluis voldoet niet (aantoonbaar) aan de eisen voor de pc: bij elk openen vragen om hem te wijzigen
    if (state.weakCode && dialog == null) {
        ChangeCodeDialog(
            busy = state.busy,
            intro = tr("De code van de kluis op deze pc moet sterker: minstens ${CodeRule.MIN_LENGTH} tekens en niet alleen cijfers. ", "The code of the vault on this PC must be stronger: at least ${CodeRule.MIN_LENGTH} characters and not only digits. ") +
                tr("Het kluisbestand staat in je gebruikersmap; met een korte code is het snel te kraken als iemand dat bestand in ", "The vault file is in your user folder; with a short code it is quickly cracked if someone gets hold of that ") +
                tr("handen krijgt. Voldoet je huidige code al, vul die dan ook in als nieuwe code.", "file. If your current code already qualifies, enter it as the new code as well."),
            cancel = tr("Later", "Later"),
            onChange = { old, new -> model.changeCode(old, new) },
            onCancel = { model.dismissWeakCode() }
        )
    }

    if (state.backupToRestore != null) {
        PasswordDialog(
            title = tr("Back-up terugzetten", "Restore backup"),
            text = tr("Vul het wachtwoord van dit back-upbestand in. Wat al in de kluis staat blijft staan.", "Enter the password of this backup file. What is already in the vault stays."),
            confirm = tr("Terugzetten", "Restore"), repeat = false, busy = state.busy,
            onConfirm = model::restoreBackup, onCancel = model::cancelRestore
        )
    }
}

@Composable
private fun Sidebar(vault: Vault, tab: String, logo: Painter?, onTab: (String) -> Unit, onGroups: () -> Unit) {
    Column(Modifier.width(230.dp).fillMaxHeight().background(NVictColors.Header).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 14.dp)) {
            if (logo != null) {
                androidx.compose.foundation.Image(logo, contentDescription = null, modifier = Modifier.height(30.dp).width(30.dp))
                GapW(10.dp)
            }
            Text("NVict Auth", color = NVictColors.Title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SideItem(tr("Alle codes", "All codes"), vault.visible.size, tab == TAB_ALL, NVictColors.Cyan) { onTab(TAB_ALL) }
            vault.visibleGroups.forEach { g ->
                SideItem(g.name, vault.inGroup(g.id).size, tab == g.id, if (g.color == 0L) NVictColors.Purple else Color(g.color)) { onTab(g.id) }
            }
            val loose = vault.ungrouped.size
            if (vault.visibleGroups.isNotEmpty() && loose > 0) {
                SideItem(tr("Zonder groep", "No group"), loose, tab == TAB_NONE, NVictColors.TextMuted) { onTab(TAB_NONE) }
            }
        }
        HorizontalDivider(color = NVictColors.Line)
        Gap(6.dp)
        SideItem(tr("Prullenbak", "Trash"), vault.trashed.size, tab == TAB_TRASH, NVictColors.TextMuted) { onTab(TAB_TRASH) }
        TextButton(onClick = onGroups) { Text(tr("Groepen beheren", "Manage groups")) }
    }
}

@Composable
private fun SideItem(name: String, count: Int, selected: Boolean, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp))
            .background(if (selected) NVictColors.Surface else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(4.dp).height(18.dp).clip(RoundedCornerShape(2.dp)).background(color))
        GapW(10.dp)
        Text(
            name, color = if (selected) NVictColors.Title else NVictColors.Text, fontSize = 14.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        Text(count.toString(), color = NVictColors.TextMuted, fontSize = 12.sp)
    }
}

@Composable
private fun TopBar(
    state: AuthModel.UiState,
    query: String,
    onQuery: (String) -> Unit,
    host: Host,
    model: AuthModel,
    onNew: () -> Unit,
    onSettings: () -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = query, onValueChange = onQuery, singleLine = true,
            placeholder = { Text(if (AppDir.hasIdpLite) tr("Zoeken op naam, account, groep of klant", "Search by name, account, group or client") else tr("Zoeken op naam, account of groep", "Search by name, account or group")) },
            trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { onQuery("") }) { Text("✕") } },
            modifier = Modifier.weight(1f)
        )
        GapW(12.dp)
        Choice(
            current = state.sortCustom, options = listOf(false, true),
            label = { if (it) tr("Eigen volgorde", "Custom order") else tr("Op naam", "By name") }, onPick = { model.setSortCustom(it) }
        )
        GapW(8.dp)
        Box {
            Button(onClick = { adding = true }) { Text(tr("+ Toevoegen", "+ Add")) }
            DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                DropdownMenuItem(text = { Text(tr("QR-code van het scherm lezen", "Read QR code from the screen")) }, onClick = { adding = false; host.scanScreen() })
                DropdownMenuItem(text = { Text(tr("QR-code van het klembord (schermknipsel)", "QR code from the clipboard (screen snip)")) }, onClick = {
                    adding = false
                    val image = Qr.clipboardImage()
                    if (image == null) model.message(tr("Er staat geen afbeelding op het klembord (Windows-toets + Shift + S)", "There is no image on the clipboard (Windows key + Shift + S)"))
                    else model.scanImage(image)
                })
                DropdownMenuItem(text = { Text(tr("QR-code uit een afbeelding…", "QR code from an image…")) }, onClick = {
                    adding = false
                    host.pickFile(tr("Afbeelding met QR-code", "Image with QR code"), "*.png;*.jpg;*.jpeg;*.bmp;*.gif")?.let { file ->
                        model.scanImage({ Qr.decodeFile(file) }, tr("Geen QR-code gevonden in deze afbeelding", "No QR code found in this image"))
                    }
                })
                DropdownMenuItem(text = { Text(tr("Link plakken (otpauth://…)", "Paste link (otpauth://…)")) }, onClick = {
                    adding = false
                    val text = Qr.clipboardText()
                    if (text.isNullOrBlank()) model.message(tr("Er staat geen tekst op het klembord", "There is no text on the clipboard")) else model.scanned(text)
                })
                DropdownMenuItem(text = { Text(tr("Handmatig invoeren", "Enter by hand")) }, onClick = { adding = false; onNew() })
                HorizontalDivider()
                DropdownMenuItem(text = { Text(tr("Importeren uit een bestand…", "Import from a file…")) }, onClick = {
                    adding = false
                    host.pickFile(tr("Back-up of tekstbestand met codes", "Backup or text file with codes"), null)?.let { model.importFile(it) }
                })
            }
        }
        GapW(4.dp)
        if (state.sync.configured) {
            IconButton(onClick = { model.syncNow() }, enabled = !state.sync.busy) {
                Icon(Icons.Filled.Refresh, contentDescription = tr("Synchroniseren", "Sync"), tint = if (state.sync.problem) NVictColors.Overdue else NVictColors.TextSecondary)
            }
        }
        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = tr("Instellingen", "Settings"), tint = NVictColors.TextSecondary) }
        IconButton(onClick = { model.lock() }) { Icon(Icons.Filled.Lock, contentDescription = tr("Vergrendelen", "Lock"), tint = NVictColors.TextSecondary) }
    }
}

@Composable
private fun Notice(text: String, color: Color, action: String?, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(NVictColors.Surface)
            .drawBehind { drawRect(color, size = Size(4.dp.toPx(), size.height)) }
            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = NVictColors.Text, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(vertical = 6.dp))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun EntryCard(
    entry: Entry,
    group: Group?,
    now: Long,
    onCopy: (String) -> Unit,
    menu: @Composable (close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val period = entry.period.coerceAtLeast(1)
    val step = now / 1000 / period
    val code = remember(entry.secret, entry.digits, entry.period, entry.algorithm, step) { entry.codeAt(now) }
    val left = Totp.secondsLeft(now, period)
    val stripe = when {
        group == null -> Color.Transparent
        group.color == 0L -> NVictColors.Purple
        else -> Color(group.color)
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NVictColors.Surface)
            .drawBehind { drawRect(stripe, size = Size(4.dp.toPx(), size.height)) }
            .clickable { onCopy(code) }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) open = true
                    }
                }
            }
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EntryIcon(entry, 40.dp)
            GapW(12.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    (if (entry.favorite) "★ " else "") + entry.title, color = NVictColors.Title, fontSize = 15.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val sub = listOf(if (entry.issuer.isNotBlank()) entry.account else "", group?.name ?: "").filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, color = NVictColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (entry.clientName.isNotBlank() || entry.clientId.isNotBlank()) {
                    Text(
                        listOf(entry.clientName, entry.clientId).filter { it.isNotBlank() }.joinToString(" · "),
                        color = NVictColors.Purple, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box {
                IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Menu", tint = NVictColors.TextMuted) }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) { menu { open = false } }
            }
        }
        Gap(8.dp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp)) {
            Text(
                Totp.spaced(code), color = if (left <= 5) NVictColors.Overdue else NVictColors.Cyan,
                fontSize = 28.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold
            )
            GapW(12.dp)
            if (left <= 5) {
                Text(
                    tr("straks ", "next ") + Totp.spaced(entry.codeAt(now + period * 1000L)), color = NVictColors.TextSecondary,
                    fontSize = 13.sp, fontFamily = FontFamily.Monospace
                )
            }
            Box(Modifier.weight(1f))
            Text("$left s", color = NVictColors.TextMuted, fontSize = 12.sp)
        }
        Gap(6.dp)
        LinearProgressIndicator(
            progress = { left / period.toFloat() },
            modifier = Modifier.fillMaxWidth().padding(end = 10.dp).height(3.dp),
            color = if (left <= 5) NVictColors.Overdue else NVictColors.CyanDark,
            trackColor = NVictColors.Line
        )
        if (entry.note.isNotBlank()) {
            Gap(6.dp)
            Text(entry.note, color = NVictColors.TextMuted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 10.dp))
        }
    }
}

@Composable
private fun TrashPane(vault: Vault, now: Long, model: AuthModel) {
    val trashed = vault.trashed.sortedByDescending { it.trashedAt }
    var confirmEmpty by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Prullenbak", "Trash"), color = NVictColors.Title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (trashed.isNotEmpty()) OutlinedButton(onClick = { confirmEmpty = true }) { Text(tr("Prullenbak leegmaken", "Empty trash")) }
        }
        Hint(tr("Verwijderde codes blijven hier 30 dagen staan en gaan daarna definitief weg.", "Deleted codes stay here for 30 days and are then removed for good."))
        Gap(10.dp)
        if (trashed.isEmpty()) Text(tr("De prullenbak is leeg", "The trash is empty"), color = NVictColors.TextSecondary, fontSize = 14.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(trashed, key = { it.id }) { entry ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NVictColors.Surface).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EntryIcon(entry, 34.dp)
                    GapW(12.dp)
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, color = NVictColors.Text, fontSize = 14.sp)
                        val days = vault.daysLeft(entry, now)
                        Text(
                            listOf(entry.account, if (days == 1) tr("nog 1 dag", "1 day left") else tr("nog $days dagen", "$days days left")).filter { it.isNotBlank() }.joinToString(" · "),
                            color = NVictColors.TextMuted, fontSize = 12.sp
                        )
                    }
                    TextButton(onClick = { model.restore(setOf(entry.id)) }) { Text(tr("Terugzetten", "Restore")) }
                    TextButton(onClick = { model.deleteEntry(entry.id) }) { Text(tr("Definitief weg", "Remove for good"), color = NVictColors.Overdue) }
                }
            }
        }
    }
    if (confirmEmpty) {
        ConfirmDialog(
            tr("Prullenbak leegmaken", "Empty trash"), tr("Alle codes in de prullenbak gaan definitief weg, ook op je andere toestellen.", "All codes in the trash are removed for good, on your other devices too."), tr("Leegmaken", "Empty"),
            onConfirm = { confirmEmpty = false; model.emptyTrash() }, onCancel = { confirmEmpty = false }
        )
    }
}
