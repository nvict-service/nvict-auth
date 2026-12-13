package nl.nvict.auth.ui

import nl.nvict.auth.core.tr
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.R

const val MIN_CODE_LENGTH = 6

@Composable
private fun Brand() {
    Image(painterResource(R.drawable.nvict_logo), contentDescription = "NVict", modifier = Modifier.height(48.dp))
    Gap(12.dp)
    Text("NVict Auth", color = NVictColors.Title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
}

/** Eerste keer: de code van de kluis kiezen. */
@Composable
fun SetupScreen(busy: Boolean, error: String?, onCreate: (code: String, withBio: Boolean) -> Unit) {
    var first by rememberSaveable { mutableStateOf("") }
    var second by rememberSaveable { mutableStateOf("") }
    var withBio by rememberSaveable { mutableStateOf(true) }
    val problem = when {
        first.isNotEmpty() && first.length < MIN_CODE_LENGTH -> tr("Minstens $MIN_CODE_LENGTH tekens", "At least $MIN_CODE_LENGTH characters")
        second.isNotEmpty() && first != second -> tr("De twee codes zijn niet gelijk", "The two codes are not the same")
        else -> error
    }
    val ready = first.length >= MIN_CODE_LENGTH && first == second && !busy
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Gap(32.dp)
        Brand()
        Gap(24.dp)
        Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                tr("Kies een code voor je kluis. Die heb je nodig als de vingerafdruk niet werkt, na het wijzigen ", "Choose a code for your vault. You need it when the fingerprint does not work, after the fingerprints ") +
                    tr("van de vingerafdrukken op je toestel en om de code later te wijzigen.", "on your device change and to change the code later."),
                color = NVictColors.TextSecondary, fontSize = 14.sp
            )
            SecretField(first, { first = it }, tr("Code (cijfers of tekst)", "Code (digits or text)"), enabled = !busy)
            SecretField(second, { second = it }, tr("Code nog een keer", "Code once more"), enabled = !busy)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = withBio, onCheckedChange = { withBio = it }, enabled = !busy)
                Text(tr("Openen met vingerafdruk", "Open with fingerprint"), color = NVictColors.Text)
            }
            if (problem != null) Text(problem, color = NVictColors.Overdue, fontSize = 13.sp)
            Button(onClick = { onCreate(first, withBio) }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) tr("Kluis wordt gemaakt…", "Creating the vault…") else tr("Kluis maken", "Create vault"))
            }
            Text(
                tr("Let op: er is geen herstel. Zonder deze code en zonder back-up zijn je codes niet terug te halen.", "Note: there is no recovery. Without this code and without a backup your codes cannot be brought back."),
                color = NVictColors.TextMuted, fontSize = 13.sp
            )
        }
    }
}

/** Slot: openen met de vingerafdruk (als die aan staat) of met de code. */
@Composable
fun LockScreen(
    bioEnabled: Boolean,
    busy: Boolean,
    error: String?,
    onCode: (String) -> Unit,
    onBio: () -> Unit
) {
    var code by rememberSaveable { mutableStateOf("") }
    var showCode by rememberSaveable { mutableStateOf(!bioEnabled) }
    // Vraagt bij het openen van het slot één keer vanzelf om de vingerafdruk
    LaunchedEffect(Unit) { if (bioEnabled) onBio() }
    // Is de vingerafdruk intussen vervallen (gewijzigd op het toestel), dan het codeveld tonen
    LaunchedEffect(bioEnabled) { if (!bioEnabled) showCode = true }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Gap(64.dp)
        Brand()
        Gap(8.dp)
        Text(tr("Vergrendeld", "Locked"), color = NVictColors.TextSecondary, fontSize = 14.sp)
        Gap(28.dp)
        Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (bioEnabled) {
                Button(onClick = onBio, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("Openen met vingerafdruk", "Open with fingerprint"))
                }
            }
            if (showCode) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Code") },
                    singleLine = true,
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (code.isNotEmpty() && !busy) onCode(code) }),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { onCode(code) }, enabled = code.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy) tr("Bezig met openen…", "Opening…") else tr("Openen met code", "Open with code"))
                }
            } else {
                OutlinedButton(onClick = { showCode = true }, modifier = Modifier.fillMaxWidth()) { Text(tr("Code gebruiken", "Use code")) }
            }
            if (error != null) {
                Text(error, color = NVictColors.Overdue, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
