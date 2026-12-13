package nl.nvict.auth.ui

import nl.nvict.auth.core.tr
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import nl.nvict.auth.AuthViewModel
import nl.nvict.auth.Qr
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.Group
import nl.nvict.auth.core.OtpAuth
import nl.nvict.auth.core.Totp
import nl.nvict.auth.core.Vault
import kotlin.math.abs
import kotlin.math.roundToInt

/** Tabblad "Alle" en "Zonder groep"; de andere tabbladen hebben het id van de groep als sleutel. */
private const val TAB_ALL = ""
private const val TAB_NONE = "-"

private enum class Mode { NORMAL, SELECT, REORDER }

private val StarYellow = Color(0xFFFFC94D)

/** Wat het hoofdscherm kan laten doen. */
class ListActions(
    val copy: (String) -> Unit,
    val edit: (Entry) -> Unit,
    val trash: (Set<String>) -> Unit,
    val favorite: (Set<String>, Boolean) -> Unit,
    val move: (Set<String>, String) -> Unit,
    /** Klant kiezen in IDP lite voor deze codes; null = IDP lite staat niet op dit toestel. */
    val client: ((Set<String>) -> Unit)?,
    /** Terug van de codes van één klant naar alle codes. */
    val clearClient: () -> Unit,
    val newGroup: (String) -> String,
    val reorder: (List<String>) -> Unit,
    val sortCustom: (Boolean) -> Unit,
    val scan: () -> Unit,
    val scanImage: () -> Unit,
    val manual: () -> Unit,
    val importFile: () -> Unit,
    val groups: () -> Unit,
    val trashScreen: () -> Unit,
    val settings: () -> Unit,
    val lock: () -> Unit
)

/**
 * Hoofdscherm: de codes per groep, met zoeken. Tikken kopieert, vegen naar links = bewerken, naar rechts =
 * naar een groep, lang drukken = menu. Vanuit het menu: meerdere codes selecteren en de volgorde wijzigen.
 */
