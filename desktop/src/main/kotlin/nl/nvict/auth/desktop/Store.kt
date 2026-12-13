package nl.nvict.auth.desktop

import java.io.File
import java.util.Properties

/** Map van het programma: %APPDATA%\NVict Auth (kluisbestand, instellingen, koppeling met IDP lite). */
object AppDir {
    val dir: File by lazy {
        val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: System.getProperty("user.home")
        File(base, "NVict Auth").apply { mkdirs() }
    }

    /** Map van IDP lite op deze pc (voor de klantkoppeling). */
    val idpLite: File
        get() {
            val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: System.getProperty("user.home")
            return File(base, "IDP lite")
        }

    /** IDP lite is op deze pc in gebruik: alleen dan toont NVict Auth de onderdelen voor klanten. */
    val hasIdpLite: Boolean
        get() = idpLite.isDirectory

    val version: String by lazy {
        runCatching {
            AppDir::class.java.getResourceAsStream("/version.properties")?.use { ins ->
                Properties().apply { load(ins) }.getProperty("version")
            }
        }.getOrNull()?.takeIf { it.isNotBlank() && !it.contains("@") } ?: "Windows"
    }
}

/** Instellingen van dit toestel (niet geheim): een gewoon tekstbestand in de map van het programma. */
class Prefs(private val file: File) {
    private val values = Properties()

    init {
        runCatching { if (file.exists()) file.inputStream().use { values.load(it) } }
    }

    @Synchronized
    fun string(key: String): String? = values.getProperty(key)

    fun int(key: String, default: Int): Int = string(key)?.toIntOrNull() ?: default

    fun bool(key: String, default: Boolean): Boolean = string(key)?.let { it == "true" } ?: default

    @Synchronized
    fun put(key: String, value: String?) {
        if (value == null) values.remove(key) else values.setProperty(key, value)
        runCatching { file.outputStream().use { values.store(it, "NVict Auth") } }
    }

    fun put(key: String, value: Int) = put(key, value.toString())

    fun put(key: String, value: Boolean) = put(key, value.toString())
}
