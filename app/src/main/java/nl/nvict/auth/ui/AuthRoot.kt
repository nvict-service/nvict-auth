package nl.nvict.auth.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import nl.nvict.auth.AuthViewModel
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.Group

/** Wat de schermen van het toestel nodig hebben; ingevuld door MainActivity. */
class Host(
    val version: String,
    val scanQr: () -> Unit,
    val pickImport: () -> Unit,
    val exportBackup: (password: String) -> Unit,
    val pickImage: ((String?) -> Unit) -> Unit,
    val copyCode: (String) -> Unit,
    val bioUnlock: () -> Unit,
    val bioEnable: () -> Unit
)

private enum class Screen { LIST, EDIT, GROUPS, SETTINGS }

@Composable
fun AuthRoot(vm: AuthViewModel, state: AuthViewModel.UiState, host: Host) {
    // Na het maken van de kluis meteen de vingerafdruk aanzetten als dat aangevinkt was
    var wantBio by remember { mutableStateOf(false) }
    LaunchedEffect(state.stage) {
        if (state.stage == AuthViewModel.Stage.OPEN && wantBio) {
            wantBio = false
            host.bioEnable()
        }
    }
    when (state.stage) {
        AuthViewModel.Stage.LOADING -> Box(Modifier.fillMaxSize())
        AuthViewModel.Stage.SETUP -> SetupScreen(state.busy, state.error) { code, withBio ->
            wantBio = withBio
            vm.setup(code)
        }
        AuthViewModel.Stage.LOCKED -> LockScreen(
            bioEnabled = state.bioEnabled,
            busy = state.busy,
            error = state.error,
            onCode = vm::unlockWithCode,
            onBio = host.bioUnlock
        )
        AuthViewModel.Stage.OPEN -> OpenRoot(vm, state, host)
    }
}

@Composable
private fun OpenRoot(vm: AuthViewModel, state: AuthViewModel.UiState, host: Host) {
    var screen by remember { mutableStateOf(Screen.LIST) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var editingNew by remember { mutableStateOf(false) }
    // Bij het scannen van veel codes achter elkaar: de laatst gekozen groep staat alvast ingevuld
    var lastGroup by remember { mutableStateOf("") }
    var scanned by remember { mutableStateOf(false) }

    // Een gescande code gaat eerst naar het invoerscherm (groep en logo kiezen)
    LaunchedEffect(state.draft) {
        val draft = state.draft
        if (draft != null) {
            editing = if (draft.groupId.isEmpty() && state.vault.group(lastGroup) != null) draft.copy(groupId = lastGroup) else draft
            editingNew = true
            scanned = true
            screen = Screen.EDIT
            vm.setDraft(null)
        }
    }

    BackHandler(enabled = screen != Screen.LIST) { screen = Screen.LIST }

    val saveAndScan: ((Entry) -> Unit)? = if (editingNew && scanned) {
        { saved: Entry ->
            vm.saveEntry(saved)
            lastGroup = saved.groupId
            screen = Screen.LIST
            host.scanQr()
        }
    } else null

    val entry = editing
    when {
        screen == Screen.EDIT && entry != null -> key(entry.id) {
            EditScreen(
                original = entry,
                isNew = editingNew,
                groups = state.vault.visibleGroups,
                onSave = { saved ->
                    vm.saveEntry(saved)
                    lastGroup = saved.groupId
                    screen = Screen.LIST
                },
                onSaveAndScan = saveAndScan,
                onNewGroup = { name ->
                    val group = Group(name = name)
                    vm.change { v, t -> v.saveGroup(group, t) }
                    group.id
                },
                onPickImage = host.pickImage,
                onCancel = { screen = Screen.LIST }
            )
        }
        screen == Screen.GROUPS -> GroupsScreen(
            vault = state.vault,
            onSave = { group -> vm.change { v, t -> v.saveGroup(group, t) } },
            onMove = { group, up -> vm.change { v, t -> v.moveGroup(group.id, up, t) } },
            onDelete = { group -> vm.change { v, t -> v.deleteGroup(group.id, t) } },
            onBack = { screen = Screen.LIST }
        )
        screen == Screen.SETTINGS -> SettingsScreen(
            state = state,
            version = host.version,
            onBioOn = host.bioEnable,
            onBioOff = vm::disableBio,
            onChangeCode = vm::changeCode,
            onLockDelay = vm::setLockDelay,
            onClipSeconds = vm::setClipSeconds,
            onExport = host.exportBackup,
            onImport = host.pickImport,
            onSyncConnect = vm::syncConnect,
            onSyncNow = vm::syncNow,
            onSyncOff = vm::syncDisconnect,
            onBack = { screen = Screen.LIST }
        )
        else -> ListScreen(
            vault = state.vault,
            onCopy = host.copyCode,
            onEdit = { e ->
                editing = e
                editingNew = false
                scanned = false
                screen = Screen.EDIT
            },
            onDelete = { e -> vm.deleteEntry(e.id) },
            onScan = host.scanQr,
            onManual = {
                editing = Entry()
                editingNew = true
                scanned = false
                screen = Screen.EDIT
            },
            onImport = host.pickImport,
            onGroups = { screen = Screen.GROUPS },
            onSettings = { screen = Screen.SETTINGS },
            onLock = vm::lock
        )
    }

    if (state.backupToRestore != null) {
        PasswordDialog(
            title = "Back-up terugzetten",
            text = "Vul het wachtwoord van dit back-upbestand in. Wat al in de kluis staat blijft staan.",
            confirm = "Terugzetten",
            repeat = false,
            busy = state.busy,
            onConfirm = vm::restoreBackup,
            onCancel = vm::cancelRestore
        )
    }
}