@Composable
fun ListScreen(state: AuthViewModel.UiState, actions: ListActions, openTab: String, onTab: (String) -> Unit) {
    val vault = state.vault
    // Het open tabblad wordt hoger bewaard, zodat het blijft staan na het bewerken of scannen van een code
    var tab = openTab
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var mode by remember { mutableStateOf(Mode.NORMAL) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Set<String>?>(null) }
    var showQr by remember { mutableStateOf<Entry?>(null) }
    var showNote by remember { mutableStateOf<Entry?>(null) }
    var hideBackupHint by rememberSaveable { mutableStateOf(false) }

    val groups = vault.visibleGroups
    val ungrouped = vault.ungrouped
    // Groep intussen verwijderd: terug naar Alle
    if (tab != TAB_ALL && tab != TAB_NONE && groups.none { it.id == tab }) tab = TAB_ALL
    if (tab == TAB_NONE && (ungrouped.isEmpty() || groups.isEmpty())) tab = TAB_ALL
    if (tab != openTab) LaunchedEffect(tab) { onTab(tab) }

    val inTab = when (tab) {
        TAB_ALL -> vault.visible
        TAB_NONE -> ungrouped
        else -> vault.inGroup(tab)
    }
    // Geopend vanuit IDP lite: alleen de codes van die klant, uit alle groepen
    val client = state.clientFilter
    // Zoeken gaat altijd over alle codes, niet alleen het open tabblad
    val shown = vault.ordered(
        when {
            searching && query.isNotBlank() -> vault.search(query)
            client != null -> vault.forClient(client.id)
            else -> inTab
        },
        state.sortCustom
    )
    // Codes die intussen weg zijn (ander toestel, prullenbak) vallen uit de selectie
    val visibleIds = vault.visible.map { it.id }.toSet()
    if (selected.any { it !in visibleIds }) selected = selected.filter { it in visibleIds }.toSet()

    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(500)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            when (mode) {
                Mode.SELECT -> {
                    AppHeader(if (selected.size == 1) tr("1 geselecteerd", "1 selected") else "${selected.size} geselecteerd", onBack = { mode = Mode.NORMAL; selected = emptySet() })
                    Row(
                        Modifier.fillMaxWidth().background(NVictColors.Header).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val any = selected.isNotEmpty()
                        TextButton(onClick = { selected = if (selected.size == shown.size) emptySet() else shown.map { it.id }.toSet() }) {
                            Text(if (selected.size == shown.size && any) tr("Niets", "None") else tr("Alles", "All"))
                        }
                        TextButton(onClick = { moving = selected }, enabled = any) { Text(tr("Naar groep", "To group")) }
                        actions.client?.let { pick ->
                            TextButton(onClick = { pick(selected); mode = Mode.NORMAL; selected = emptySet() }, enabled = any) { Text(tr("Klant", "Client")) }
                        }
                        val allFavorite = any && shown.filter { it.id in selected }.all { it.favorite }
                        TextButton(onClick = { actions.favorite(selected, !allFavorite) }, enabled = any) {
                            Text(if (allFavorite) tr("Losmaken", "Unpin") else tr("Vastzetten", "Pin"))
                        }
                        TextButton(onClick = { actions.trash(selected); selected = emptySet(); mode = Mode.NORMAL }, enabled = any) {
                            Text(tr("Verwijderen", "Delete"), color = if (any) NVictColors.Overdue else NVictColors.TextMuted)
                        }
                    }
                }
                Mode.REORDER -> Unit // de kop staat bij de lijst zelf, die de nieuwe volgorde kent
                Mode.NORMAL -> {
                    AppHeader("NVict Auth") {
                        IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                            Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, contentDescription = tr("Zoeken", "Search"), tint = NVictColors.Text)
                        }
                        IconButton(onClick = actions.lock) {
                            Icon(Icons.Filled.Lock, contentDescription = tr("Vergrendelen", "Lock"), tint = NVictColors.Text)
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Menu", tint = NVictColors.Text)
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(tr("Op naam", "By name")) },
                                    leadingIcon = { Icon(Icons.Filled.SortByAlpha, contentDescription = null) },
                                    trailingIcon = { if (!state.sortCustom) Icon(Icons.Filled.Check, contentDescription = null) },
                                    onClick = { menu = false; actions.sortCustom(false) }
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Eigen volgorde", "Custom order")) },
                                    leadingIcon = { Icon(Icons.Filled.SwapVert, contentDescription = null) },
                                    trailingIcon = { if (state.sortCustom) Icon(Icons.Filled.Check, contentDescription = null) },
                                    onClick = { menu = false; actions.sortCustom(true) }
                                )
                                DropdownMenuItem(text = { Text(tr("Volgorde wijzigen", "Change order")) }, leadingIcon = { Icon(Icons.Filled.Reorder, contentDescription = null) }, enabled = shown.size > 1, onClick = {
                                    menu = false
                                    searching = false
                                    query = ""
                                    mode = Mode.REORDER
                                })
                                HorizontalDivider()
                                DropdownMenuItem(text = { Text(tr("Selecteren", "Select")) }, leadingIcon = { Icon(Icons.Filled.Checklist, contentDescription = null) }, enabled = shown.isNotEmpty(), onClick = { menu = false; mode = Mode.SELECT })
                                DropdownMenuItem(text = { Text(tr("Groepen", "Groups")) }, leadingIcon = { Icon(Icons.Filled.Folder, contentDescription = null) }, onClick = { menu = false; actions.groups() })
                                val inTrash = vault.trashed.size
                                DropdownMenuItem(text = { Text(if (inTrash > 0) tr("Prullenbak ($inTrash)", "Trash ($inTrash)") else tr("Prullenbak", "Trash")) }, leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) }, onClick = { menu = false; actions.trashScreen() })
                                DropdownMenuItem(text = { Text(tr("Instellingen", "Settings")) }, leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) }, onClick = { menu = false; actions.settings() })
                            }
                        }
                    }
                }
            }

            if (mode == Mode.REORDER) {
                // Zoeken staat uit in deze stand, dus dit is het open tabblad in de eigen volgorde
                ReorderList(
                    initial = vault.ordered(if (client != null) vault.forClient(client.id) else inTab, true),
                    onSave = { ids -> actions.reorder(ids); mode = Mode.NORMAL },
                    onCancel = { mode = Mode.NORMAL }
                )
            } else {
                if (searching && mode == Mode.NORMAL) {
                    val focus = remember { FocusRequester() }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(tr("Zoeken in alle codes", "Search all codes")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).focusRequester(focus)
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                } else if (client != null) {
                    Row(
                        Modifier.fillMaxWidth().background(NVictColors.Header).padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(client.name, color = NVictColors.Title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tr("Klant ${client.id} · ${if (shown.size == 1) "1 code" else "${shown.size} codes"}", "Client ${client.id} · ${if (shown.size == 1) "1 code" else "${shown.size} codes"}"), color = NVictColors.TextSecondary, fontSize = 12.sp)
                        }
                        TextButton(onClick = actions.clearClient) { Text(tr("Alle codes", "All codes")) }
                    }
                } else if (groups.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().background(NVictColors.Header).horizontalScroll(rememberScrollState())) {
                        GroupTab(tr("Alle", "All"), vault.visible.size, tab == TAB_ALL, NVictColors.Purple) { onTab(TAB_ALL) }
                        groups.forEach { g ->
                            GroupTab(g.name, vault.inGroup(g.id).size, tab == g.id, groupColor(g) ?: NVictColors.Purple) { onTab(g.id) }
                        }
                        if (ungrouped.isNotEmpty()) GroupTab(tr("Zonder groep", "No group"), ungrouped.size, tab == TAB_NONE, NVictColors.Purple) { onTab(TAB_NONE) }
                    }
                }

                if (mode == Mode.NORMAL && !searching) {
                    if (state.clockOffset != 0L) {
                        Notice(
                            text = tr("De klok van je telefoon loopt ${abs(state.clockOffset)} seconden ", "The clock of your phone is ${abs(state.clockOffset)} seconds ") +
                                (if (state.clockOffset > 0) tr("achter", "behind") else tr("voor", "ahead of")) +
                                tr(" op je eigen server. Codes kunnen daardoor geweigerd worden. Zet de tijd van je telefoon op automatisch.", " your own server. Codes may be refused because of that. Set the time of your phone to automatic."),
                            warn = true
                        )
                    }
                    val missing = state.notBackedUp
                    if (missing > 0 && !hideBackupHint) {
                        Notice(
                            text = when {
                                state.backedUp == null -> tr("Je hebt nog geen back-upbestand gemaakt.", "You have not made a backup file yet.")
                                missing == 1 -> tr("1 code staat nog niet in een back-upbestand.", "1 code is not in a backup file yet.")
                                else -> tr("$missing codes staan nog niet in een back-upbestand.", "$missing codes are not in a backup file yet.")
                            },
                            warn = false,
                            action = tr("Back-up maken", "Make backup"),
                            onAction = actions.settings,
                            onLater = { hideBackupHint = true }
                        )
                    }
                }

                if (shown.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            when {
                                searching && query.isNotBlank() -> tr("Niets gevonden", "Nothing found")
                                client != null -> tr("Nog geen codes bij deze klant.\nTik op + om er een toe te voegen, of koppel een bestaande code via Bewerken › Klant.", "No codes for this client yet.\nTap + to add one, or link an existing code through Edit › Client.")
                                vault.visible.isEmpty() -> tr("Nog geen codes.\nTik op + om er een toe te voegen.", "No codes yet.\nTap + to add one.")
                                else -> tr("Geen codes in deze groep", "No codes in this group")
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
                            val group = vault.group(entry.groupId)
                            // De groepsnaam alleen tonen waar codes uit meer groepen door elkaar staan
                            val groupName = if (tab == TAB_ALL || searching || client != null) group?.name else null
                            if (mode == Mode.SELECT) {
                                val checked = entry.id in selected
                                EntryCard(
                                    entry = entry, groupName = groupName, stripe = group?.let { groupColor(it) }, now = now,
                                    leading = { Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 10.dp)) },
                                    onClick = { selected = if (checked) selected - entry.id else selected + entry.id },
                                    onLongClick = null
                                )
                            } else {
                                SwipeEntry(
                                    entry = entry, groupName = groupName, stripe = group?.let { groupColor(it) }, now = now,
                                    onCopy = actions.copy,
                                    onEdit = { actions.edit(entry) },
                                    onMove = { moving = setOf(entry.id) },
                                    onFavorite = { actions.favorite(setOf(entry.id), !entry.favorite) },
                                    onQr = { showQr = entry },
                                    onNote = { showNote = entry },
                                    onSelect = { mode = Mode.SELECT; selected = setOf(entry.id) },
                                    onReorder = {
                                        searching = false
                                        query = ""
                                        mode = Mode.REORDER
                                    },
                                    onTrash = { actions.trash(setOf(entry.id)) }
                                )
                            }
                        }
                    }
                }
            }
        }
        if (mode == Mode.NORMAL) {
            FloatingActionButton(
                onClick = { adding = true },
                containerColor = NVictColors.Cyan,
                contentColor = NVictColors.OnAccent,
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
            ) { Icon(Icons.Filled.Add, contentDescription = tr("Code toevoegen", "Add code")) }
        }
    }

    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(tr("Code toevoegen", "Add code")) },
            text = {
                Column {
                    AddOption(tr("QR-code scannen", "Scan QR code"), tr("Met de camera", "With the camera")) { adding = false; actions.scan() }
                    AddOption(tr("QR-code uit een afbeelding", "QR code from an image"), tr("Een schermafbeelding of foto uit je galerij", "A screenshot or photo from your gallery")) { adding = false; actions.scanImage() }
                    AddOption(tr("Handmatig invoeren", "Enter by hand"), tr("De sleutel overtypen of plakken", "Type or paste the key")) { adding = false; actions.manual() }
                    AddOption(tr("Importeren uit bestand", "Import from file"), tr("Een back-up van NVict Auth of een tekstbestand met otpauth-regels", "A backup of NVict Auth or a text file with otpauth lines")) { adding = false; actions.importFile() }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { adding = false }) { Text(tr("Annuleren", "Cancel")) } }
        )
    }

    moving?.let { ids ->
        GroupPickDialog(
            groups = groups,
            current = if (ids.size == 1) vault.visible.firstOrNull { it.id in ids }?.groupId else null,
            onPick = { groupId ->
                actions.move(ids, groupId)
                moving = null
                if (mode == Mode.SELECT) {
                    mode = Mode.NORMAL
                    selected = emptySet()
                }
            },
            onNewGroup = actions.newGroup,
            onCancel = { moving = null }
        )
    }

    showQr?.let { entry ->
        val bitmap = remember(entry.id) { Qr.encode(OtpAuth.toUri(entry)) }
        AlertDialog(
            onDismissRequest = { showQr = null },
            title = { Text(entry.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(bitmap.asImageBitmap(), contentDescription = tr("QR-code", "QR code"), modifier = Modifier.size(240.dp).clip(RoundedCornerShape(8.dp)))
                    Text(
                        tr("Scan deze code met het andere toestel of de andere app. Wie deze code scant kan dezelfde inlogcodes maken: ", "Scan this code with the other device or the other app. Whoever scans this code can make the same login codes: ") +
                            tr("laat hem aan niemand zien.", "do not show it to anyone."),
                        color = NVictColors.TextSecondary, fontSize = 13.sp
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showQr = null }) { Text(tr("Sluiten", "Close")) } }
        )
    }

    showNote?.let { entry ->
        AlertDialog(
            onDismissRequest = { showNote = null },
            title = { Text(entry.title) },
            text = {
                SelectionContainer {
                    Text(entry.note, color = NVictColors.Text, modifier = Modifier.verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = { TextButton(onClick = { showNote = null }) { Text(tr("Sluiten", "Close")) } },
            dismissButton = { TextButton(onClick = { showNote = null; actions.copy(entry.note) }) { Text(tr("Kopiëren", "Copy")) } }
        )
    }
}

/** Kleur van een groep, of null als er geen gekozen is. */
fun groupColor(group: Group): Color? = if (group.color == 0L) null else Color(group.color.toInt())

/** Melding boven de lijst (klok wijkt af, back-up ontbreekt). */
@Composable
private fun Notice(text: String, warn: Boolean, action: String? = null, onAction: () -> Unit = {}, onLater: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp).clip(RoundedCornerShape(12.dp))
            .background(if (warn) NVictColors.Warn else NVictColors.Notice).padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = if (action == null) 10.dp else 0.dp)
    ) {
        Text(text, color = NVictColors.Text, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp))
        if (action != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (onLater != null) TextButton(onClick = onLater) { Text(tr("Later", "Later"), color = NVictColors.TextSecondary) }
                TextButton(onClick = onAction) { Text(action) }
            }
        }
    }
}

