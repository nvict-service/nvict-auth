package nl.nvict.auth.desktop

import nl.nvict.auth.core.tr
import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.User32
import nl.nvict.auth.core.VaultCrypto
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Openen met Windows Hello (vingerafdruk, gezicht of pincode van Windows).
 *
 * Windows maakt voor NVict Auth een eigen sleutel aan die alleen na Windows Hello te gebruiken is. Met die
 * sleutel wordt een vast willekeurig getal ondertekend; uit de handtekening volgt de sleutel waarmee de
 * kluissleutel verpakt is. Daaroverheen zit de versleuteling van het Windows-account (DPAPI), zodat het
 * kluisbestand op een andere pc of onder een ander account niets waard is. De code van de kluis blijft de reserve.
 *
 * De aanroep van Windows Hello loopt via Windows PowerShell (onderdeel van Windows), zonder venster.
 */
object Hello {
    class HelloException(message: String, val cancelled: Boolean = false, val gone: Boolean = false) : Exception(message)

    private const val KEY_NAME = "NVict Auth"

    val isWindows: Boolean = System.getProperty("os.name", "").startsWith("Windows")

    /** Staat Windows Hello ingesteld op deze pc? */
    fun available(): Boolean {
        if (!isWindows) return false
        return runCatching { run("check", "", false) == "true" }.getOrDefault(false)
    }

    /**
     * Verpakt de kluissleutel. Geeft het getal dat ondertekend is (bewaren als `bioIv`) en de verpakte sleutel
     * (`byBio`). Windows vraagt hierbij om Windows Hello.
     */
    fun wrap(vaultKey: ByteArray): Pair<ByteArray, ByteArray> {
        val challenge = VaultCrypto.randomBytes(32)
        val helloKey = keyFrom(challenge, create = true)
        val sealed = VaultCrypto.seal(helloKey, vaultKey)
        return challenge to Crypt32Util.cryptProtectData(sealed)
    }

    /** Haalt de kluissleutel terug; Windows vraagt om Windows Hello. */
    fun unwrap(challenge: ByteArray, wrapped: ByteArray): ByteArray {
        val sealed = try {
            Crypt32Util.cryptUnprotectData(wrapped)
        } catch (e: Throwable) {
            throw HelloException(tr("Dit kluisbestand hoort bij een ander Windows-account of een andere pc.", "This vault file belongs to another Windows account or another PC."), gone = true)
        }
        val helloKey = keyFrom(challenge, create = false)
        return try {
            VaultCrypto.open(helloKey, sealed)
        } catch (e: Exception) {
            throw HelloException(tr("De sleutel van Windows Hello is gewijzigd.", "The key of Windows Hello has changed."), gone = true)
        }
    }

    private fun keyFrom(challenge: ByteArray, create: Boolean): ByteArray {
        val signature = Base64.getDecoder().decode(run("sign", Base64.getEncoder().encodeToString(challenge), create))
        return MessageDigest.getInstance("SHA-256").digest(signature)
    }

