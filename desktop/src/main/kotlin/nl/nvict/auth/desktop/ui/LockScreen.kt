package nl.nvict.auth.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.nvict.auth.desktop.CodeRule

@Composable
private fun Brand(logo: Painter?) {
    if (logo != null) Image(logo, contentDescription = null, modifier = Modifier.size(84.dp))
    Gap(12.dp)
    Text("NVict Auth", color = NVictColors.Title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
}

/** Eerste keer: de code van de kluis kiezen. */
@Composable
fun SetupScreen(logo: Painter?, busy: Boolean, error: String?, helloAvailable: Boolean, onCreate: (code: String, withHello: Boolean) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var withHello by remember { mutableStateOf(true) }
    val problem = when {
        first.isNotEmpty() && !CodeRule.ok(first) -> CodeRule.problem(first)
        second.isNotEmpty() && first != second -> "De twee codes zijn niet gelijk"
        else -> error
    }
    val ready = CodeRule.ok(first) && first == second && !busy
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Gap(40.dp)
        Brand(logo)
        Gap(24.dp)
        Column(Modifier.width(440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Kies een code voor de kluis op deze pc: minstens ${CodeRule.MIN_LENGTH} tekens en niet alleen cijfers. Die heb je " +
                    "nodig als Windows Hello niet werkt en om de code later te wijzigen. Je codes haal je daarna binnen " +
                    "via Instellingen › Synchroniseren, of voeg je ze hier toe.",
                color = NVictColors.TextSecondary, fontSize = 14.sp
            )
            SecretField(first, { first = it }, "Code (minstens ${CodeRule.MIN_LENGTH} tekens)", enabled = !busy)
            SecretField(second, { second = it }, "Code nog een keer", enabled = !busy, onEnter = { if (ready) onCreate(first, withHello && helloAvailable) })
            if (helloAvailable) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = withHello, onCheckedChange = { withHello = it }, enabled = !busy)
                    Text("Openen met Windows Hello", color = NVictColors.Text)
                }
            }
            if (problem != null) Text(problem, color = NVictColors.Overdue, fontSize = 13.sp)
            Button(onClick = { onCreate(first, withHello && helloAvailable) }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Kluis wordt gemaakt…" else "Kluis maken")
            }
            Text(
                "Let op: er is geen herstel. Zonder deze code en zonder back-up of synchronisatie zijn de codes op deze pc niet terug te halen.",
                color = NVictColors.TextMuted, fontSize = 13.sp
            )
        }
    }
}

/** Slot: openen met Windows Hello (als dat aan staat) of met de code. */
@Composable
fun LockScreen(
    logo: Painter?,
    helloEnabled: Boolean,
    busy: Boolean,
    error: String?,
    clientName: String?,
    /** Meteen om Windows Hello vragen (alleen bij het starten, niet na vergrendelen zonder activiteit). */
    autoHello: Boolean,
    onCode: (String) -> Unit,
    onHello: () -> Unit
) {
    var code by remember { mutableStateOf("") }
    var showCode by remember { mutableStateOf(!helloEnabled) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (helloEnabled && autoHello) onHello() }
    // Is Windows Hello intussen vervallen, dan het codeveld tonen
    LaunchedEffect(helloEnabled) { if (!helloEnabled) showCode = true }
    LaunchedEffect(showCode) { if (showCode) runCatching { focus.requestFocus() } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Gap(64.dp)
        Brand(logo)
        Gap(8.dp)
        Text("Vergrendeld", color = NVictColors.TextSecondary, fontSize = 14.sp)
        if (clientName != null) {
            Gap(6.dp)
            Text("Na het openen: codes van $clientName", color = NVictColors.Cyan, fontSize = 13.sp)
        }
        Gap(28.dp)
        Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (helloEnabled) {
                Button(onClick = onHello, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy && !showCode) "Wacht op Windows Hello…" else "Openen met Windows Hello")
                }
            }
            if (showCode) {
                SecretField(
                    code, { code = it }, "Code", enabled = !busy,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    onEnter = { if (code.isNotEmpty() && !busy) onCode(code) }
                )
                Button(onClick = { onCode(code) }, enabled = code.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy) "Bezig met openen…" else "Openen met code")
                }
            } else {
                OutlinedButton(onClick = { showCode = true }, modifier = Modifier.fillMaxWidth()) { Text("Code gebruiken") }
            }
            if (error != null) {
                Text(error, color = NVictColors.Overdue, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