@Composable
private fun GroupTab(name: String, count: Int, selected: Boolean, color: Color, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClick = onClick).padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.padding(top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                color = if (selected) NVictColors.Title else NVictColors.TextSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 14.sp,
                maxLines = 1
            )
            Text(" $count", color = NVictColors.TextMuted, fontSize = 12.sp)
        }
        Box(Modifier.width(36.dp).height(3.dp).background(if (selected) color else Color.Transparent, RoundedCornerShape(2.dp)))
    }
}

@Composable
private fun AddOption(title: String, text: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp)) {
        Text(title, color = NVictColors.Cyan, fontWeight = FontWeight.Medium)
        Text(text, color = NVictColors.TextSecondary, fontSize = 13.sp)
    }
}

/** Groep kiezen voor één of meer codes; [current] = de groep die nu aangevinkt staat (null = geen vinkje). */
@Composable
fun GroupPickDialog(groups: List<Group>, current: String?, onPick: (String) -> Unit, onNewGroup: (String) -> String, onCancel: () -> Unit) {
    var naming by remember { mutableStateOf(false) }
    if (naming) {
        NameDialog(tr("Nieuwe groep", "New group"), "", tr("Toevoegen", "Add"), onConfirm = { name -> onPick(onNewGroup(name)) }, onCancel = { naming = false })
        return
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(tr("Naar groep", "To group")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PickRow(tr("Geen groep", "No group"), current != null && groups.none { it.id == current }) { onPick("") }
                groups.forEach { g -> PickRow(g.name, g.id == current, dot = groupColor(g)) { onPick(g.id) } }
                PickRow(tr("Nieuwe groep…", "New group…"), false, NVictColors.Cyan) { naming = true }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Annuleren", "Cancel")) } }
    )
}

@Composable
fun PickRow(text: String, selected: Boolean, color: Color = NVictColors.Text, dot: Color? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot != null) {
            Box(Modifier.size(10.dp).background(dot, RoundedCornerShape(5.dp)))
            GapW(10.dp)
        }
        Text(text, color = if (selected) NVictColors.Cyan else color, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = NVictColors.Cyan, modifier = Modifier.size(18.dp))
    }
}

