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
        if (sealed.size <= NONCE_BYTES) throw GeneralSecurityException("Te kort")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES))
        return cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
    }

    internal fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    internal fun unb64(text: String): ByteArray = Base64.getDecoder().decode(text)
}

class WrongCodeException : Exception("De code klopt niet.")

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

    /** Adres van de NAS en koppelcode, of null als synchroniseren niet is ingesteld (of niet te lezen is). */
    fun syncSettings(key: ByteArray): SyncSettings? {
        val sealed = settings ?: return null
        return try {
            val o = VaultJson.parse(String(VaultCrypto.open(key, sealed), Charsets.UTF_8)) ?: return null
            val url = o.str("syncUrl")
            val code = o.str("syncCode")
            if (url.isNotEmpty() && SyncKeys.isValid(code)) SyncSettings(url, code) else null
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    fun withSyncSettings(key: ByteArray, sync: SyncSettings?): VaultFile =
        if (sync == null) copy(settings = null)
        else copy(settings = VaultCrypto.seal(key, buildJsonObject {
            put("syncUrl", sync.url)
            put("syncCode", SyncKeys.normalize(sync.code))
        }.toString().toByteArray(Charsets.UTF_8)))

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
            throw VaultException("De kluis is niet te openen (beschadigd of verkeerde sleutel).")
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
            val o = VaultJson.parse(text) ?: throw VaultException("Het kluisbestand is onleesbaar.")
            if (o.str("type") != "vault") throw VaultException("Dit is geen kluisbestand van NVict Auth.")
            if (o.int("version", 1) > VERSION) throw VaultException("Deze kluis is van een nieuwere versie van NVict Auth; werk de app bij.")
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
                throw VaultException("Het kluisbestand is beschadigd.")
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
        val o = VaultJson.parse(text.trim()) ?: throw VaultException("Dit is geen back-up van NVict Auth.")
        if (o.str("type") != "backup") throw VaultException("Dit is geen back-up van NVict Auth.")
        if (o.int("version", 1) > VERSION) throw VaultException("Deze back-up is van een nieuwere versie van NVict Auth; werk de app bij.")
        val salt: ByteArray
        val data: ByteArray
        try {
            salt = VaultCrypto.unb64(o.str("salt"))
            data = VaultCrypto.unb64(o.str("data"))
        } catch (e: IllegalArgumentException) {
            throw VaultException("De back-up is beschadigd.")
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
