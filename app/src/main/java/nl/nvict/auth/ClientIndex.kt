package nl.nvict.auth

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import java.security.MessageDigest

/**
 * Lijst buiten de kluis met alleen de Klant-id's waar minstens één code bij hoort. IDP lite toont daarmee de knop
 * "2FA-codes" alleen bij klanten waar er iets te zien is. Er staan geen namen, codes of sleutels in. De lijst wordt
 * bijgewerkt bij elke wijziging van de kluis (ook na synchroniseren) en gewist als de kluis gewist wordt.
 */
object ClientIndex {
    private const val PREFS = "nvict_auth_clients"
    private const val KEY = "ids"

    fun save(context: Context, ids: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, ids).apply()
    }

    fun read(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, null)?.toSet() ?: emptySet()

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

/**
 * Geeft de lijst uit [ClientIndex] aan IDP lite: `content://nl.nvict.auth.clients/ids`, kolom `client_id`.
 * Alleen voor het pakket van IDP lite met de handtekening van IDP lite; elke andere app krijgt een lege lijst.
 */
class ClientIdsProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val cursor = MatrixCursor(arrayOf(COLUMN))
        val ctx = context ?: return cursor
        if (!isIdpLite(ctx)) return cursor
        ClientIndex.read(ctx).sorted().forEach { cursor.addRow(arrayOf<Any>(it)) }
        return cursor
    }

    private fun isIdpLite(ctx: Context): Boolean {
        val caller = callingPackage ?: return false
        if (caller != IdpLink.IDP_PACKAGE) return false
        return try {
            val info = ctx.packageManager.getPackageInfo(caller, PackageManager.GET_SIGNING_CERTIFICATES)
            val signers = info.signingInfo?.apkContentsSigners ?: return false
            signers.isNotEmpty() && signers.all { signer ->
                val hash = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray()).joinToString("") { "%02X".format(it) }
                hash == IDP_LITE_CERT
            }
        } catch (e: Exception) {
            false
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val COLUMN = "client_id"

        /** SHA-256 van het certificaat waarmee IDP lite ondertekend is (`signing/nvict-planning.jks` in die repo). */
        const val IDP_LITE_CERT = "4DB9A19B954AB4D90857D584B8E43F951983ACFDC2BB36D91221B4B79ADF919C"
    }
}
