package nl.nvict.auth

import nl.nvict.auth.core.tr
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import nl.nvict.auth.core.AutoBackup
import nl.nvict.auth.core.FolderSync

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
        tr("gekozen map", "chosen folder")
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
            ?: throw IllegalStateException(tr("het bestand is niet aan te maken in de gekozen map", "the file cannot be created in the chosen folder"))
    }

    private fun fill(context: Context, target: Uri, mode: String, text: String) {
        val out = context.contentResolver.openOutputStream(target, mode)
            ?: throw IllegalStateException(tr("het bestand is niet te openen", "the file cannot be opened"))
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    /** Inhoud van [name] in de map, of null als het bestand er niet is. Gooit een uitzondering als de map weg is. */
    fun read(context: Context, folder: String, name: String): String? {
        val tree = Uri.parse(folder)
        val uri = children(context, tree).firstOrNull { it.first == name }?.second ?: return null
        val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException(tr("het bestand is niet te openen", "the file cannot be opened"))
        return input.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** De map als plek voor het synchroniseren via een map. */
    fun store(context: Context, folder: String): FolderSync.Store = object : FolderSync.Store {
        override fun read(name: String): String? = read(context, folder, name)
        override fun write(name: String, text: String) = put(context, folder, name, text)
    }

    /**
     * Schrijft [text] als [name] in de map (een bestaand bestand met die naam wordt vervangen) en ruimt de oudste
     * automatische back-ups op. Gooit een uitzondering als de map weg is of de toestemming is ingetrokken.
     */
    fun write(context: Context, folder: String, name: String, text: String) {
        put(context, folder, name, text)
        val tree = Uri.parse(folder)
        val after = children(context, tree)
        val gone = AutoBackup.toDelete(after.map { it.first }).toSet()
        after.filter { it.first in gone }.forEach { (_, uri) ->
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }
    }

    /** Schrijft [text] als [name] in de map; een bestaand bestand met die naam wordt vervangen. */
    private fun put(context: Context, folder: String, name: String, text: String) {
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
    }
}
