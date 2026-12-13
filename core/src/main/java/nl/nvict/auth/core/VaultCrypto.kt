package nl.nvict.auth.core

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Versleuteling van de kluis. Alleen standaardbouwstenen van het platform:
 * AES-256-GCM voor de inhoud en PBKDF2-HMAC-SHA256 om van de code een sleutel te maken.
 */
object VaultCrypto {
    /** Aantal rondes voor PBKDF2-HMAC-SHA256 (advies OWASP). */
    const val ITERATIONS = 600_000
    const val KEY_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun randomBytes(count: Int): ByteArray = ByteArray(count).also { random.nextBytes(it) }

    fun newKey(): ByteArray = randomBytes(KEY_BYTES)

    fun deriveKey(code: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(code, salt, iterations, KEY_BYTES * 8)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** Versleutelt [plain]; het resultaat is nonce (12 bytes) + versleutelde inhoud met controlecode. */
    fun seal(key: ByteArray, plain: ByteArray): ByteArray {
        val nonce = randomBytes(NONCE_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        return nonce + cipher.doFinal(plain)
    }

    /** Gooit [GeneralSecurityException] bij een verkeerde sleutel of beschadigde inhoud. */
    fun open(key: ByteArray, sealed: ByteArray): ByteArray {
        if (sealed.size <= NONCE_BYTES) throw GeneralSecurityException(tr("Te kort", "Too short"))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES))
        return cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
    }

    internal fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    internal fun unb64(text: String): ByteArray = Base64.getDecoder().decode(text)
}

class WrongCodeException : Exception(tr("De code klopt niet.", "The code is not correct."))

/**
 * Het kluisbestand op het toestel. De inhoud ([data]) is versleuteld met een willekeurige kluissleutel.
 * Die kluissleutel staat er twee keer in verpakt bij: met de sleutel uit de code ([byCode]) en, als de
 * vingerafdruk aan staat, met een sleutel uit de beveiligde opslag van het toestel ([byBio] met [bioIv]).
 * De code zelf en de kluissleutel staan nergens leesbaar.
 */
