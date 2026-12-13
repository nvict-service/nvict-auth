package nl.nvict.auth.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Density
import nl.nvict.auth.core.Appearance
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.Group
import nl.nvict.auth.core.Lang
import nl.nvict.auth.desktop.ui.EditDialog
import nl.nvict.auth.desktop.ui.Host
import nl.nvict.auth.desktop.ui.LockScreen
import nl.nvict.auth.desktop.ui.MainScreen
import nl.nvict.auth.desktop.ui.NVictColors
import nl.nvict.auth.desktop.ui.NVictTheme
import nl.nvict.auth.desktop.ui.SettingsDialog
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO

/**
 * Schermafbeeldingen voor de Microsoft Store en de website: de echte schermen van het programma, gevuld met een
 * testkluis (verzonnen diensten en accounts). Draait alleen als er een map is opgegeven:
 *   gradlew :desktop:test -PshotDir=<map> -PshotLang=nl
 */
class ScreenshotTest {

    private val width = 1920
    private val height = 1080
    private val density = 1.25f

    private fun waitFor(what: String, seconds: Int = 60, done: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (!done()) {
            if (System.currentTimeMillis() > end) throw IllegalStateException("te lang gewacht op: $what")
            Thread.sleep(100)
        }
    }

    /** Wacht tot de codes nog ruim geldig zijn, zodat ze niet rood (bijna verlopen) in beeld staan. */
    private fun calm() {
        while ((System.currentTimeMillis() / 1000) % 30 !in 2..14) Thread.sleep(200)
    }

    private fun shot(file: File, content: @Composable () -> Unit) {
        calm()
        val scene = ImageComposeScene(width, height, Density(density)) { content() }
        try {
            var image = scene.render(0)
            // Een paar beelden achter elkaar, zodat alles op zijn plek staat (lijsten, vensters, animaties)
            for (i in 1..40) {
                Thread.sleep(50)
                image = scene.render(i * 50_000_000L)
            }
            file.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } finally {
            scene.close()
        }
    }

