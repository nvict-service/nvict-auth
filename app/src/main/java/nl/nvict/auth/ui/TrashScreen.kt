package nl.nvict.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.TRASH_DAYS
import nl.nvict.auth.core.Vault

/** Prullenbak: verwijderde codes blijven hier $TRASH_DAYS dagen staan en zijn zolang terug te zetten. */
@Composable
fun TrashScreen(
    vault: Vault,
    onRestore: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
    onEmpty: () -> Unit,
    onBack: () -> Unit
) {
    var deleting by remember { mutableStateOf<Entry?>(null) }
    var emptying by remember { mutableStateOf(false) }
    val trashed = vault.trashed
    val now = System.currentTimeMillis()

    Column(Modifier.fillMaxSize()) {
        AppHeader("Prullenbak", onBack = onBack) {
            if (trashed.isNotEmpty()) TextButton(onClick = { emptying = true }) { Text("Legen", color = NVictColors.Overdue) }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                if (trashed.isEmpty()) "De prullenbak is leeg. Verwijderde codes blijven hier $TRASH_DAYS dagen staan."
                else "Verwijderde codes blijven $TRASH_DAYS dagen staan en gaan daarna definitief weg.",
                color = NVictColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
            trashed.forEach { entry ->
                AppCard {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        EntryIcon(entry, 38.dp)
                        GapW(12.dp)
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, color = NVictColors.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (entry.issuer.isNotBlank() && entry.account.isNotBlank()) {
                                Text(entry.account, color = NVictColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            val days = vault.daysLeft(entry, now)
                            Text(if (days == 1) "nog 1 dag" else "nog $days dagen", color = NVictColors.TextMuted, fontSize = 12.sp)
                        }
                        TextButton(onClick = { onRestore(entry) }) { Text("Terugzetten") }
                        TextButton(onClick = { deleting = entry }) { Text("Wissen", color = NVictColors.Overdue) }
                    }
                }
            }
        }
    }

    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Definitief wissen?") },
            text = {
                Text(
                    "\"${entry.title}\" is daarna niet meer terug te halen. Zonder deze code kun je bij die dienst niet meer inloggen, " +
                        "tenzij je daar eerst de tweestapsverificatie uitzet of opnieuw instelt."
                )
            },
            confirmButton = { TextButton(onClick = { deleting = null; onDelete(entry) }) { Text("Wissen", color = NVictColors.Overdue) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuleren") } }
        )
    }

    if (emptying) {
        AlertDialog(
            onDismissRequest = { emptying = false },
            title = { Text("Prullenbak legen?") },
            text = { Text(if (trashed.size == 1) "1 code wordt definitief gewist." else "${trashed.size} codes worden definitief gewist.") },
            confirmButton = { TextButton(onClick = { emptying = false; onEmpty() }) { Text("Legen", color = NVictColors.Overdue) } },
            dismissButton = { TextButton(onClick = { emptying = false }) { Text("Annuleren") } }
        )
    }
}
