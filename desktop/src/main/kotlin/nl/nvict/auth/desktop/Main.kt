package nl.nvict.auth.desktop

import nl.nvict.auth.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.nvict.auth.desktop.ui.Host
import nl.nvict.auth.desktop.ui.LockScreen
import nl.nvict.auth.desktop.ui.MainScreen
import nl.nvict.auth.desktop.ui.NVictColors
import nl.nvict.auth.desktop.ui.NVictTheme
import nl.nvict.auth.desktop.ui.SetupScreen
import java.awt.FileDialog
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import javax.imageio.ImageIO

private fun argument(args: Array<String>, name: String): String? =
    args.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.trim()?.takeIf { it.isNotEmpty() }

fun main(args: Array<String>) {
    val dir = AppDir.dir
    // IDP lite kan het programma starten met een klant: --client-id=D3… --client-name=…
    val clientId = argument(args, "--client-id")
    val clientName = argument(args, "--client-name")
    // Maar één keer tegelijk draaien: draait NVict Auth al, dan dat venster naar voren halen en stoppen
    if (!SingleInstance.acquire(dir)) {
        IdpLink.forward(dir, clientId, clientName)
        return
    }
    // Fouten die anders onzichtbaar blijven, naar een logbestand (zonder inhoud van de kluis)
    val log = File(dir, "log.txt")
    Thread.setDefaultUncaughtExceptionHandler { t, e ->
        runCatching {
            if (log.length() > 512 * 1024) log.delete()
            log.appendText("${java.time.LocalDateTime.now()} [${t.name}] ${e.stackTraceToString()}\n")
        }
    }
    // Vensters van Windows zelf (mappenkiezer) in de stijl van Windows
    runCatching { javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName()) }
    val model = AuthModel(dir)
    val front = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    IdpLink.start(dir, onFront = { front.tryEmit(Unit) }, onClient = { id, name -> model.showClient(id, name) })
    if (clientId != null) model.showClient(clientId, clientName ?: "")

    val logo = runCatching {
        AuthModel::class.java.getResourceAsStream("/icon.png")?.use { BitmapPainter(ImageIO.read(it).toComposeImageBitmap()) }
    }.getOrNull()
    val windowIcon = WindowIcon.load()

    application {
        val state by model.state.collectAsState()
        val windowState = rememberWindowState(size = DpSize(1120.dp, 760.dp), position = WindowPosition(Alignment.Center))
        val scope = rememberCoroutineScope()
        // Laatste keer dat de muis of het toetsenbord gebruikt is (voor het vergrendelen zonder activiteit)
        val activity = remember { longArrayOf(System.currentTimeMillis()) }
        // Bezig met het lezen van een QR-code van het scherm: het venster is dan even weg zonder te vergrendelen
        val scanning = remember { booleanArrayOf(false) }
        val clipJob = remember { arrayOfNulls<Job>(1) }
        // Alleen bij het starten (of als IDP lite om codes vraagt) meteen Windows Hello tonen
        val autoHello = remember { booleanArrayOf(true) }

        Window(
            onCloseRequest = ::exitApplication,
            state = windowState,
            title = "NVict Auth",
            icon = windowIcon ?: logo,
            onPreviewKeyEvent = {
                activity[0] = System.currentTimeMillis()
                false
            }
        ) {
            val dark = state.look.isDark(isSystemInDarkTheme())
            LaunchedEffect(Unit) { window.minimumSize = java.awt.Dimension(820, 560) }
            // Titelbalk van Windows in de kleuren van het thema
            LaunchedEffect(dark, state.look.theme) {
                WinWindow.titleBar(
                    window, dark,
                    background = if (!dark) 0xF3F3F3 else if (state.look.isBlack) 0x000000 else 0x1E1E1E,
                    text = if (dark) 0xF0F0F0 else 0x1C1C1C,
                    border = if (!dark) 0xDADADA else if (state.look.isBlack) 0x2A2A2A else 0x3F3F3F
                )
            }
            LaunchedEffect(state.hideFromCapture) { WinWindow.hideFromCapture(window, state.hideFromCapture) }
            // Tweede start of een verzoek van IDP lite: venster tonen
            LaunchedEffect(Unit) {
                front.collect {
                    autoHello[0] = true
                    windowState.isMinimized = false
                    window.isVisible = true
                    window.toFront()
                    window.requestFocus()
                }
            }
            LaunchedEffect(windowState.isMinimized, state.lockOnMinimize) {
                if (windowState.isMinimized && state.lockOnMinimize && !scanning[0]) model.lock()
            }
            LaunchedEffect(state.stage, state.lockMinutes) {
                if (state.stage == AuthModel.Stage.OPEN && state.lockMinutes > 0) {
                    activity[0] = System.currentTimeMillis()
                    while (true) {
                        delay(5000)
                        if (System.currentTimeMillis() - activity[0] >= state.lockMinutes * 60_000L) {
                            model.lock()
                            break
                        }
                    }
                }
            }
            LaunchedEffect(state.stage) { if (state.stage == AuthModel.Stage.OPEN) autoHello[0] = false }
            LaunchedEffect(state.message) {
                if (state.message != null) {
                    delay(3500)
                    model.messageShown()
                }
            }

            val host = remember(state.clipSeconds) {
                Host(
                    logo = logo,
                    version = AppDir.version,
                    dataDir = dir,
                    copy = { text ->
                        runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
                        clipJob[0]?.cancel()
                        val seconds = state.clipSeconds
                        if (seconds > 0) {
                            clipJob[0] = scope.launch {
                                delay(seconds * 1000L)
                                // Alleen wissen als de code er nog staat (en niet iets dat je daarna zelf kopieerde)
                                if (Qr.clipboardText() == text) {
                                    runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(""), null) }
                                }
                            }
                        }
                    },
                    pickFile = { title, pattern ->
                        val dialog = FileDialog(window, title, FileDialog.LOAD)
                        if (pattern != null) dialog.file = pattern
                        dialog.isVisible = true
                        val name = dialog.file
                        val folder = dialog.directory
                        if (name != null && folder != null) File(folder, name) else null
                    },
                    saveFile = { title, name ->
                        val dialog = FileDialog(window, title, FileDialog.SAVE)
                        dialog.file = name
                        dialog.isVisible = true
                        val chosen = dialog.file
                        val folder = dialog.directory
                        if (chosen != null && folder != null) File(folder, chosen) else null
                    },
                    pickFolder = { title ->
                        val chooser = javax.swing.JFileChooser()
                        chooser.dialogTitle = title
                        chooser.fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
                        chooser.isAcceptAllFileFilterUsed = false
                        if (chooser.showOpenDialog(window) == javax.swing.JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
                    },
                    scanScreen = {
                        scope.launch {
                            scanning[0] = true
                            windowState.isMinimized = true
                            delay(700)
                            val text = withContext(Dispatchers.IO) { Qr.decodeScreens() }
                            windowState.isMinimized = false
                            window.toFront()
                            delay(300)
                            scanning[0] = false
                            if (text == null) model.message(tr("Geen QR-code gevonden op het scherm. Zet de QR-code goed in beeld en probeer het opnieuw.", "No QR code found on the screen. Put the QR code clearly in view and try again."))
                            else model.scanned(text)
                        }
                    }
                )
            }

            NVictTheme(state.look, dark) {
                Box(
                    Modifier.fillMaxSize().background(NVictColors.Background).pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                activity[0] = System.currentTimeMillis()
                            }
                        }
                    }
                ) {
                    when (state.stage) {
                        AuthModel.Stage.LOADING -> {}
                        AuthModel.Stage.SETUP -> SetupScreen(logo, state.busy, state.error, state.helloAvailable == true) { code, withHello ->
                            model.setup(code, withHello)
                        }
                        AuthModel.Stage.LOCKED -> LockScreen(
                            logo = logo, helloEnabled = state.helloEnabled, busy = state.busy, error = state.error,
                            clientName = state.clientFilter?.name,
                            autoHello = autoHello[0],
                            onCode = model::unlockWithCode, onHello = model::unlockWithHello
                        )
                        AuthModel.Stage.OPEN -> MainScreen(state, model, host)
                    }
                    val message = state.message
                    if (message != null) {
                        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp)) {
                            Text(
                                message, color = NVictColors.Background, fontSize = 14.sp,
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(NVictColors.Text).padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
