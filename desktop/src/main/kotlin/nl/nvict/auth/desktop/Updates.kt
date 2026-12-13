package nl.nvict.auth.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import nl.nvict.auth.core.VersionCheck
import nl.nvict.auth.core.tr
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest

/**
 * Nieuwe versie zoeken en installeren, alleen voor de versie van www.nvict.nl. De versie uit de Microsoft Store wordt
 * door de Store bijgewerkt en zoekt of downloadt zelf niets. Er wordt niets over de gebruiker of de pc meegestuurd.
 */
object Updates {
    const val CHECK_URL = "https://www.nvict.nl/software/updates/nvict_auth_version.json"
    private const val SITE = "https://www.nvict.nl/software/NVict_Auth/"

    /** De pagina in de taal van het programma. */
    val PRIVACY_URL: String get() = SITE + tr("privacy.html", "privacy_en.html")
    val DISCLAIMER_URL: String get() = SITE + tr("disclaimer.html", "disclaimer_en.html")

    private const val MAX_BYTES = 400L * 1024 * 1024

    private interface Kernel32 : StdCallLibrary {
        fun GetCurrentPackageFamilyName(length: IntByReference, name: Pointer?): Int
    }

    /** Draait het programma als app uit de Microsoft Store (MSIX)? */
    val packaged: Boolean by lazy {
        try {
            val kernel = Native.load("kernel32", Kernel32::class.java)
            // 122 = er is een pakketnaam (de buffer was te klein); 15700 = geen pakket
            kernel.GetCurrentPackageFamilyName(IntByReference(0), null) == 122
        } catch (e: Throwable) {
            false
        }
    }

    private fun open(url: String): HttpURLConnection {
        if (!VersionCheck.trusted(url)) throw IllegalStateException(tr("het adres is niet van www.nvict.nl", "the address is not from www.nvict.nl"))
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 6000
        connection.readTimeout = 15000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", "NVict Auth")
        return connection
    }

    /** De nieuwste versie volgens de website, of null als er niets (bruikbaars) staat. Gooit bij geen verbinding. */
    fun latest(): VersionCheck.Latest? {
        val connection = open(CHECK_URL)
        try {
            if (connection.responseCode != 200) return null
            val text = connection.inputStream.use { it.readNBytes(64 * 1024).toString(Charsets.UTF_8) }
            return VersionCheck.parse(text)
        } finally {
            connection.disconnect()
        }
    }

    /** Haalt de installer op en controleert de controlesom. Klopt die niet, dan wordt het bestand weggegooid. */
    fun download(latest: VersionCheck.Latest): File {
        val dir = Files.createTempDirectory("NVictAuth_update_").toFile()
        val file = File(dir, "NVict_Auth_Setup.exe")
        val digest = MessageDigest.getInstance("SHA-256")
        val connection = open(latest.url)
        try {
            if (connection.responseCode != 200) throw IllegalStateException(tr("de download is niet gevonden (${connection.responseCode})", "the download was not found (${connection.responseCode})"))
            var total = 0L
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw IllegalStateException(tr("de download is te groot", "the download is too large"))
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                }
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            connection.disconnect()
        }
        val sum = digest.digest().joinToString("") { "%02x".format(it) }
        if (sum != latest.sha256) {
            file.delete()
            throw IllegalStateException(tr("de controlesom van de download klopt niet; de download is verwijderd", "the checksum of the download is wrong; the download was removed"))
        }
        return file
    }

    /** Start de installer; het programma moet daarna zelf sluiten, anders kan de installer de bestanden niet vervangen. */
    fun install(file: File) {
        // Via "start": het installatieprogramma mag dan zelf om beheerdersrechten vragen
        ProcessBuilder("cmd.exe", "/c", "start", "\"\"", file.absolutePath).start()
    }

    fun browse(url: String) {
        runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
    }
}