    /** Voert het script uit en geeft de uitkomst terug, of gooit een [HelloException] met de reden. */
    private fun run(mode: String, challenge: String, create: Boolean): String {
        if (!isWindows) throw HelloException(tr("Windows Hello is er alleen op Windows.", "Windows Hello only exists on Windows."))
        val text = SCRIPT.replace('§', '$')
            .replace("@MODE@", mode)
            .replace("@CHALLENGE@", challenge)
            .replace("@CREATE@", if (create) "1" else "0")
            .replace("@NAME@", KEY_NAME)
        val encoded = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_16LE))
        val exe = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\WindowsPowerShell\\v1.0\\powershell.exe")
        val process = try {
            ProcessBuilder(
                exe.path, "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-EncodedCommand", encoded
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        } catch (e: Exception) {
            throw HelloException(tr("Windows Hello is niet te starten: ${e.message}", "Windows Hello cannot be started: ${e.message}"))
        }
        process.outputStream.close()
        // Het venster van Windows Hello komt soms achter andere vensters terecht: naar voren halen
        val front = if (mode == "sign") Thread { bringPromptToFront() }.apply { isDaemon = true; start() } else null
        val output = try {
            process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        } finally {
            front?.interrupt()
        }
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw HelloException(tr("Windows Hello reageert niet.", "Windows Hello does not respond."))
        }
        val line = output.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("NVA ") }
            ?: throw HelloException(tr("Windows Hello gaf geen antwoord.", "Windows Hello gave no answer."))
        val parts = line.split(' ', limit = 3)
        val value = parts.getOrElse(2) { "" }
        if (parts.getOrNull(1) == "OK") return value
        throw when {
            value.startsWith("UserCanceled") -> HelloException("Geannuleerd.", cancelled = true)
            value.startsWith("NotFound") -> HelloException(tr("De sleutel van Windows Hello bestaat niet meer.", "The key of Windows Hello no longer exists."), gone = true)
            value.startsWith("UserPrefersPassword") -> HelloException(tr("Windows Hello is geannuleerd.", "Windows Hello was cancelled."), cancelled = true)
            value.startsWith("SecurityDeviceLocked") -> HelloException(tr("Windows Hello is tijdelijk geblokkeerd. Probeer het later opnieuw.", "Windows Hello is temporarily blocked. Try again later."))
            value.startsWith("NotSupported") -> HelloException(tr("Windows Hello staat niet ingesteld op deze pc.", "Windows Hello is not set up on this PC."))
            else -> HelloException(tr("Windows Hello is mislukt ($value).", "Windows Hello failed ($value)."))
        }
    }

    private fun bringPromptToFront() {
        try {
            var moved = 0
            val end = System.currentTimeMillis() + 60_000
            while (System.currentTimeMillis() < end && moved < 2) {
                Thread.sleep(300)
                val window = User32.INSTANCE.FindWindow("Credential Dialog Xaml Host", null)
                if (window != null) {
                    User32.INSTANCE.SetForegroundWindow(window)
                    moved++
                }
            }
        } catch (e: Throwable) {
            // Onderbroken of niet beschikbaar: het venster is dan gewoon via de taakbalk te kiezen
        }
    }

    private const val TIMEOUT_SECONDS = 180L

    // § staat voor het dollarteken (anders ziet Kotlin er een variabele in)
    private val SCRIPT = """
§ErrorActionPreference = 'Stop'
try {
    Add-Type -AssemblyName System.Runtime.WindowsRuntime
    function WinType(§name, §space) { [Type]::GetType(§name + ', ' + §space + ', ContentType=WindowsRuntime', §true) }
    §kcm = WinType 'Windows.Security.Credentials.KeyCredentialManager' 'Windows.Security.Credentials'
    §retrieval = WinType 'Windows.Security.Credentials.KeyCredentialRetrievalResult' 'Windows.Security.Credentials'
    §operation = WinType 'Windows.Security.Credentials.KeyCredentialOperationResult' 'Windows.Security.Credentials'
    §option = WinType 'Windows.Security.Credentials.KeyCredentialCreationOption' 'Windows.Security.Credentials'
    §buffers = WinType 'Windows.Security.Cryptography.CryptographicBuffer' 'Windows.Security.Cryptography'
    §asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { §_.Name -eq 'AsTask' -and §_.GetParameters().Count -eq 1 -and §_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
    function Await(§op, §type) {
        §task = §asTask.MakeGenericMethod(§type).Invoke(§null, @(§op))
        §null = §task.Wait(-1)
        §task.Result
    }
    §supported = Await (§kcm::IsSupportedAsync()) ([bool])
    if ('@MODE@' -eq 'check') {
        if (§supported) { Write-Output 'NVA OK true' } else { Write-Output 'NVA OK false' }
        exit
    }
    if (-not §supported) { Write-Output 'NVA ERR NotSupported'; exit }
    §found = Await (§kcm::OpenAsync('@NAME@')) §retrieval
    if ("§(§found.Status)" -ne 'Success' -and '@CREATE@' -eq '1') {
        §found = Await (§kcm::RequestCreateAsync('@NAME@', [Enum]::Parse(§option, 'ReplaceExisting'))) §retrieval
    }
    if ("§(§found.Status)" -ne 'Success') { Write-Output "NVA ERR §(§found.Status)"; exit }
    # De gegevens gaan als .NET-buffer naar Windows en komen via .NET terug: PowerShell kan een buffer van Windows
    # zelf (een COM-object) niet altijd als IBuffer doorgeven.
    §ext = [System.Runtime.InteropServices.WindowsRuntime.WindowsRuntimeBufferExtensions]
    §ibuffer = WinType 'Windows.Storage.Streams.IBuffer' 'Windows.Storage.Streams'
    §credential = WinType 'Windows.Security.Credentials.KeyCredential' 'Windows.Security.Credentials'
    [byte[]]§bytes = [Convert]::FromBase64String('@CHALLENGE@')
    §data = §ext::AsBuffer(§bytes)
    try {
        §pending = §found.Credential.RequestSignAsync(§data)
    } catch {
        §pending = §credential.GetMethod('RequestSignAsync').Invoke(§found.Credential, [object[]]@(§data))
    }
    §signed = Await §pending §operation
    if ("§(§signed.Status)" -ne 'Success') { Write-Output "NVA ERR §(§signed.Status)"; exit }
    §raw = §signed.Result
    §out = §null
    try { §out = [byte[]]§ext.GetMethod('ToArray', [Type[]]@(§ibuffer)).Invoke(§null, [object[]]@(§raw)) } catch { }
    if (§null -eq §out) { try { §out = [byte[]]§ext::ToArray(§raw) } catch { } }
    if (§null -eq §out) {
        Write-Output ('NVA OK ' + §buffers::EncodeToBase64String(§raw))
    } else {
        Write-Output ('NVA OK ' + [Convert]::ToBase64String(§out))
    }
} catch {
    Write-Output ('NVA ERR Fout ' + §_.Exception.Message)
}
""".trimIndent()
}