/** Een code in de lijst met vegen (links = bewerken, rechts = naar groep) en het menu bij lang drukken. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeEntry(
    entry: Entry,
    groupName: String?,
    stripe: Color?,
    now: Long,
    onCopy: (String) -> Unit,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onFavorite: () -> Unit,
    onQr: () -> Unit,
    onNote: () -> Unit,
    onSelect: () -> Unit,
    onReorder: () -> Unit,
    onTrash: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val edit by rememberUpdatedState(onEdit)
    val move by rememberUpdatedState(onMove)
    // De regel schuift altijd terug; het vegen zelf is de opdracht
    val swipe = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        when (value) {
            SwipeToDismissBoxValue.EndToStart -> edit()
            SwipeToDismissBoxValue.StartToEnd -> move()
            SwipeToDismissBoxValue.Settled -> Unit
        }
        false
    })
    Box {
        SwipeToDismissBox(
            state = swipe,
            backgroundContent = {
                val toEdit = swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart
                val toMove = swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                        .background(if (toEdit) NVictColors.CyanDark else if (toMove) NVictColors.LogoPurple else Color.Transparent)
                        .padding(horizontal = 20.dp),
                    contentAlignment = if (toEdit) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    if (toEdit) Text(tr("Bewerken", "Edit"), color = NVictColors.OnAccent, fontWeight = FontWeight.SemiBold)
                    if (toMove) Text(tr("Naar groep", "To group"), color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        ) {
            EntryCard(
                entry = entry, groupName = groupName, stripe = stripe, now = now, leading = null,
                onClick = { onCopy(entry.codeAt(System.currentTimeMillis())) },
                onLongClick = { menu = true }
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(tr("Bewerken", "Edit")) }, leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) }, onClick = { menu = false; onEdit() })
            DropdownMenuItem(
                text = { Text(if (entry.favorite) tr("Losmaken", "Unpin") else tr("Bovenaan vastzetten", "Pin to the top")) },
                leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) }, onClick = { menu = false; onFavorite() }
            )
            DropdownMenuItem(text = { Text(tr("Naar groep", "To group")) }, leadingIcon = { Icon(Icons.Filled.Folder, contentDescription = null) }, onClick = { menu = false; onMove() })
            if (entry.note.isNotBlank()) {
                DropdownMenuItem(text = { Text(tr("Notitie tonen", "Show note")) }, leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) }, onClick = { menu = false; onNote() })
            }
            DropdownMenuItem(text = { Text(tr("QR-code tonen", "Show QR code")) }, leadingIcon = { Icon(Icons.Filled.QrCode, contentDescription = null) }, onClick = { menu = false; onQr() })
            DropdownMenuItem(text = { Text(tr("Selecteren", "Select")) }, leadingIcon = { Icon(Icons.Filled.Checklist, contentDescription = null) }, onClick = { menu = false; onSelect() })
            DropdownMenuItem(text = { Text(tr("Volgorde wijzigen", "Change order")) }, leadingIcon = { Icon(Icons.Filled.Reorder, contentDescription = null) }, onClick = { menu = false; onReorder() })
            DropdownMenuItem(
                text = { Text(tr("Verwijderen", "Delete"), color = NVictColors.Overdue) },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = NVictColors.Overdue) }, onClick = { menu = false; onTrash() }
            )
        }
    }
}

/** De regel van één code: logo, naam, code met aftelling. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryCard(
    entry: Entry,
    groupName: String?,
    stripe: Color?,
    now: Long,
    leading: (@Composable () -> Unit)?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    val counter = Totp.counter(now, entry.period)
    val code = remember(entry.secret, entry.digits, entry.period, entry.algorithm, counter) { entry.codeAt(now) }
    val left = Totp.secondsLeft(now, entry.period)
    val ending = left <= 5
    // In de laatste seconden staat de volgende code er alvast bij
    val next = remember(entry.secret, entry.digits, entry.period, entry.algorithm, counter, ending) {
        if (ending) entry.codeAt(now + entry.period * 1000L) else ""
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NVictColors.Surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = if (stripe != null) 0.dp else 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (stripe != null) {
            Box(Modifier.width(4.dp).height(42.dp).background(stripe, RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)))
            GapW(8.dp)
        }
        if (leading != null) leading()
        EntryIcon(entry, 42.dp)
        GapW(12.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.title, color = NVictColors.Title, fontWeight = FontWeight.Medium, fontSize = 16.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                if (entry.favorite) {
                    Icon(Icons.Filled.Star, contentDescription = tr("Vastgezet", "Pinned"), tint = StarYellow, modifier = Modifier.padding(start = 4.dp).size(14.dp))
                }
            }
            if (entry.issuer.isNotBlank() && entry.account.isNotBlank()) {
                Text(entry.account, color = NVictColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (groupName != null) {
                Text(groupName, color = stripe ?: NVictColors.Purple, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (entry.clientId.isNotEmpty()) {
                Text(entry.clientName.ifBlank { entry.clientId }, color = NVictColors.CyanDark, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        GapW(8.dp)
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Totp.spaced(code),
                color = if (ending) NVictColors.Overdue else NVictColors.Cyan,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                maxLines = 1
            )
            if (next.isNotEmpty()) {
                Text(tr("straks ${Totp.spaced(next)}", "next ${Totp.spaced(next)}"), color = NVictColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1)
            }
        }
        GapW(10.dp)
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { left / entry.period.coerceAtLeast(1).toFloat() },
                modifier = Modifier.size(30.dp),
                color = if (ending) NVictColors.Overdue else NVictColors.Purple,
                strokeWidth = 3.dp,
                trackColor = NVictColors.Line
            )
            Text("$left", color = NVictColors.TextSecondary, fontSize = 10.sp)
        }
    }
}

/**
 * Volgorde wijzigen: een regel verslepen aan het greepje rechts (meteen) of door de regel even vast te houden,
 * of met de pijltjes. Het slepen wordt door de lijst als geheel afgehandeld (één aanraakgebied), zodat het
 * doorloopt terwijl regels van plek wisselen; bij de boven- en onderrand schuift de lijst vanzelf mee.
 */
