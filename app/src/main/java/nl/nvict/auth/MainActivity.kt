package nl.nvict.auth

import nl.nvict.auth.core.tr
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import nl.nvict.auth.ui.AuthRoot
import nl.nvict.auth.ui.Host
import nl.nvict.auth.ui.IconImages
import nl.nvict.auth.ui.NVictColors
import nl.nvict.auth.ui.NVictTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.crypto.Cipher

class MainActivity : FragmentActivity() {

    private val vm: AuthViewModel by viewModels()
    private val handler = Handler(Looper.getMainLooper())

    /** Er staat een eigen kiezer of de QR-scanner open: dat is geen reden om meteen te vergrendelen. */
    private var externalOpen = false
    private var stoppedAt = 0L
    private val lockNow = Runnable { vm.lock() }
    private val clearClipboard = Runnable {
        try {
            getSystemService(ClipboardManager::class.java).clearPrimaryClip()
        } catch (e: Exception) {
            // Mag niet meer vanuit de achtergrond: dan blijft de (verlopen) code staan
        }
    }

    private val importPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        externalOpen = false
        if (uri != null) vm.importFile(uri)
    }

    private var exportPassword: String? = null
    private val exportPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        externalOpen = false
        val password = exportPassword
        exportPassword = null
        if (uri != null && password != null) vm.exportBackup(password, uri)
    }

    private var folderResult: ((String?) -> Unit)? = null
    private val backupFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        externalOpen = false
        val result = folderResult
        folderResult = null
        if (uri == null) result?.invoke(null)
        else {
            // De toestemming voor deze map blijvend maken, zodat de back-up ook na opnieuw starten kan schrijven
            val kept = runCatching {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.isSuccess
            if (kept) result?.invoke(uri.toString())
            else {
                vm.message(tr("Deze map is niet te gebruiken voor de automatische back-up; kies een andere map", "This folder cannot be used for the automatic backup; choose another folder"))
                result?.invoke(null)
            }
        }
    }

    private var imageResult: ((String?) -> Unit)? = null
    private val imagePicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        externalOpen = false
        val result = imageResult
        imageResult = null
        if (uri != null) result?.invoke(IconImages.fromUri(this, uri))
    }

    /** Klant kiezen in IDP lite; terug komen alleen de naam en de Klant-id. */
    private var clientResult: ((String, String) -> Unit)? = null
    private val clientPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        externalOpen = false
        val callback = clientResult
        clientResult = null
        val id = result.data?.getStringExtra(IdpLink.EXTRA_ID).orEmpty()
        val name = result.data?.getStringExtra(IdpLink.EXTRA_NAME).orEmpty()
        if (result.resultCode == RESULT_OK && id.isNotBlank()) callback?.invoke(id, name.ifBlank { id })
    }

    /** Afbeelding met een QR-code erin (schermafbeelding of foto). */
    private val qrImagePicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        externalOpen = false
        if (uri != null) vm.scanImage(uri)
    }

    /** Eigen scanscherm (ZXing): de QR-code wordt in de app zelf gelezen. */
    private val qrScanner = registerForActivityResult(ScanContract()) { result ->
        externalOpen = false
        val text = result.contents
        if (text != null) vm.scanned(text)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Geen schermafbeeldingen en geen inhoud in het overzicht van recente apps
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        // Thema, accentkleur en tekstgrootte van dit toestel
        nl.nvict.auth.ui.Look.init(getSharedPreferences("nvict_auth_look", MODE_PRIVATE))

        val host = Host(
            version = BuildConfig.VERSION_NAME,
            idpLite = IdpLink.installed(this),
            scanQr = ::scanQr,
            scanImage = {
                externalOpen = true
                qrImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            pickImport = {
                externalOpen = true
                importPicker.launch(arrayOf("*/*"))
            },
            exportBackup = { password ->
                externalOpen = true
                exportPassword = password
                val date = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                exportPicker.launch("NVictAuth-backup-$date.nvauth")
            },
            pickBackupFolder = { result ->
                externalOpen = true
                folderResult = result
                try {
                    backupFolderPicker.launch(null)
                } catch (e: ActivityNotFoundException) {
                    externalOpen = false
                    folderResult = null
                    vm.message(tr("Dit toestel heeft geen mappenkiezer", "This device has no folder picker"))
                }
            },
            pickImage = { result ->
                externalOpen = true
                imageResult = result
                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            pickClient = { result ->
                externalOpen = true
                clientResult = result
                try {
                    clientPicker.launch(IdpLink.pickIntent())
                } catch (e: ActivityNotFoundException) {
                    externalOpen = false
                    clientResult = null
                    vm.message(tr("IDP lite is niet gevonden op dit toestel, of nog niet bijgewerkt naar de versie met de klantkiezer", "IDP lite was not found on this device, or has not been updated to the version with the client picker"))
                } catch (e: SecurityException) {
                    externalOpen = false
                    clientResult = null
                    vm.message(tr("IDP lite laat de klantkiezer niet openen", "IDP lite does not let the client picker open"))
                }
            },
            copyCode = ::copyCode,
            bioUnlock = ::bioUnlock,
            bioEnable = ::bioEnable
        )

        handleIntent(intent)

        setContent {
            NVictTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                val snackbar = remember { SnackbarHostState() }
                LaunchedEffect(state.message) {
                    val message = state.message
                    if (message != null) {
                        snackbar.showSnackbar(message)
                        vm.messageShown()
                    }
                }
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbar) },
                    containerColor = NVictColors.Background
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
                        AuthRoot(vm, state, host)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Geopend vanuit IDP lite met een klant: na het openen van de kluis staan alleen diens codes in beeld. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action != IdpLink.ACTION_SHOW) return
        val id = intent.getStringExtra(IdpLink.EXTRA_ID).orEmpty().take(64)
        val name = intent.getStringExtra(IdpLink.EXTRA_NAME).orEmpty().take(200)
        vm.showClient(id, name)
        // Eén keer verwerken: bij het draaien van het scherm niet opnieuw
        intent.action = Intent.ACTION_MAIN
    }

    // ---- Vergrendelen ----

    /** Seconden in de achtergrond waarna de kluis dichtgaat. Met een eigen kiezer open hooguit vijf minuten. */
    private fun lockAfterSeconds(): Int {
        val setting = vm.state.value.lockDelay
        return if (externalOpen) maxOf(setting, 300) else setting
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        stoppedAt = SystemClock.elapsedRealtime()
        val seconds = lockAfterSeconds()
        if (seconds == 0) vm.lock() else handler.postDelayed(lockNow, seconds * 1000L)
    }

    override fun onStart() {
        super.onStart()
        handler.removeCallbacks(lockNow)
        // De timer kan in de achtergrond stilgezet zijn: bij terugkomst zelf narekenen
        if (stoppedAt != 0L && SystemClock.elapsedRealtime() - stoppedAt >= lockAfterSeconds() * 1000L && lockAfterSeconds() > 0) {
            vm.lock()
        }
        stoppedAt = 0L
    }

    // ---- Vingerafdruk ----

    private fun prompt(title: String, cancel: String, cipher: Cipher, onSuccess: (Cipher) -> Unit) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                result.cryptoObject?.cipher?.let(onSuccess)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancelled = errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_USER_CANCELED || errorCode == BiometricPrompt.ERROR_CANCELED
                if (!cancelled) vm.message(errString.toString())
            }
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setNegativeButtonText(cancel)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        try {
            BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback)
                .authenticate(info, BiometricPrompt.CryptoObject(cipher))
        } catch (e: Exception) {
            vm.message(tr("De vingerafdruk is nu niet te gebruiken", "The fingerprint cannot be used right now"))
        }
    }

    private fun bioUnlock() {
        val cipher = vm.bioUnlockCipher() ?: return
        prompt(tr("NVict Auth openen", "Open NVict Auth"), tr("Code gebruiken", "Use code"), cipher) { vm.unlockWithBio(it) }
    }

    private fun bioEnable() {
        val available = BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (available != BiometricManager.BIOMETRIC_SUCCESS) {
            vm.message(tr("Stel eerst een vingerafdruk in bij de instellingen van je telefoon", "First set up a fingerprint in the settings of your phone"))
            return
        }
        val cipher = vm.bioEnableCipher() ?: return
        prompt(tr("Vingerafdruk aanzetten", "Turn on fingerprint"), tr("Annuleren", "Cancel"), cipher) { vm.enableBio(it) }
    }

    // ---- QR-code en klembord ----

    private fun scanQr() {
        externalOpen = true
        val options = ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt(tr("Richt de camera op de QR-code", "Point the camera at the QR code"))
            .setBeepEnabled(false)
            .setBarcodeImageEnabled(false)
            .setOrientationLocked(true)
        try {
            qrScanner.launch(options)
        } catch (e: Exception) {
            externalOpen = false
            vm.message(tr("De camera is niet te openen. Voer de sleutel handmatig in.", "The camera cannot be opened. Enter the key by hand."))
        }
    }

    private fun copyCode(code: String) {
        val clip = ClipData.newPlainText("Code", code)
        // Gevoelig: Android toont de inhoud dan niet in het voorbeeld en de klembordgeschiedenis
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        handler.removeCallbacks(clearClipboard)
        val seconds = vm.state.value.clipSeconds
        if (seconds > 0) handler.postDelayed(clearClipboard, seconds * 1000L)
        // Vanaf Android 13 laat het systeem zelf zien dat er iets gekopieerd is
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) vm.message(tr("Code gekopieerd", "Code copied"))
    }
}