data class VaultFile(
    val salt: ByteArray,
    val iterations: Int,
    val byCode: ByteArray,
    val bioIv: ByteArray?,
    val byBio: ByteArray?,
    val data: ByteArray,
    /** Instellingen van dit toestel die geheim moeten blijven (synchronisatie), versleuteld met de kluissleutel. */
    val settings: ByteArray? = null
) {
    val hasBio: Boolean get() = bioIv != null && byBio != null

    fun toJson(): String = buildJsonObject {
        put("app", APP)
        put("type", "vault")
        put("version", VERSION)
        put("kdf", KDF)
        put("salt", VaultCrypto.b64(salt))
        put("iterations", iterations)
        put("byCode", VaultCrypto.b64(byCode))
        if (bioIv != null && byBio != null) {
            put("bioIv", VaultCrypto.b64(bioIv))
            put("byBio", VaultCrypto.b64(byBio))
        }
        put("data", VaultCrypto.b64(data))
        if (settings != null) put("settings", VaultCrypto.b64(settings))
    }.toString()

    /** Leest de versleutelde instellingen van dit toestel (leeg als er geen zijn of ze niet te lezen zijn). */
    private fun readSettings(key: ByteArray): Map<String, String> {
        val sealed = settings ?: return emptyMap()
        return try {
            val o = VaultJson.parse(String(VaultCrypto.open(key, sealed), Charsets.UTF_8)) ?: return emptyMap()
            SETTING_KEYS.associateWith { o.str(it) }.filterValues { it.isNotEmpty() }
        } catch (e: GeneralSecurityException) {
            emptyMap()
        }
    }

    private fun writeSettings(key: ByteArray, values: Map<String, String>): VaultFile {
        val kept = values.filterValues { it.isNotEmpty() }
        return if (kept.isEmpty()) copy(settings = null)
        else copy(settings = VaultCrypto.seal(key, buildJsonObject {
            kept.forEach { (name, value) -> put(name, value) }
        }.toString().toByteArray(Charsets.UTF_8)))
    }

    /** Adres van de NAS en koppelcode, of null als synchroniseren niet is ingesteld (of niet te lezen is). */
    fun syncSettings(key: ByteArray): SyncSettings? {
        val values = readSettings(key)
        val url = values[SYNC_URL].orEmpty()
        val code = values[SYNC_CODE].orEmpty()
        return if (url.isNotEmpty() && SyncKeys.isValid(code)) SyncSettings(url, code) else null
    }

    fun withSyncSettings(key: ByteArray, sync: SyncSettings?): VaultFile {
        val values = readSettings(key).toMutableMap()
        if (sync == null) {
            values.remove(SYNC_URL)
            values.remove(SYNC_CODE)
        } else {
            values[SYNC_URL] = sync.url
            values[SYNC_CODE] = SyncKeys.normalize(sync.code)
        }
        return writeSettings(key, values)
    }

    /** Map en wachtwoord van het synchroniseren via een map, of null als dat niet is ingesteld. */
    fun folderSync(key: ByteArray): FolderSync.Settings? {
        val values = readSettings(key)
        val folder = values[SYNC_FOLDER].orEmpty()
        val password = values[SYNC_PASSWORD].orEmpty()
        return if (folder.isNotEmpty() && password.isNotEmpty()) FolderSync.Settings(folder, password) else null
    }

    fun withFolderSync(key: ByteArray, sync: FolderSync.Settings?): VaultFile {
        val values = readSettings(key).toMutableMap()
        if (sync == null) {
            values.remove(SYNC_FOLDER)
            values.remove(SYNC_PASSWORD)
        } else {
            values[SYNC_FOLDER] = sync.folder
            values[SYNC_PASSWORD] = sync.password
        }
        return writeSettings(key, values)
    }

    /** Map en wachtwoord van de automatische back-up, of null als die niet is ingesteld. */
    fun autoBackup(key: ByteArray): AutoBackup.Settings? {
        val values = readSettings(key)
        val folder = values[BACKUP_FOLDER].orEmpty()
        val password = values[BACKUP_PASSWORD].orEmpty()
        return if (folder.isNotEmpty() && password.isNotEmpty()) AutoBackup.Settings(folder, password) else null
    }

    fun withAutoBackup(key: ByteArray, backup: AutoBackup.Settings?): VaultFile {
        val values = readSettings(key).toMutableMap()
        if (backup == null) {
            values.remove(BACKUP_FOLDER)
            values.remove(BACKUP_PASSWORD)
        } else {
            values[BACKUP_FOLDER] = backup.folder
            values[BACKUP_PASSWORD] = backup.password
        }
        return writeSettings(key, values)
    }

    /** Kluissleutel via de code. Duurt even (PBKDF2); niet op de hoofdthread aanroepen. */
    fun unlock(code: CharArray): ByteArray {
        val codeKey = VaultCrypto.deriveKey(code, salt, iterations)
        try {
            return VaultCrypto.open(codeKey, byCode)
        } catch (e: GeneralSecurityException) {
            throw WrongCodeException()
        }
    }

    fun read(key: ByteArray): Vault =
        try {
            VaultJson.decode(String(VaultCrypto.open(key, data), Charsets.UTF_8))
        } catch (e: GeneralSecurityException) {
            throw VaultException(tr("De kluis is niet te openen (beschadigd of verkeerde sleutel).", "The vault cannot be opened (damaged or wrong key)."))
        }

    fun write(key: ByteArray, vault: Vault): VaultFile =
        copy(data = VaultCrypto.seal(key, VaultJson.encode(vault).toByteArray(Charsets.UTF_8)))

    /** Nieuwe code: alleen de verpakking van de kluissleutel verandert; de vingerafdruk blijft werken. */
    fun withCode(key: ByteArray, code: CharArray, iterations: Int = VaultCrypto.ITERATIONS): VaultFile {
        val newSalt = VaultCrypto.randomBytes(16)
        val codeKey = VaultCrypto.deriveKey(code, newSalt, iterations)
        return copy(salt = newSalt, iterations = iterations, byCode = VaultCrypto.seal(codeKey, key))
    }

    fun withBio(iv: ByteArray, wrapped: ByteArray): VaultFile = copy(bioIv = iv, byBio = wrapped)

    fun withoutBio(): VaultFile = copy(bioIv = null, byBio = null)

    companion object {
        private const val SYNC_URL = "syncUrl"
        private const val SYNC_CODE = "syncCode"
        private const val BACKUP_FOLDER = "backupFolder"
        private const val BACKUP_PASSWORD = "backupPassword"
        private const val SYNC_FOLDER = "syncFolder"
        private const val SYNC_PASSWORD = "syncPassword"
        private val SETTING_KEYS = listOf(SYNC_URL, SYNC_CODE, BACKUP_FOLDER, BACKUP_PASSWORD, SYNC_FOLDER, SYNC_PASSWORD)

        const val APP = "NVict Auth"
        const val VERSION = 1
        const val KDF = "PBKDF2-HMAC-SHA256"

        /** Nieuwe kluis; geeft het bestand en de kluissleutel. */
        fun create(code: CharArray, vault: Vault = Vault(), iterations: Int = VaultCrypto.ITERATIONS): Pair<VaultFile, ByteArray> {
            val key = VaultCrypto.newKey()
            val salt = VaultCrypto.randomBytes(16)
            val codeKey = VaultCrypto.deriveKey(code, salt, iterations)
            val file = VaultFile(
                salt = salt,
                iterations = iterations,
                byCode = VaultCrypto.seal(codeKey, key),
                bioIv = null,
                byBio = null,
                data = VaultCrypto.seal(key, VaultJson.encode(vault).toByteArray(Charsets.UTF_8))
            )
            return file to key
        }

        fun fromJson(text: String): VaultFile {
            val o = VaultJson.parse(text) ?: throw VaultException(tr("Het kluisbestand is onleesbaar.", "The vault file cannot be read."))
            if (o.str("type") != "vault") throw VaultException(tr("Dit is geen kluisbestand van NVict Auth.", "This is not a vault file of NVict Auth."))
            if (o.int("version", 1) > VERSION) throw VaultException(tr("Deze kluis is van een nieuwere versie van NVict Auth; werk de app bij.", "This vault is from a newer version of NVict Auth; update the app."))
            try {
                val bioIv = o.str("bioIv")
                val byBio = o.str("byBio")
                return VaultFile(
                    salt = VaultCrypto.unb64(o.str("salt")),
                    iterations = o.int("iterations", VaultCrypto.ITERATIONS),
                    byCode = VaultCrypto.unb64(o.str("byCode")),
                    bioIv = if (bioIv.isNotEmpty() && byBio.isNotEmpty()) VaultCrypto.unb64(bioIv) else null,
                    byBio = if (bioIv.isNotEmpty() && byBio.isNotEmpty()) VaultCrypto.unb64(byBio) else null,
                    data = VaultCrypto.unb64(o.str("data")),
                    settings = o.str("settings").takeIf { it.isNotEmpty() }?.let { VaultCrypto.unb64(it) }
                )
            } catch (e: IllegalArgumentException) {
                throw VaultException(tr("Het kluisbestand is beschadigd.", "The vault file is damaged."))
            }
        }
    }
}