    @Test
    fun screenshots() {
        val target = System.getProperty("nvict.shotDir").orEmpty()
        if (target.isEmpty()) return
        val dutch = System.getProperty("nvict.shotLang", "nl") == "nl"
        Lang.dutch = dutch
        val out = File(target, if (dutch) "nl" else "en").apply { mkdirs() }

        val dir = Files.createTempDirectory("nvictauth-shots").toFile()
        val model = AuthModel(dir)
        waitFor("het begin") { model.state.value.stage == AuthModel.Stage.SETUP }
        model.setup("Voorbeeld-kluis-2026", false)
        waitFor("de nieuwe kluis") { model.state.value.stage == AuthModel.Stage.OPEN }

        val private = Group(id = "g1", name = if (dutch) "Privé" else "Private", color = 0xFF4385C1)
        val work = Group(id = "g2", name = if (dutch) "Werk" else "Work", color = 0xFF9B6FD0)
        val family = Group(id = "g3", name = if (dutch) "Familie" else "Family", color = 0xFF4CAF50)
        fun e(n: Int, issuer: String, account: String, group: Group, favorite: Boolean = false, icon: String = "") =
            Entry(id = "e$n", issuer = issuer, account = account, secret = SECRETS[n % SECRETS.size], groupId = group.id, favorite = favorite, icon = icon)
        val entries = if (dutch) listOf(
            e(1, "Mijn mailbox", "jan@voorbeeld.nl", private, favorite = true),
            e(2, "Bank", "jan@voorbeeld.nl", private, favorite = true),
            e(3, "Webwinkel", "jan@voorbeeld.nl", private),
            e(4, "Cloudopslag", "jan@voorbeeld.nl", private),
            e(5, "Zorgverzekering", "jan@voorbeeld.nl", private),
            e(6, "Energie", "jan@voorbeeld.nl", private),
            e(7, "Werkaccount", "j.jansen@voorbeeldbedrijf.nl", work, favorite = true),
            e(8, "Boekhouding", "j.jansen@voorbeeldbedrijf.nl", work),
            e(9, "VPN kantoor", "j.jansen", work),
            e(10, "Website beheer", "beheer@voorbeeldbedrijf.nl", work),
            e(11, "Fotoalbum", "familie@voorbeeld.nl", family),
            e(12, "Streaming", "familie@voorbeeld.nl", family),
            e(13, "Spelletjes", "sam@voorbeeld.nl", family),
        ) else listOf(
            e(1, "My mailbox", "john@example.com", private, favorite = true),
            e(2, "Bank", "john@example.com", private, favorite = true),
            e(3, "Web shop", "john@example.com", private),
            e(4, "Cloud storage", "john@example.com", private),
            e(5, "Health insurance", "john@example.com", private),
            e(6, "Energy", "john@example.com", private),
            e(7, "Work account", "j.smith@example-company.com", work, favorite = true),
            e(8, "Accounting", "j.smith@example-company.com", work),
            e(9, "Office VPN", "j.smith", work),
            e(10, "Website admin", "admin@example-company.com", work),
            e(11, "Photo album", "family@example.com", family),
            e(12, "Streaming", "family@example.com", family),
            e(13, "Games", "sam@example.com", family),
        )
        model.change { vault, now ->
            var v = vault
            listOf(private, work, family).forEach { v = v.saveGroup(it, now) }
            entries.forEach { v = v.save(it, now) }
            v
        }
        waitFor("de testcodes") { model.state.value.vault.visible.size == entries.size }
        // Een back-up, zodat de melding "nog geen back-up" niet in beeld staat
        model.exportBackup("voorbeeld-wachtwoord", File(dir, "voorbeeld.nvauth"))
        waitFor("de back-up") { model.state.value.notBackedUp == 0 }

        val logo = ScreenshotTest::class.java.getResourceAsStream("/icon.png")?.use { BitmapPainter(ImageIO.read(it).toComposeImageBitmap()) }
        val host = Host(
            logo = logo, version = AppDir.version, dataDir = File("C:\\Users\\Jan\\AppData\\Roaming\\NVict Auth"),
            copy = {}, pickFile = { _, _ -> null }, saveFile = { _, _ -> null }, pickFolder = { null }, scanScreen = {}
        )

        @Composable
        fun frame(theme: String, content: @Composable (AuthModel.UiState) -> Unit) {
            val state by model.state.collectAsState()
            val dark = theme != "light"
            NVictTheme(Appearance(theme = theme), dark) {
                Box(Modifier.fillMaxSize().background(NVictColors.Background)) { content(state) }
            }
        }

        shot(File(out, "1-codes-donker.png")) { frame("dark") { MainScreen(it, model, host) } }
        shot(File(out, "2-codes-licht.png")) { frame("light") { MainScreen(it, model, host) } }
        shot(File(out, "3-code-bewerken.png")) {
            frame("dark") {
                MainScreen(it, model, host)
                EditDialog(original = entries[0], isNew = false, groups = it.vault.visibleGroups, host = host, onSave = {}, onCancel = {})
            }
        }
        shot(File(out, "4-instellingen.png")) {
            frame("light") {
                MainScreen(it, model, host)
                SettingsDialog(it, model, host) {}
            }
        }
        shot(File(out, "5-vergrendeld.png")) {
            frame("dark") {
                LockScreen(logo = logo, helloEnabled = true, busy = false, error = null, clientName = null, autoHello = false, onCode = {}, onHello = {})
            }
        }
        dir.deleteRecursively()
    }

    private companion object {
        val SECRETS = listOf(
            "GARUVX2J4W7J7ZAW", "FJVWZVH3ABWADA44", "TCWIU27XAJVHVFVF", "PWCZ5WK3TPVCYIG7", "UVWOSTF6GMV3G3K4",
            "2HI5RJIWYT2MUF53", "2ZSQDZDFAORVBQ3H", "ZVMIK6CY66K7CNXM", "J2UQIJBI3YPULQXV", "UHP35HRU73HYB4ZL",
            "B3VPCHI62YAJXO3X", "ZGWC6SN6B43BFN3N", "ALR5RDJDKKBQTVC2", "PQDH5IATGJ3SVWJO"
        )
    }
}
