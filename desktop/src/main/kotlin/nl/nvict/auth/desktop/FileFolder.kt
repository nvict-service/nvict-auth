package nl.nvict.auth.desktop

import nl.nvict.auth.core.tr
import nl.nvict.auth.core.FolderSync
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Een gewone map op de pc (bijvoorbeeld de map van OneDrive) als plek voor het synchroniseren via een map. */
class FileFolder(private val dir: File) : FolderSync.Store {

    override fun read(name: String): String? {
        if (!dir.isDirectory) throw IllegalStateException(tr("de map ${dir.path} is er niet", "the folder ${dir.path} does not exist"))
        val file = File(dir, name)
        return if (file.isFile) file.readText(Charsets.UTF_8) else null
    }

    /** Eerst naast het bestand schrijven en dan wisselen, zodat er nooit een half bestand in de map staat. */
    override fun write(name: String, text: String) {
        if (!dir.isDirectory) throw IllegalStateException(tr("de map ${dir.path} is er niet", "the folder ${dir.path} does not exist"))
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(text, Charsets.UTF_8)
        Files.move(tmp.toPath(), File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