/**
 * Back-upbestand: de hele kluis, versleuteld met een eigen wachtwoord. Los van het toestel te bewaren
 * (NAS, OneDrive) en op elk toestel terug te zetten.
 */
object Backup {
    const val VERSION = 1
    const val EXTENSION = "nvauth"

    fun export(vault: Vault, password: CharArray, iterations: Int = VaultCrypto.ITERATIONS): String {
        val salt = VaultCrypto.randomBytes(16)
        val key = VaultCrypto.deriveKey(password, salt, iterations)
        return buildJsonObject {
            put("app", VaultFile.APP)
            put("type", "backup")
            put("version", VERSION)
            put("kdf", VaultFile.KDF)
            put("salt", VaultCrypto.b64(salt))
            put("iterations", iterations)
            put("data", VaultCrypto.b64(VaultCrypto.seal(key, VaultJson.encode(vault).toByteArray(Charsets.UTF_8))))
        }.toString()
    }

    fun isBackup(text: String): Boolean = VaultJson.parse(text.trim())?.str("type") == "backup"

    /** Gooit [WrongCodeException] bij een verkeerd wachtwoord. Duurt even (PBKDF2). */
    fun restore(text: String, password: CharArray): Vault {
        val o = VaultJson.parse(text.trim()) ?: throw VaultException(tr("Dit is geen back-up van NVict Auth.", "This is not a backup of NVict Auth."))
        if (o.str("type") != "backup") throw VaultException(tr("Dit is geen back-up van NVict Auth.", "This is not a backup of NVict Auth."))
        if (o.int("version", 1) > VERSION) throw VaultException(tr("Deze back-up is van een nieuwere versie van NVict Auth; werk de app bij.", "This backup is from a newer version of NVict Auth; update the app."))
        val salt: ByteArray
        val data: ByteArray
        try {
            salt = VaultCrypto.unb64(o.str("salt"))
            data = VaultCrypto.unb64(o.str("data"))
        } catch (e: IllegalArgumentException) {
            throw VaultException(tr("De back-up is beschadigd.", "The backup is damaged."))
        }
        val key = VaultCrypto.deriveKey(password, salt, o.int("iterations", VaultCrypto.ITERATIONS))
        val plain = try {
            VaultCrypto.open(key, data)
        } catch (e: GeneralSecurityException) {
            throw WrongCodeException()
        }
        return VaultJson.decode(String(plain, Charsets.UTF_8))
    }
}

/**
 * Automatische back-up: na een wijziging schrijft de app zelf een back-upbestand in een map die één keer gekozen is.
 * Eén bestand per dag (een latere wijziging op dezelfde dag vervangt het), de laatste [KEEP] dagen blijven staan.
 * Het wachtwoord staat versleuteld in het kluisbestand, bij de andere instellingen van het toestel.
 */
object AutoBackup {
    /** [folder]: op Windows het pad van de map, op Android de verwijzing naar de gekozen map. */
    data class Settings(val folder: String, val password: String)

    const val PREFIX = "NVict-Auth-auto-"
    const val KEEP = 10
    const val MIN_PASSWORD = 8

    /** Bestandsnaam voor een dag, bijvoorbeeld NVict-Auth-auto-2026-12-07.nvauth. */
    fun fileName(date: java.time.LocalDate): String = PREFIX + date.toString() + "." + Backup.EXTENSION

    fun isAutoFile(name: String): Boolean = name.startsWith(PREFIX) && name.endsWith("." + Backup.EXTENSION)

    /** Welke van deze bestanden weg mogen: alles behalve de nieuwste [KEEP] automatische back-ups. */
    fun toDelete(names: List<String>): List<String> =
        names.filter { isAutoFile(it) }.distinct().sortedDescending().drop(KEEP)

    /** Kenmerk van de inhoud van de kluis: is dat gelijk aan dat van de laatste back-up, dan is er niets te doen. */
    fun signature(vault: Vault): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(VaultJson.encode(vault).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
