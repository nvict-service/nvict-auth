package nl.nvict.auth.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.core.Algorithm
import nl.nvict.auth.core.Base32
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.Group
import nl.nvict.auth.core.Totp

/**
 * Code toevoegen of bewerken. [isNew]: de code staat nog niet in de kluis (handmatig of net gescand);
 * dan is de sleutel in te vullen. Bij een bestaande code is de sleutel alleen te bekijken.
 */
@Composable
fun EditScreen(
    original: Entry,
    isNew: Boolean,
    groups: List<Group>,
    onSave: (Entry) -> Unit,
    onNewGroup: (String) -> String,
    onPickImage: ((String?) -> Unit) -> Unit,
    /** Klant kiezen in IDP lite; null = IDP lite staat niet op dit toestel en het onderdeel Klant blijft weg. */
    onPickClient: (((id: String, name: String) -> Unit) -> Unit)?,
    onCancel: () -> Unit,
    /** Opslaan en meteen de volgende QR-code scannen (handig bij veel codes achter elkaar); null = knop niet tonen. */
    onSaveAndScan: ((Entry) -> Unit)? = null
) {
    var issuer by rememberSaveable { mutableStateOf(original.issuer) }
    var account by rememberSaveable { mutableStateOf(original.account) }
    var secret by rememberSaveable { mutableStateOf(original.secret) }
    var groupId by rememberSaveable { mutableStateOf(original.groupId) }
    // Een eigen afbeelding kan te groot zijn om bij het draaien van het scherm te bewaren: gewoon onthouden
    var icon by remember { mutableStateOf(original.icon) }
    var digits by rememberSaveable { mutableStateOf(original.digits) }
    var period by rememberSaveable { mutableStateOf(original.period.toString()) }
    var algorithm by rememberSaveable { mutableStateOf(original.algorithm.name) }
    var note by rememberSaveable { mutableStateOf(original.note) }
    var clientId by rememberSaveable { mutableStateOf(original.clientId) }
    var clientName by rememberSaveable { mutableStateOf(original.clientName) }
    var favorite by rememberSaveable { mutableStateOf(original.favorite) }
    var advanced by rememberSaveable {
        mutableStateOf(original.digits != 6 || original.period != 30 || original.algorithm != Algorithm.SHA1)
    }
    var showSecret by remember { mutableStateOf(false) }
    var symbolPicker by remember { mutableStateOf(false) }
    var groupPicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val preview = original.copy(issuer = issuer, account = account, icon = icon)

    fun save(target: (Entry) -> Unit = onSave) {
        val periodValue = period.trim().toIntOrNull()
        error = when {
            issuer.isBlank() && account.isBlank() -> "Vul de naam van de dienst of het account in"
            !Base32.isValid(secret) -> "De sleutel is niet geldig (alleen letters A–Z en cijfers 2–7)"
            periodValue == null || periodValue !in 5..300 -> "De tijd per code moet tussen 5 en 300 seconden zijn"
            else -> null
        }
        if (error == null && periodValue != null) {
            target(
                original.copy(
                    issuer = issuer.trim(),
                    account = account.trim(),
                    secret = Base32.normalize(secret),
                    groupId = groupId,
                    icon = icon,
                    note = note.trim(),
                    clientId = clientId.trim(),
                    clientName = clientName.trim(),
                    favorite = favorite,
                    digits = digits,
                    period = periodValue,
                    algorithm = Algorithm.of(algorithm)
                )
            )
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppHeader(if (isNew) "Code toevoegen" else "Code bewerken", onBack = onCancel) {
            IconButton(onClick = { save() }) {
                Icon(Icons.Filled.Check, contentDescription = "Opslaan", tint = NVictColors.Cyan)
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)
        ) {
            SectionTitle("Code")
            OutlinedTextField(
                value = issuer, onValueChange = { issuer = it }, label = { Text("Dienst (bijv. Microsoft)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth()
            )
            Gap(8.dp)
            OutlinedTextField(
                value = account, onValueChange = { account = it }, label = { Text("Account (bijv. e-mailadres)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )
            Gap(8.dp)
            if (isNew) {
                OutlinedTextField(
                    value = secret, onValueChange = { secret = it }, label = { Text("Geheime sleutel") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                AppCard {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Geheime sleutel", color = NVictColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { showSecret = !showSecret }) { Text(if (showSecret) "Verbergen" else "Tonen") }
                        }
                        if (showSecret) {
                            SelectionContainer {
                                Text(secret.chunked(4).joinToString(" "), color = NVictColors.Text, fontFamily = FontFamily.Monospace)
                            }
                        } else Text("••••  ••••  ••••  ••••", color = NVictColors.TextMuted)
                    }
                }
            }

            SectionTitle("Groep")
            AppCard(Modifier.clickable { groupPicker = true }) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        groups.firstOrNull { it.id == groupId }?.name ?: "Geen groep",
                        color = NVictColors.Text, modifier = Modifier.weight(1f)
                    )
                    Text("Wijzigen", color = NVictColors.Cyan, fontSize = 14.sp)
                }
            }

            Row(Modifier.fillMaxWidth().clickable { favorite = !favorite }.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = favorite, onCheckedChange = { favorite = it })
                Text("Bovenaan vastzetten", color = NVictColors.Text)
            }

            SectionTitle("Logo")
            Row(verticalAlignment = Alignment.CenterVertically) {
                EntryIcon(preview, 56.dp)
                GapW(16.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { symbolPicker = true }) { Text("Symbool") }
                        OutlinedButton(onClick = { onPickImage { picked -> if (picked != null) icon = picked else error = "De afbeelding is niet te lezen" } }) {
                            Text("Afbeelding")
                        }
                    }
                    if (icon.isNotEmpty()) TextButton(onClick = { icon = "" }) { Text("Terug naar de beginletter") }
                }
            }

            if (onPickClient != null) {
                SectionTitle("Klant")
                AppCard {
                    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp)) {
                        if (clientId.isEmpty()) {
                            Text("Geen klant gekoppeld", color = NVictColors.TextSecondary)
                        } else {
                            Text(clientName.ifBlank { clientId }, color = NVictColors.Text)
                            Text(clientId, color = NVictColors.TextMuted, fontSize = 12.sp)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            if (clientId.isNotEmpty()) TextButton(onClick = { clientId = ""; clientName = "" }) { Text("Weghalen", color = NVictColors.TextSecondary) }
                            TextButton(onClick = { onPickClient { id, name -> clientId = id; clientName = name } }) {
                                Text(if (clientId.isEmpty()) "Kiezen in IDP lite" else "Andere klant")
                            }
                        }
                    }
                }
            }

            SectionTitle("Notitie")
            OutlinedTextField(
                value = note, onValueChange = { note = it },
                label = { Text("Bijvoorbeeld de herstelcodes van deze dienst") },
                minLines = 2, maxLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
            Text("De notitie staat versleuteld in de kluis, net als de codes.", color = NVictColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))

            Gap(12.dp)
            TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Geavanceerd verbergen" else "Geavanceerd") }
            if (advanced) {
                Text(
                    "Alleen wijzigen als de dienst dat aangeeft. Bijna alle diensten gebruiken 6 cijfers, 30 seconden en SHA1.",
                    color = NVictColors.TextMuted, fontSize = 13.sp
                )
                Gap(8.dp)
                Text("Aantal cijfers", color = NVictColors.TextSecondary, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Totp.DIGIT_CHOICES.forEach { d ->
                        FilterChip(selected = digits == d, onClick = { digits = d }, label = { Text("$d") })
                    }
                }
                Gap(4.dp)
                OutlinedTextField(
                    value = period, onValueChange = { period = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text("Tijd per code (seconden)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Gap(8.dp)
                Text("Rekenmethode", color = NVictColors.TextSecondary, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Algorithm.entries.forEach { a ->
                        FilterChip(selected = algorithm == a.name, onClick = { algorithm = a.name }, label = { Text(a.name) })
                    }
                }
            }

            error?.let {
                Gap(12.dp)
                Text(it, color = NVictColors.Overdue, fontSize = 14.sp)
            }
            Gap(20.dp)
            Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Opslaan") }
            if (onSaveAndScan != null) {
                Gap(8.dp)
                OutlinedButton(onClick = { save(onSaveAndScan) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Opslaan en volgende scannen")
                }
            }
        }
    }

    if (groupPicker) {
        GroupPickDialog(
            groups = groups,
            current = groupId,
            onPick = { picked -> groupId = picked; groupPicker = false },
            onNewGroup = onNewGroup,
            onCancel = { groupPicker = false }
        )
    }

    if (symbolPicker) {
        AlertDialog(
            onDismissRequest = { symbolPicker = false },
            title = { Text("Symbool kiezen") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ICON_SYMBOLS.chunked(6).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { symbol ->
                                Box(
                                    Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(NVictColors.Field)
                                        .clickable { icon = "e:$symbol"; symbolPicker = false },
                                    contentAlignment = Alignment.Center
                                ) { Text(symbol, fontSize = 20.sp) }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { symbolPicker = false }) { Text("Annuleren") } }
        )
    }
}
