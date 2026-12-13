package nl.nvict.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.Group
import nl.nvict.auth.core.Lang
import nl.nvict.auth.core.Vault
import nl.nvict.auth.ui.EditScreen
import nl.nvict.auth.ui.ListActions
import nl.nvict.auth.ui.ListScreen
import nl.nvict.auth.ui.LockScreen
import nl.nvict.auth.ui.Look
import nl.nvict.auth.ui.NVictColors
import nl.nvict.auth.ui.NVictTheme
import nl.nvict.auth.ui.SettingsScreen
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Schermafbeeldingen voor Google Play en de website: de echte schermen van de app, gevuld met een testkluis
 * (verzonnen diensten en accounts), getekend zonder telefoon. Draait alleen als er een map is opgegeven:
 *   gradlew :app:testDebugUnitTest -PshotDir=<map> -PshotLang=nl
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class ScreenshotTest {

    @get:Rule
    val rule = createComposeRule()

    private val target = System.getProperty("nvict.shotDir").orEmpty()
    private val dutch = System.getProperty("nvict.shotLang", "nl") == "nl"
    private lateinit var out: File

    @Before
    fun prepare() {
        assumeTrue(target.isNotEmpty())
        Lang.dutch = dutch
        out = File(target, if (dutch) "nl" else "en").apply { mkdirs() }
    }

    private val private = Group(id = "g1", name = if (dutch) "Privé" else "Private", color = 0xFF4385C1)
    private val work = Group(id = "g2", name = if (dutch) "Werk" else "Work", color = 0xFF9B6FD0)
    private val family = Group(id = "g3", name = if (dutch) "Familie" else "Family", color = 0xFF4CAF50)

    private fun e(n: Int, issuer: String, account: String, group: Group, favorite: Boolean = false) =
        Entry(id = "e$n", issuer = issuer, account = account, secret = SECRETS[n % SECRETS.size], groupId = group.id, favorite = favorite)

    private val entries: List<Entry>
        get() = if (dutch) listOf(
            e(1, "Mijn mailbox", "jan@voorbeeld.nl", private, favorite = true),
            e(2, "Bank", "jan@voorbeeld.nl", private, favorite = true),
            e(3, "Webwinkel", "jan@voorbeeld.nl", private),
            e(4, "Cloudopslag", "jan@voorbeeld.nl", private),
            e(5, "Zorgverzekering", "jan@voorbeeld.nl", private),
            e(6, "Energie", "jan@voorbeeld.nl", private),
            e(7, "Werkaccount", "j.jansen@voorbeeldbedrijf.nl", work, favorite = true),
            e(8, "Boekhouding", "j.jansen@voorbeeldbedrijf.nl", work),
            e(9, "VPN kantoor", "j.jansen", work),
            e(11, "Fotoalbum", "familie@voorbeeld.nl", family),
            e(12, "Streaming", "familie@voorbeeld.nl", family),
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
            e(11, "Photo album", "family@example.com", family),
            e(12, "Streaming", "family@example.com", family),
        )

    private fun vault(): Vault {
        var v = Vault()
        listOf(private, work, family).forEach { v = v.saveGroup(it, 1) }
        entries.forEach { v = v.save(it, 1) }
        return v
    }

    private fun state() = AuthViewModel.UiState(
        stage = AuthViewModel.Stage.OPEN, vault = vault(), bioEnabled = true,
        backedUp = entries.map { it.id }.toSet(),
        autoBackup = AuthViewModel.BackupUi(enabled = true, folder = "Documents/NVict Auth"),
        sync = AuthViewModel.SyncUi(configured = true, folder = "Drive/NVict Auth")
    )

    private val actions = ListActions(
        copy = {}, edit = {}, trash = {}, favorite = { _, _ -> }, move = { _, _ -> }, client = null, clearClient = {},
        newGroup = { "" }, reorder = {}, sortCustom = {}, scan = {}, scanImage = {}, manual = {}, importFile = {},
        groups = {}, trashScreen = {}, settings = {}, lock = {}
    )

    /** Wacht tot de codes nog ruim geldig zijn, zodat ze niet rood (bijna verlopen) in beeld staan. */
    private fun calm() {
        while ((System.currentTimeMillis() / 1000) % 30 !in 2..14) Thread.sleep(200)
    }

    private fun shot(name: String, theme: String, content: @Composable () -> Unit) {
        calm()
        Look.update { copy(theme = theme, accent = "blue", textSize = "normal") }
        rule.setContent {
            NVictTheme {
                Box(Modifier.fillMaxSize().background(NVictColors.Background)) { content() }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(out, name).path)
    }

    @Test
    fun codesLight() = shot("1-codes-licht.png", "light") { ListScreen(state(), actions, openTab = "", onTab = {}) }

    @Test
    fun codesDark() = shot("2-codes-donker.png", "dark") { ListScreen(state(), actions, openTab = "", onTab = {}) }

    @Test
    fun edit() = shot("3-code-bewerken.png", "light") {
        EditScreen(
            original = entries[0], isNew = false, groups = vault().visibleGroups, onSave = {}, onNewGroup = { "" },
            onPickImage = {}, onPickClient = null, onCancel = {}
        )
    }

    @Test
    fun settings() = shot("4-instellingen.png", "light") {
        SettingsScreen(
            state = state(), version = "1.0", onBioOn = {}, onBioOff = {}, onChangeCode = { _, _ -> }, onLockDelay = {},
            onClipSeconds = {}, onExport = {}, onImport = {}, onPickBackupFolder = {}, onAutoBackupOn = { _, _ -> },
            onAutoBackupOff = {}, onAutoBackupNow = {}, onSyncConnect = { _, _ -> }, onFolderSync = { _, _ -> },
            onSyncNow = {}, onSyncOff = {}, onWipeAfter = {}, onBack = {}
        )
    }

    @Test
    fun locked() = shot("5-vergrendeld.png", "dark") {
        LockScreen(bioEnabled = false, busy = false, error = null, onCode = {}, onBio = {})
    }

    private companion object {
        val SECRETS = listOf(
            "GARUVX2J4W7J7ZAW", "FJVWZVH3ABWADA44", "TCWIU27XAJVHVFVF", "PWCZ5WK3TPVCYIG7", "UVWOSTF6GMV3G3K4",
            "2HI5RJIWYT2MUF53", "2ZSQDZDFAORVBQ3H", "ZVMIK6CY66K7CNXM", "J2UQIJBI3YPULQXV", "UHP35HRU73HYB4ZL",
            "B3VPCHI62YAJXO3X", "ZGWC6SN6B43BFN3N", "ALR5RDJDKKBQTVC2", "PQDH5IATGJ3SVWJO"
        )
    }
}