@Composable
private fun ReorderList(initial: List<Entry>, onSave: (List<String>) -> Unit, onCancel: () -> Unit) {
    val items = remember { mutableStateListOf<Entry>().apply { addAll(initial) } }
    val scroll = rememberScrollState()
    var dragging by remember { mutableStateOf<String?>(null) }
    // Plek van de vinger en van het vastgepakte punt binnen de regel, gemeten vanaf de bovenkant van de lijst
    var fingerY by remember { mutableFloatStateOf(0f) }
    var grab by remember { mutableFloatStateOf(0f) }
    var viewport by remember { mutableStateOf(0) }
    val haptic = LocalHapticFeedback.current
    val rowHeight = 60.dp
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }
    val handlePx = with(LocalDensity.current) { 52.dp.toPx() }

    fun move(id: String, by: Int) {
        val from = items.indexOfFirst { it.id == id }
        val to = from + by
        if (from < 0 || to < 0 || to > items.lastIndex) return
        items.add(to, items.removeAt(from))
    }

    /** Zet de gesleepte regel op de plek waar hij nu boven hangt. */
    fun settle() {
        val id = dragging ?: return
        val from = items.indexOfFirst { it.id == id }
        if (from < 0) return
        val to = ((fingerY - grab + rowPx / 2) / rowPx).toInt().coerceIn(0, items.lastIndex)
        if (to != from) items.add(to, items.removeAt(from))
    }

    // Bij de rand van het scherm schuift de lijst mee zolang er gesleept wordt
    LaunchedEffect(dragging) {
        if (dragging == null) return@LaunchedEffect
        while (true) {
            val inView = fingerY - scroll.value
            val edge = rowPx * 1.2f
            val speed = when {
                inView < edge -> -((edge - inView) / edge).coerceIn(0f, 1f) * rowPx * 0.35f
                viewport > 0 && inView > viewport - edge -> ((inView - (viewport - edge)) / edge).coerceIn(0f, 1f) * rowPx * 0.35f
                else -> 0f
            }
            if (speed != 0f) {
                val moved = scroll.scrollBy(speed)
                if (moved != 0f) {
                    fingerY += moved
                    settle()
                }
            }
            withFrameNanos { }
        }
    }

    AppHeader(tr("Volgorde wijzigen", "Change order"), onBack = onCancel) {
        IconButton(onClick = { onSave(items.map { it.id }) }) {
            Icon(Icons.Filled.Check, contentDescription = tr("Opslaan", "Save"), tint = NVictColors.Cyan)
        }
    }
    Text(
        tr("Sleep aan de streepjes rechts, houd een regel even vast om hem te verslepen, of gebruik de pijltjes. Tik op het vinkje om op te slaan.", "Drag the handle on the right, hold a row for a moment to drag it, or use the arrows. Tap the check mark to save."),
        color = NVictColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
    Column(Modifier.fillMaxSize().onSizeChanged { viewport = it.height }.verticalScroll(scroll).padding(horizontal = 12.dp).padding(bottom = 32.dp)) {
        Column(
            Modifier.fillMaxWidth().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val index = (down.position.y / rowPx).toInt()
                    if (down.position.y < 0f || index !in items.indices) return@awaitEachGesture
                    // Op het greepje begint het slepen meteen; elders na even vasthouden (kort vegen blijft scrollen)
                    val onHandle = down.position.x >= size.width - handlePx
                    val start = if (onHandle) down else awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    if (!onHandle) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val now = items.indexOfFirst { it.id == items[index].id }
                    grab = start.position.y - now * rowPx
                    fingerY = start.position.y
                    dragging = items[index].id
                    drag(start.id) { change ->
                        fingerY = change.position.y
                        change.consume()
                        settle()
                    }
                    dragging = null
                }
            }
        ) {
            items.forEachIndexed { index, entry ->
                key(entry.id) {
                    val active = dragging == entry.id
                    Row(
                        Modifier.fillMaxWidth().height(rowHeight).zIndex(if (active) 1f else 0f)
                            .offset { IntOffset(0, if (active) (fingerY - grab - index * rowPx).roundToInt() else 0) }
                            .padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (active) NVictColors.Active else NVictColors.Surface).padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EntryIcon(entry, 34.dp)
                        GapW(12.dp)
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, color = NVictColors.Title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (entry.issuer.isNotBlank() && entry.account.isNotBlank()) {
                                Text(entry.account, color = NVictColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (entry.favorite) Icon(Icons.Filled.Star, contentDescription = null, tint = StarYellow, modifier = Modifier.size(14.dp))
                        IconButton(onClick = { move(entry.id, -1) }, enabled = index > 0, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = tr("Omhoog", "Up"))
                        }
                        IconButton(onClick = { move(entry.id, 1) }, enabled = index < items.lastIndex, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = tr("Omlaag", "Down"))
                        }
                        Box(Modifier.size(width = 52.dp, height = rowHeight), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Menu, contentDescription = tr("Verslepen", "Drag"), tint = if (active) NVictColors.Cyan else NVictColors.TextSecondary)
                        }
                    }
                }
            }
        }
        Text(
            tr("Vastgezette codes blijven in de lijst altijd bovenaan staan.", "Pinned codes always stay at the top of the list."),
            color = NVictColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, start = 4.dp)
        )
    }
}
