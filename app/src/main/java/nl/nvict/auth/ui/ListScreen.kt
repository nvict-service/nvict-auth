package nl.nvict.auth.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.Totp
import nl.nvict.auth.core.Vault

/** Tabblad "Alle" en "Zonder groep"; de andere tabbladen hebben het id van de groep als sleutel. */
private const val TAB_ALL = ""
private const val TAB_NONE = "-"

/** Hoofdscherm: de codes, per groep, met zoeken. Tikken op een code kopieert hem. */
@Composable
fun ListScreen(
    vault: Vault,
    onCopy: (String) -> Unit,
    onEdit: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
    onScan: () -> Unit,
    onManual: () -> Unit,
    onImport: () -> Unit,
    onGroups: () -> Unit,
    onSettings: () -> Unit,
    onLock: () -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(TAB_ALL) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Entry?>(null) }

    val groups = vault.visibleGroups
    val ungrouped = vault.ungrouped
    // Groep intussen verwijderd: terug naar Alle
    if (tab != TAB_ALL && tab != TAB_NONE && groups.none { it.id == tab }) tab = TAB_ALL
    if (tab == TAB_NONE && (ungrouped.isEmpty() || groups.isEmpty())) tab = TAB_ALL

    val inTab = when (tab) {
        TAB_ALL -> vault.visible
        TAB_NONE -> ungrouped
        else -> vault.inGroup(tab)
    }
    // Zoeken gaat altijd over alle codes, niet alleen het open tabblad
    val shown = if (searching && query.isNotBlank()) vault.search(query) else inTab

    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(500)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppHeader("NVict Auth") {
                IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                    Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, contentDescription = "Zoeken", tint = NVictColors.Text)
                }
                IconButton(onClick = onLock) {
                    Icon(Icons.Filled.Lock, contentDescription = "Vergrendelen", tint = NVictColors.Text)
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Menu", tint = NVictColors.Text)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Groepen") }, onClick = { menu = false; onGroups() })
                        DropdownMenuItem(text = { Text("Instellingen") }, onClick = { menu = false; onSettings() })
                    }
                }
            }
            if (searching) {
                val focus = remember { FocusRequester() }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Zoeken in alle codes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).focusRequester(focus)
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            } else if (groups.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().background(NVictColors.Header).horizontalScroll(rememberScrollState())) {
                    GroupTab("Alle", vault.visible.size, tab == TAB_ALL) { tab = TAB_ALL }
                    groups.forEach { g -> GroupTab(g.name, vault.inGroup(g.id).size, tab == g.id) { tab = g.id } }
                    if (ungrouped.isNotEmpty()) GroupTab("Zonder groep", ungrouped.size, tab == TAB_NONE) { tab = TAB_NONE }
                }
            }
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        when {
                            searching && query.isNotBlank() -> "Niets gevonden"
                            vault.visible.isEmpty() -> "Nog geen codes.\nTik op + om er een toe te voegen."
                            else -> "Geen codes in deze groep"
                        },
                        color = NVictColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(shown, key = { it.id }) { entry ->
                        EntryRow(
                            entry = entry,
                            // De groepsnaam alleen tonen waar codes uit meer groepen door elkaar staan
                            groupName = if (tab == TAB_ALL || searching) vault.group(entry.groupId)?.name else null,
                            now = now,
                            onCopy = onCopy,
                            onEdit = { onEdit(entry) },
                            onDelete = { deleting = entry }
                        )
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { adding = true },
            containerColor = NVictColors.Cyan,
            contentColor = NVictColors.Header,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
        ) { Icon(Icons.Filled.Add, contentDescription = "Code toevoegen") }
    }

    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Code toevoegen") },
            text = {
                Column {
                    AddOption("QR-code scannen", "De QR-code die je bij het instellen van tweestapsverificatie krijgt") { adding = false; onScan() }
                    AddOption("Handmatig invoeren", "De sleutel overtypen of plakken") { adding = false; onManual() }
                    AddOption("Importeren uit bestand", "Een back-up van NVict Auth of een tekstbestand met otpauth-regels") { adding = false; onImport() }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Annuleren") } }
        )
    }

    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Code verwijderen?") },
            text = {
                Text(
                    "\"${entry.title}\" wordt verwijderd. Zonder deze code kun je bij die dienst niet meer inloggen, " +
                        "tenzij je daar eerst de tweestapsverificatie uitzet of opnieuw instelt."
                )
            },
            confirmButton = {
                TextButton(onClick = { deleting = null; onDelete(entry) }) { Text("Verwijderen", color = NVictColors.Overdue) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuleren") } }
        )
    }
}

@Composable
private fun GroupTab(name: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClick = onClick).padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.padding(top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                color = if (selected) Color.White else NVictColors.TextSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 14.sp,
                maxLines = 1
            )
            Text(" $count", color = NVictColors.TextMuted, fontSize = 12.sp)
        }
        Box(
            Modifier.width(36.dp).height(3.dp)
                .background(if (selected) NVictColors.Purple else Color.Transparent, RoundedCornerShape(2.dp))
        )
    }
}

@Composable
private fun AddOption(title: String, text: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp)) {
        Text(title, color = NVictColors.Cyan, fontWeight = FontWeight.Medium)
        Text(text, color = NVictColors.TextSecondary, fontSize = 13.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(
    entry: Entry,
    groupName: String?,
    now: Long,
    onCopy: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val counter = Totp.counter(now, entry.period)
    val code = remember(entry.secret, entry.digits, entry.period, entry.algorithm, counter) { entry.codeAt(now) }
    val left = Totp.secondsLeft(now, entry.period)
    val ending = left <= 5
    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NVictColors.Surface)
                .combinedClickable(onClick = { onCopy(code) }, onLongClick = { menu = true })
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EntryIcon(entry, 42.dp)
            GapW(12.dp)
            Column(Modifier.weight(1f)) {
                Text(entry.title, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (entry.issuer.isNotBlank() && entry.account.isNotBlank()) {
                    Text(entry.account, color = NVictColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (groupName != null) {
                    Text(groupName, color = NVictColors.Purple, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            GapW(8.dp)
            Text(
                Totp.spaced(code),
                color = if (ending) NVictColors.Overdue else NVictColors.Cyan,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                maxLines = 1
            )
            GapW(10.dp)
            Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { left / entry.period.coerceAtLeast(1).toFloat() },
                    modifier = Modifier.size(30.dp),
                    color = if (ending) NVictColors.Overdue else NVictColors.Purple,
                    strokeWidth = 3.dp,
                    trackColor = Color(0xFF2E2E40)
                )
                Text("$left", color = NVictColors.TextSecondary, fontSize = 10.sp)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Bewerken") }, onClick = { menu = false; onEdit() })
            DropdownMenuItem(text = { Text("Verwijderen", color = NVictColors.Overdue) }, onClick = { menu = false; onDelete() })
        }
    }
}
