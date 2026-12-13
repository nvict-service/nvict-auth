package nl.nvict.auth.ui

import nl.nvict.auth.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.core.Group
import nl.nvict.auth.core.Vault

/** Kleuren waaruit een groep kan kiezen (ARGB). */
val GROUP_COLORS = listOf(
    0xFF00D4F8, 0xFF9B6FD0, 0xFF4CAF50, 0xFFFFC94D, 0xFFFF8A3D,
    0xFFFF6B6B, 0xFFE667AF, 0xFF4385C1, 0xFF26A69A, 0xFF9E9E9E
)

/** Groepen beheren: toevoegen, hernoemen, volgorde, verwijderen. */
@Composable
fun GroupsScreen(
    vault: Vault,
    onSave: (Group) -> Unit,
    onMove: (Group, Boolean) -> Unit,
    onDelete: (Group) -> Unit,
    onBack: () -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Group?>(null) }
    var deleting by remember { mutableStateOf<Group?>(null) }
    var coloring by remember { mutableStateOf<Group?>(null) }
    val groups = vault.visibleGroups

    Column(Modifier.fillMaxSize()) {
        AppHeader(tr("Groepen", "Groups"), onBack = onBack) {
            IconButton(onClick = { adding = true }) {
                Icon(Icons.Filled.Add, contentDescription = tr("Groep toevoegen", "Add group"), tint = NVictColors.Cyan)
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (groups.isEmpty()) {
                Text(
                    tr("Nog geen groepen. Met groepen verdeel je je codes over tabbladen, bijvoorbeeld Privé, Zakelijk en Klanten.", "No groups yet. Groups divide your codes over tabs, for example Private, Business and Clients."),
                    color = NVictColors.TextSecondary,
                    modifier = Modifier.padding(12.dp)
                )
                TextButton(onClick = { adding = true }) { Text(tr("Groep toevoegen", "Add group")) }
            }
            groups.forEachIndexed { index, group ->
                AppCard {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(22.dp).clip(CircleShape).background(groupColor(group) ?: NVictColors.Card)
                                .clickable { coloring = group }
                        )
                        GapW(12.dp)
                        Column(Modifier.weight(1f)) {
                            Text(group.name, color = NVictColors.Text)
                            val count = vault.inGroup(group.id).size
                            Text(if (count == 1) tr("1 code", "1 code") else "$count codes", color = NVictColors.TextMuted, fontSize = 12.sp)
                        }
                        IconButton(onClick = { onMove(group, true) }, enabled = index > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = tr("Omhoog", "Up"))
                        }
                        IconButton(onClick = { onMove(group, false) }, enabled = index < groups.size - 1) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = tr("Omlaag", "Down"))
                        }
                        IconButton(onClick = { renaming = group }) {
                            Icon(Icons.Filled.Edit, contentDescription = tr("Naam wijzigen", "Rename"), tint = NVictColors.TextSecondary)
                        }
                        IconButton(onClick = { deleting = group }) {
                            Icon(Icons.Filled.Delete, contentDescription = tr("Verwijderen", "Delete"), tint = NVictColors.TextSecondary)
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        NameDialog(tr("Nieuwe groep", "New group"), "", tr("Toevoegen", "Add"), onConfirm = { name -> adding = false; onSave(Group(name = name)) }, onCancel = { adding = false })
    }
    renaming?.let { group ->
        NameDialog(tr("Naam wijzigen", "Rename"), group.name, tr("Opslaan", "Save"), onConfirm = { name -> renaming = null; onSave(group.copy(name = name)) }, onCancel = { renaming = null })
    }
    coloring?.let { group ->
        AlertDialog(
            onDismissRequest = { coloring = null },
            title = { Text(tr("Kleur van ${group.name}", "Colour of ${group.name}")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GROUP_COLORS.chunked(5).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { argb ->
                                Box(
                                    Modifier.size(40.dp).clip(CircleShape).background(Color(argb.toInt()))
                                        .clickable { coloring = null; onSave(group.copy(color = argb)) },
                                    contentAlignment = Alignment.Center
                                ) { if (group.color == argb) Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White) }
                            }
                        }
                    }
                    TextButton(onClick = { coloring = null; onSave(group.copy(color = 0)) }) { Text(tr("Geen kleur", "No colour")) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { coloring = null }) { Text(tr("Annuleren", "Cancel")) } }
        )
    }

    deleting?.let { group ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr("Groep verwijderen?", "Delete group?")) },
            text = { Text(tr("De groep \"${group.name}\" verdwijnt. De codes erin blijven bestaan en staan daarna onder \"Zonder groep\".", "The group \"${group.name}\" disappears. The codes in it stay and are then listed under \"No group\".")) },
            confirmButton = { TextButton(onClick = { deleting = null; onDelete(group) }) { Text(tr("Verwijderen", "Delete"), color = NVictColors.Overdue) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Annuleren", "Cancel")) } }
        )
    }
}
