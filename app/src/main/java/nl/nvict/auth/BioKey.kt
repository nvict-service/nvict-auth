package nl.nvict.auth

import nl.nvict.auth.core.tr
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Sleutel in de beveiligde opslag van het toestel (Android Keystore) waarmee de kluissleutel verpakt wordt.
 * De sleutel verlaat het toestel nooit en is alleen te gebruiken direct na een geslaagde vingerafdruk
 * (of andere sterke biometrie). Komt er een vingerafdruk bij, dan maakt Android de sleutel ongeldig en
 * is één keer de code nodig.
 */
object BioKey {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "nvict_auth_bio"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun keyStore(): KeyStore = KeyStore.getInstance(STORE).apply { load(null) }

    private fun key(): SecretKey? = keyStore().getKey(ALIAS, null) as? SecretKey

    /** Maakt een nieuwe sleutel (een bestaande wordt vervangen). */
    fun create() {
        delete()
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            .setInvalidatedByBiometricEnrollment(true)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    }

    fun delete() {
        try {
            keyStore().deleteEntry(ALIAS)
        } catch (e: Exception) {
            // Bestond niet
        }
    }

    /** Om de kluissleutel te verpakken (bij het aanzetten). Werkt pas na de vingerafdruk. */
    fun encryptCipher(): Cipher {
        val key = key() ?: throw IllegalStateException(tr("Geen sleutel", "No key"))
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    /**
     * Om de kluissleutel uit te pakken (bij het openen). Gooit KeyPermanentlyInvalidatedException als de
     * vingerafdrukken op het toestel gewijzigd zijn.
     */
    fun decryptCipher(iv: ByteArray): Cipher {
        val key = key() ?: throw IllegalStateException(tr("Geen sleutel", "No key"))
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
    }
}
