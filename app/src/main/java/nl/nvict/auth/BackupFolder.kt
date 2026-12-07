package nl.nvict.auth

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import nl.nvict.auth.core.AutoBackup

/**
 * De map voor de automatische back-up: één keer gekozen met de mappenkiezer van Android. De app mag daarna alleen in
 * die map lezen en schrijven (blijvende toestemming), zonder een opslagrecht voor de hele telefoon.
 */
object BackupFolder {

    /** Leesbare naam van de gekozen map, bijvoorbeeld "Documents/NVict Auth". */
    fun label(folder: String): String = try {
        val id = DocumentsContract.getTreeDocumentId(Uri.parse(folder))
        id.substringAfter(':').ifEmpty { id }
    } catch (e: Exception) {
        "gekozen map"
    }

    private fun children(context: Context, tree: Uri): List<Pair<String, Uri>> {
        val parent = DocumentsContract.getTreeDocumentId(tree)
        val list = mutableListOf<Pair<String, Uri>>()
        context.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                list += name to DocumentsContract.buildDocumentUriUsingTree(tree, id)
            }
        }
        return list
    }

    private fun create(context: Context, tree: Uri, name: String): Uri {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        return DocumentsContract.createDocument(context.contentResolver, parent, "application/octet-stream", name)
            ?: throw IllegalStateException("het bestand is niet aan te maken in de gekozen map")
    }

    private fun fill(context: Context, target: Uri, mode: String, text: String) {
        val out = context.contentResolver.openOutputStream(target, mode)
            ?: throw IllegalStateException("het bestand is niet te openen")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    /**
     * Schrijft [text] als [name] in de map (een bestaand bestand met die naam wordt vervangen) en ruimt de oudste
     * automatische back-ups op. Gooit een uitzondering als de map weg is of de toestemming is ingetrokken.
     */
    fun write(context: Context, folder: String, name: String, text: String) {
        val tree = Uri.parse(folder)
        val before = children(context, tree)
        val existing = before.firstOrNull { it.first == name }?.second
        if (existing == null) {
            fill(context, create(context, tree, name), "w", text)
        } else {
            try {
                fill(context, existing, "wt", text)
            } catch (e: Exception) {
                // Niet elke opslag kan een bestand overschrijven: dan weg en opnieuw
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, existing) }
                fill(context, create(context, tree, name), "w", text)
            }
        }
        val after = children(context, tree)
        val gone = AutoBackup.toDelete(after.map { it.first }).toSet()
        after.filter { it.first in gone }.forEach { (_, uri) ->
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }
    }
}
