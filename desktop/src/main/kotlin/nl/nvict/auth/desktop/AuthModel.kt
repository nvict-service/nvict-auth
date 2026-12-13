package nl.nvict.auth.desktop

import nl.nvict.auth.core.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.nvict.auth.core.Appearance
import nl.nvict.auth.core.AutoBackup
import nl.nvict.auth.core.Backup
import nl.nvict.auth.core.Entry
import nl.nvict.auth.core.FolderSync
import nl.nvict.auth.core.HttpTransport
import nl.nvict.auth.core.OtpAuth
import nl.nvict.auth.core.SyncClient
import nl.nvict.auth.core.SyncException
import nl.nvict.auth.core.SyncKeys
import nl.nvict.auth.core.SyncSettings
import nl.nvict.auth.core.TRASH_DAYS
import nl.nvict.auth.core.Vault
import nl.nvict.auth.core.VaultFile
import nl.nvict.auth.core.WrongCodeException
import java.awt.image.BufferedImage
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * Alles wat het programma doet met de kluis: openen (code of Windows Hello), wijzigen, back-up, synchroniseren
 * met de NAS. Zelfde regels als de Android-app; de kluis zelf komt uit `:core`.
 */
class AuthModel(dir: File) {

    enum class Stage { LOADING, SETUP, LOCKED, OPEN }

    /** Stand van het synchroniseren met de NAS. */
    /** Stand van het zoeken naar een nieuwe versie. [version] niet leeg = er staat een nieuwere versie klaar. */
    data class UpdateUi(val version: String = "", val busy: Boolean = false, val status: String = "", val problem: Boolean = false)

    data class SyncUi(
        val configured: Boolean = false,
        val url: String = "",
        val code: String = "",
        /** Naam van de map bij synchroniseren via een map; leeg = via de eigen server. */
        val folder: String = "",
        val busy: Boolean = false,
        val status: String = "",
        /** De laatste poging gaf een fout die aandacht vraagt (dus niet: even niet thuis). */
        val problem: Boolean = false
    )

    /** Stand van de automatische back-up. */
    data class BackupUi(
        val enabled: Boolean = false,
        val folder: String = "",
        val busy: Boolean = false,
        val status: String = "",
        val problem: Boolean = false
    )

    /** Klant waarvan de codes getoond worden (geopend vanuit IDP lite). */
    data class ClientFilter(val id: String, val name: String)

    data class UiState(
        val stage: Stage = Stage.LOADING,
        val vault: Vault = Vault(),
        val helloEnabled: Boolean = false,
        /** Windows Hello staat ingesteld op deze pc (null = nog niet bekend). */
        val helloAvailable: Boolean? = null,
        val busy: Boolean = false,
        /** Fout op het slot- of instelscherm. */
        val error: String? = null,
        /** Korte melding onderin. */
        val message: String? = null,
        /** Gescande of geplakte code die nog aangevuld en opgeslagen moet worden. */
        val draft: Entry? = null,
        /** Inhoud van een gekozen back-upbestand, wacht op het wachtwoord. */
        val backupToRestore: String? = null,
        /** Minuten zonder muis of toetsenbord waarna het programma vergrendelt (0 = niet). */
        val lockMinutes: Int = 5,
        val lockOnMinimize: Boolean = true,
        /** Venster niet tonen in schermafbeeldingen en gedeelde schermen. */
        val hideFromCapture: Boolean = true,
        /** Seconden waarna een gekopieerde code van het klembord gaat (0 = niet). */
        val clipSeconds: Int = 30,
        /** De code van de kluis voldoet niet (aantoonbaar) aan de eisen voor de pc. */
        val weakCode: Boolean = false,
        val sync: SyncUi = SyncUi(),
        val autoBackup: BackupUi = BackupUi(),
        val sortCustom: Boolean = false,
        /** Id's van de codes die in het laatste back-upbestand zaten; null = nog nooit een back-up gemaakt. */
        val backedUp: Set<String>? = null,
        /** Klok van de NAS min die van deze pc, in seconden (0 = gelijk of onbekend). */
        val clockOffset: Long = 0,
        /** Kluis wissen na zoveel foute codes achter elkaar (0 = uit). */
        val wipeAfter: Int = 0,
        val failedCodes: Int = 0,
        val clientFilter: ClientFilter? = null,
        /** Thema, accentkleur en tekstgrootte van deze pc. */
        val look: Appearance = Appearance(),
        /** Zoeken naar een nieuwe versie op www.nvict.nl (niet in de versie uit de Microsoft Store). */
        val checkUpdates: Boolean = true,
        val update: UpdateUi = UpdateUi()
    ) {
        val notBackedUp: Int get() = vault.visible.count { backedUp == null || it.id !in backedUp }
    }

    private val prefs = Prefs(File(dir, "settings.properties"))
    private val file = File(dir, "vault.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Alles wat het kluisbestand wijzigt loopt één voor één, in volgorde, over deze thread. */
    private val writerExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "kluis").apply { isDaemon = true } }
    private val writer = writerExecutor.asCoroutineDispatcher()

    @Volatile
    private var vaultFile: VaultFile? = null

    /** Kluissleutel; alleen in het geheugen en alleen zolang het programma open staat. */
    private var key: ByteArray? = null

    private var syncSettings: SyncSettings? = null

    /** Synchroniseren via een map (in plaats van de eigen server). */
    private var folderSync: FolderSync.Settings? = null
    private var folderClient: FolderSync.Client? = null
    private var syncRunning = false
    private var syncAgain = false
    private var syncTimer: Job? = null
    private var syncSoon: Job? = null

    private val _state = MutableStateFlow(
        UiState(
            lockMinutes = prefs.int(PREF_LOCK_MINUTES, 5),
            lockOnMinimize = prefs.bool(PREF_LOCK_MINIMIZE, true),
            hideFromCapture = prefs.bool(PREF_HIDE_CAPTURE, true),
            checkUpdates = prefs.bool(PREF_CHECK_UPDATES, true),
            clipSeconds = prefs.int(PREF_CLIP_SECONDS, 30),
            sortCustom = prefs.bool(PREF_SORT_CUSTOM, false),
            backedUp = prefs.string(PREF_BACKED_UP)?.split(',')?.filter { it.isNotEmpty() }?.toSet(),
            wipeAfter = prefs.int(PREF_WIPE_AFTER, 0),
            failedCodes = prefs.int(PREF_FAILED_CODES, 0),
            look = Appearance(
                theme = prefs.string(PREF_LOOK_THEME) ?: "system",
                accent = prefs.string(PREF_LOOK_ACCENT) ?: "blue",
                textSize = prefs.string(PREF_LOOK_TEXT) ?: "normal"
            )
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        checkUpdates(manual = false)
        scope.launch {
            val loaded = withContext(writer) {
                try {
                    if (file.exists()) VaultFile.fromJson(file.readText()) else null
                } catch (e: Exception) {
                    _state.update { it.copy(error = e.message ?: tr("Het kluisbestand is onleesbaar.", "The vault file cannot be read.")) }
                    null
                }
            }
            vaultFile = loaded
            _state.update {
                when {
                    loaded != null -> it.copy(stage = Stage.LOCKED, helloEnabled = loaded.hasBio)
                    // Bestand bestaat maar is onleesbaar: niet stil overschrijven met een lege kluis
                    file.exists() -> it.copy(stage = Stage.LOCKED)
                    else -> it.copy(stage = Stage.SETUP)
                }
            }
        }
        scope.launch {
            val available = withContext(Dispatchers.IO) { Hello.available() }
            _state.update { it.copy(helloAvailable = available) }
        }
    }

    private fun now(): Long = System.currentTimeMillis()

    private val clientsFile = File(dir, IdpLink.CLIENTS_FILE)
    private var publishedClients: Set<String>? = null

    private var autoBackup: AutoBackup.Settings? = null
    private var backupJob: Job? = null
    private var backupRunning = false

    /**
     * Houdt buiten de kluis bij voor welke Klant-id's er codes zijn (alleen de id's, één per regel), zodat IDP lite de
     * knop 2FA-codes alleen toont waar er iets te zien is.
     */
    private fun publishClients(vault: Vault) {
        val ids = vault.clientIds
        if (ids == publishedClients) return
        publishedClients = ids
        scope.launch(writer) { runCatching { clientsFile.writeText(ids.sorted().joinToString("\n")) } }
    }

    private fun writeToDisk(f: VaultFile) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(f.toJson())
        try {
            java.nio.file.Files.move(
                tmp.toPath(), file.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE
            )
        } catch (e: Exception) {
            file.writeText(f.toJson())
            tmp.delete()
        }
    }

    /** Wijzigt het kluisbestand op de schrijfthread en bewaart het. */
    private fun updateFile(change: (VaultFile) -> VaultFile) {
        scope.launch(writer) {
            val current = vaultFile ?: return@launch
            try {
                val next = change(current)
                writeToDisk(next)
                vaultFile = next
            } catch (e: Exception) {
                _state.update { it.copy(message = tr("Opslaan mislukt: ${e.message}", "Saving failed: ${e.message}")) }
            }
        }
    }

    // ---- Instellen, openen, vergrendelen ----

    fun setup(code: String, withHello: Boolean) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        scope.launch {
            try {
                CodeRule.problem(code)?.let { throw IllegalArgumentException(it) }
                val (created, newKey) = withContext(Dispatchers.Default) { VaultFile.create(code.toCharArray()) }
                withContext(writer) { writeToDisk(created) }
                prefs.put(PREF_CODE_CHECKED, true)
                vaultFile = created
                key = newKey
                _state.update { it.copy(stage = Stage.OPEN, vault = Vault(), busy = false, helloEnabled = false) }
                if (withHello) enableHello()
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = tr("Kluis aanmaken mislukt: ${e.message}", "Creating the vault failed: ${e.message}")) }
            }
        }
    }

    fun unlockWithCode(code: String) {
        val f = vaultFile ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        scope.launch {
            try {
                val (k, vault) = withContext(Dispatchers.Default) {
                    val k = f.unlock(code.toCharArray())
                    k to f.read(k)
                }
                // Nu de code bekend is: voldoet hij aan de eisen voor de pc?
                prefs.put(PREF_CODE_CHECKED, CodeRule.ok(code))
                opened(k, vault)
            } catch (e: WrongCodeException) {
                wrongCode()
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.message ?: tr("Openen mislukt.", "Opening failed.")) }
            }
        }
    }

    /** Foute code: tellen, en de kluis wissen als dat is ingesteld en de grens bereikt is. */
    private fun wrongCode() {
        val failed = _state.value.failedCodes + 1
        val limit = _state.value.wipeAfter
        prefs.put(PREF_FAILED_CODES, failed)
        if (limit > 0 && failed >= limit) {
            wipe()
            return
        }
        val left = if (limit > 0) limit - failed else 0
        _state.update {
            it.copy(
                busy = false,
                failedCodes = failed,
                error = when {
                    left == 1 -> tr("De code klopt niet. Nog 1 poging, daarna wordt de kluis op deze pc gewist.", "The code is not correct. 1 attempt left, then the vault on this PC is wiped.")
                    left in 2..5 -> tr("De code klopt niet. Nog $left pogingen, daarna wordt de kluis op deze pc gewist.", "The code is not correct. $left attempts left, then the vault on this PC is wiped.")
                    else -> tr("De code klopt niet.", "The code is not correct.")
                }
            )
        }
    }

    /** Kluis van deze pc weg (na te veel foute codes). Wat op de NAS en in back-ups staat blijft bestaan. */
    private fun wipe() {
        vaultFile = null
        key = null
        syncSettings = null
        folderSync = null
        folderClient = null
        publishedClients = null
        autoBackup = null
        backupJob?.cancel()
        prefs.put(PREF_BACKUP_SIG, null)
        prefs.put(PREF_BACKUP_AT, null)
        scope.launch(writer) {
            file.delete()
            File(file.parentFile, file.name + ".tmp").delete()
            clientsFile.delete()
        }
        prefs.put(PREF_FAILED_CODES, null)
        prefs.put(PREF_WIPE_AFTER, null)
        prefs.put(PREF_BACKED_UP, null)
        _state.update {
            UiState(
                stage = Stage.SETUP,
                error = tr("De kluis op deze pc is gewist na te veel foute codes.", "The vault on this PC was wiped after too many wrong codes."),
                helloAvailable = it.helloAvailable, lockMinutes = it.lockMinutes, lockOnMinimize = it.lockOnMinimize,
                hideFromCapture = it.hideFromCapture, clipSeconds = it.clipSeconds, sortCustom = it.sortCustom, look = it.look,
                checkUpdates = it.checkUpdates, update = it.update
            )
        }
    }

    private fun opened(k: ByteArray, opened: Vault) {
        key = k
        val sync = vaultFile?.syncSettings(k)
        syncSettings = sync
        val viaFolder = if (sync == null) vaultFile?.folderSync(k) else null
        folderSync = viaFolder
        folderClient = viaFolder?.let { FolderSync.Client(FileFolder(File(it.folder)), it.password) }
        // Wat langer dan 30 dagen in de prullenbak zit gaat nu definitief weg
        val vault = opened.purge(now())
        if (!vault.sameContent(opened)) updateFile { it.write(k, vault) }
        prefs.put(PREF_FAILED_CODES, null)
        publishClients(vault)
        val backup = vaultFile?.autoBackup(k)
        autoBackup = backup
        _state.update {
            it.copy(
                stage = Stage.OPEN, vault = vault, busy = false, error = null, failedCodes = 0, clockOffset = 0,
                weakCode = !prefs.bool(PREF_CODE_CHECKED, false),
                sync = when {
                    sync != null -> SyncUi(configured = true, url = sync.url, code = sync.code)
                    viaFolder != null -> SyncUi(configured = true, folder = viaFolder.folder)
                    else -> SyncUi()
                },
                autoBackup = if (backup != null) BackupUi(enabled = true, folder = backup.folder, status = lastBackupText()) else BackupUi()
            )
        }
        startSyncTimer()
        // Is de kluis anders dan bij de laatste automatische back-up (bijvoorbeeld na een mislukte poging), dan nu
        scheduleBackup(4_000)
    }

    /** Openen met Windows Hello. Annuleren is geen fout; een vervallen sleutel zet Windows Hello uit. */
    fun unlockWithHello() {
        val f = vaultFile ?: return
        val challenge = f.bioIv ?: return
        val wrapped = f.byBio ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        scope.launch {
            try {
                val (k, vault) = withContext(Dispatchers.IO) {
                    val k = Hello.unwrap(challenge, wrapped)
                    k to f.read(k)
                }
                opened(k, vault)
            } catch (e: Hello.HelloException) {
                if (e.gone) {
                    updateFile { it.withoutBio() }
                    _state.update {
                        it.copy(busy = false, helloEnabled = false, error = tr("${e.message} Open met je code en zet Windows Hello opnieuw aan.", "${e.message} Open with your code and turn Windows Hello on again."))
                    }
                } else {
                    _state.update { it.copy(busy = false, error = if (e.cancelled) null else e.message) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.message ?: tr("Openen met Windows Hello is mislukt.", "Opening with Windows Hello failed.")) }
            }
        }
    }

    fun enableHello() {
        val k = key ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        scope.launch {
            try {
                val (challenge, wrapped) = withContext(Dispatchers.IO) { Hello.wrap(k) }
                if (key !== k) return@launch
                updateFile { it.withBio(challenge, wrapped) }
                _state.update { it.copy(busy = false, helloEnabled = true, message = tr("Windows Hello staat aan", "Windows Hello is on")) }
            } catch (e: Hello.HelloException) {
                _state.update { it.copy(busy = false, message = if (e.cancelled) tr("Windows Hello is niet aangezet", "Windows Hello was not turned on") else e.message) }
            } catch (e: Throwable) {
                _state.update { it.copy(busy = false, message = tr("Windows Hello aanzetten is mislukt: ${e.message}", "Turning on Windows Hello failed: ${e.message}")) }
            }
        }
    }

    fun disableHello() {
        updateFile { it.withoutBio() }
        _state.update { it.copy(helloEnabled = false, message = tr("Windows Hello staat uit", "Windows Hello is off")) }
    }

    fun lock() {
        if (_state.value.stage != Stage.OPEN) return
        val old = key
        key = null
        syncSettings = null
        folderSync = null
        folderClient = null
        syncTimer?.cancel()
        syncSoon?.cancel()
        // Stond er nog een automatische back-up te wachten, dan nu meteen (het wachtwoord daarvoor is al bekend)
        val pendingBackup = backupJob?.isActive == true
        val backupVault = _state.value.vault
        val backupSettings = autoBackup
        backupJob?.cancel()
        autoBackup = null
        if (pendingBackup && backupSettings != null) {
            scope.launch { runBackup(force = false, vault = backupVault, settings = backupSettings) }
        }
        _state.update {
            it.copy(
                stage = Stage.LOCKED, vault = Vault(), draft = null, backupToRestore = null, error = null, busy = false,
                sync = SyncUi(), autoBackup = BackupUi(), clientFilter = it.clientFilter
            )
        }
        // Pas wissen als alles wat nog bewaard moest worden bewaard is
        if (old != null) scope.launch(writer) { old.fill(0) }
    }

    fun changeCode(oldCode: String, newCode: String) {
        val f = vaultFile ?: return
        val k = key ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        scope.launch {
            try {
                CodeRule.problem(newCode)?.let { throw IllegalArgumentException(it) }
                withContext(Dispatchers.Default) { f.unlock(oldCode.toCharArray()) }
                withContext(writer) {
                    val current = vaultFile ?: return@withContext
                    val next = current.withCode(k, newCode.toCharArray())
                    writeToDisk(next)
                    vaultFile = next
                }
                prefs.put(PREF_CODE_CHECKED, true)
                _state.update { it.copy(busy = false, weakCode = false, message = tr("De code is gewijzigd", "The code has been changed")) }
            } catch (e: WrongCodeException) {
                _state.update { it.copy(busy = false, message = tr("De huidige code klopt niet", "The current code is not correct")) }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = tr("Code wijzigen mislukt: ${e.message}", "Changing the code failed: ${e.message}")) }
            }
        }
    }

    // ---- Inhoud ----

    /** Past de kluis aan (meteen zichtbaar) en bewaart hem versleuteld. */
    fun change(transform: (Vault, Long) -> Vault) {
        val k = key ?: return
        if (_state.value.stage != Stage.OPEN) return
        val next = transform(_state.value.vault, now())
        _state.update { it.copy(vault = next) }
        publishClients(next)
        scheduleBackup()
        updateFile { it.write(k, next) }
        // Kort wachten, zodat een paar wijzigingen achter elkaar in één keer naar de NAS gaan
        if (syncSettings != null || folderSync != null) {
            syncSoon?.cancel()
            syncSoon = scope.launch {
                delay(3000)
                sync(manual = false)
            }
        }
    }

    fun saveEntry(entry: Entry) = change { v, t -> v.save(entry, t) }

    /** Definitief verwijderen (vanuit de prullenbak). */
    fun deleteEntry(id: String) = change { v, t -> v.delete(id, t) }

    fun trash(ids: Set<String>) {
        if (ids.isEmpty()) return
        change { v, t -> v.trash(ids, t) }
        message(if (ids.size == 1) tr("Naar de prullenbak ($TRASH_DAYS dagen terug te halen)", "Moved to the trash (can be restored for $TRASH_DAYS days)") else tr("${ids.size} codes naar de prullenbak", "${ids.size} codes moved to the trash"))
    }

    fun restore(ids: Set<String>) = change { v, t -> v.restore(ids, t) }

    fun emptyTrash() = change { v, t -> v.trashed.fold(v) { acc, e -> acc.delete(e.id, t) } }

    fun setClient(ids: Set<String>, clientId: String, clientName: String) = change { v, t -> v.setClient(ids, clientId, clientName, t) }

    /** Vanuit IDP lite: alleen de codes van deze klant tonen (blijft staan tot hij gesloten wordt). */
    fun showClient(id: String, name: String) {
        if (id.isBlank()) return
        _state.update { it.copy(clientFilter = ClientFilter(id.trim(), name.trim().ifEmpty { id.trim() })) }
    }

    fun clearClient() = _state.update { it.copy(clientFilter = null) }

    fun setFavorite(ids: Set<String>, favorite: Boolean) = change { v, t -> v.setFavorite(ids, favorite, t) }

    fun moveToGroup(ids: Set<String>, groupId: String) = change { v, t -> v.moveToGroup(ids, groupId, t) }

    /** Nieuwe volgorde van de getoonde codes; de lijst staat daarna in de eigen volgorde. */
    fun reorder(ids: List<String>) {
        change { v, t -> v.reorder(ids, t) }
        setSortCustom(true)
    }

    fun setSortCustom(custom: Boolean) {
        prefs.put(PREF_SORT_CUSTOM, custom)
        _state.update { it.copy(sortCustom = custom) }
    }

    fun setDraft(entry: Entry?) = _state.update { it.copy(draft = entry) }

    fun message(text: String) = _state.update { it.copy(message = text) }

    fun messageShown() = _state.update { it.copy(message = null) }

    /** QR-code uit een afbeelding (bestand, klembord of schermafbeelding). */
    fun scanImage(read: () -> String?, notFound: String) {
        scope.launch {
            val text = withContext(Dispatchers.Default) { read() }
            if (text == null) message(notFound) else scanned(text)
        }
    }

    fun scanImage(image: BufferedImage) = scanImage({ Qr.decode(image) }, tr("Geen QR-code gevonden in deze afbeelding", "No QR code found in this image"))

    /** Inhoud van een QR-code of een geplakte link: één code gaat eerst naar het invoervenster, meerdere komen er meteen bij. */
    fun scanned(text: String) {
        val found = OtpAuth.parseAll(text)
        when {
            found.isEmpty() -> message(tr("Dit is geen code voor tweestapsverificatie (otpauth://…)", "This is not a code for two-step verification (otpauth://…)"))
            found.size > 1 -> addAll(found)
            _state.value.vault.visible.any {
                it.sameCode(found.first()) && it.issuer.equals(found.first().issuer, true) && it.account.equals(found.first().account, true)
            } -> message(tr("Deze code staat er al in", "This code is already in the vault"))
            else -> setDraft(found.first())
        }
    }

    private fun addAll(entries: List<Entry>) {
        var added = 0
        change { v, t ->
            val (next, count) = v.addAll(entries, t)
            added = count
            next
        }
        val skipped = entries.size - added
        message(
            when {
                added == 0 -> tr("Deze codes staan er al in", "These codes are already in the vault")
                skipped > 0 -> tr("$added codes toegevoegd, $skipped stonden er al in", "$added codes added, $skipped were already in the vault")
                added == 1 -> tr("1 code toegevoegd", "1 code added")
                else -> tr("$added codes toegevoegd", "$added codes added")
            }
        )
    }

    // ---- Back-up en import ----

    fun exportBackup(password: String, target: File) {
        val vault = _state.value.vault
        if (_state.value.stage != Stage.OPEN) return
        _state.update { it.copy(busy = true) }
        scope.launch {
            try {
                val text = withContext(Dispatchers.Default) { Backup.export(vault, password.toCharArray()) }
                withContext(Dispatchers.IO) { target.writeText(text) }
                val ids = vault.visible.map { it.id }.toSet()
                prefs.put(PREF_BACKED_UP, ids.joinToString(","))
                _state.update { it.copy(busy = false, backedUp = ids, message = tr("Back-up opgeslagen (${ids.size} codes)", "Backup saved (${ids.size} codes)")) }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = tr("Back-up maken mislukt: ${e.message}", "Making the backup failed: ${e.message}")) }
            }
        }
    }

    /** Gekozen bestand: een eigen back-up (vraagt daarna het wachtwoord) of tekst met otpauth-regels. */
    fun importFile(source: File) {
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    if (source.length() > MAX_IMPORT_BYTES) throw IllegalStateException(tr("het bestand is te groot", "the file is too large"))
                    source.readText()
                }
                if (Backup.isBackup(text)) {
                    _state.update { it.copy(backupToRestore = text) }
                } else {
                    val found = OtpAuth.parseAll(text)
                    if (found.isEmpty()) message(tr("Geen codes gevonden in dit bestand", "No codes found in this file")) else addAll(found)
                }
            } catch (e: Exception) {
                message(tr("Importeren mislukt: ${e.message}", "Importing failed: ${e.message}"))
            }
        }
    }

    fun cancelRestore() = _state.update { it.copy(backupToRestore = null) }

    /** Zet een back-up terug: wat er al is blijft, per code wint de laatste wijziging. */
    fun restoreBackup(password: String) {
        val text = _state.value.backupToRestore ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        scope.launch {
            try {
                val restored = withContext(Dispatchers.Default) { Backup.restore(text, password.toCharArray()) }
                val before = _state.value.vault.visible.size
                change { v, _ -> v.merge(restored) }
                val after = _state.value.vault.visible.size
                _state.update {
                    it.copy(
                        busy = false,
                        backupToRestore = null,
                        message = tr("Back-up teruggezet: ${restored.visible.size} codes in de back-up, ${after - before} nieuw", "Backup restored: ${restored.visible.size} codes in the backup, ${after - before} new")
                    )
                }
            } catch (e: WrongCodeException) {
                _state.update { it.copy(busy = false, message = tr("Het wachtwoord van de back-up klopt niet", "The password of the backup is not correct")) }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, backupToRestore = null, message = e.message ?: tr("Terugzetten mislukt", "Restoring failed")) }
            }
        }
    }

    // ---- Automatische back-up ----

    private fun lastBackupText(): String {
        val at = prefs.string(PREF_BACKUP_AT)?.toLongOrNull() ?: 0L
        if (at == 0L) return tr("Nog geen automatische back-up gemaakt", "No automatic backup made yet")
        val time = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())
        return tr("Laatste back-up: ", "Last backup: ") + time.format(DateTimeFormatter.ofPattern("d-M-yyyy HH:mm"))
    }

    /** Kort na een wijziging een back-up, zodat een paar wijzigingen achter elkaar één bestand geven. */
    private fun scheduleBackup(delayMs: Long = BACKUP_DELAY_MS) {
        if (autoBackup == null) return
        backupJob?.cancel()
        backupJob = scope.launch {
            delay(delayMs)
            runBackup(force = false)
        }
    }

    /**
     * Automatische back-up aanzetten: [folder] = de map, [password] = het wachtwoord van de back-upbestanden. Beide
     * staan daarna versleuteld in het kluisbestand.
     */
    fun autoBackupEnable(folder: File, password: String) {
        val k = key ?: return
        if (password.length < AutoBackup.MIN_PASSWORD) return
        val settings = AutoBackup.Settings(folder.absolutePath, password)
        autoBackup = settings
        updateFile { it.withAutoBackup(k, settings) }
        _state.update { it.copy(autoBackup = BackupUi(enabled = true, folder = settings.folder, status = tr("Bezig met de eerste back-up…", "Making the first backup…"))) }
        scope.launch { runBackup(force = true) }
    }

    fun autoBackupDisable() {
        val k = key ?: return
        autoBackup = null
        backupJob?.cancel()
        updateFile { it.withAutoBackup(k, null) }
        prefs.put(PREF_BACKUP_SIG, null)
        prefs.put(PREF_BACKUP_AT, null)
        _state.update { it.copy(autoBackup = BackupUi(), message = tr("Automatische back-up staat uit; de bestanden blijven staan", "Automatic backup is off; the files stay where they are")) }
    }

    fun autoBackupNow() {
        scope.launch { runBackup(force = true) }
    }

    /** Schrijft het back-upbestand van vandaag als de kluis anders is dan bij de vorige back-up (of altijd bij [force]). */
    private suspend fun runBackup(force: Boolean, vault: Vault = _state.value.vault, settings: AutoBackup.Settings? = autoBackup) {
        if (settings == null) return
        if (backupRunning) {
            scheduleBackup(5_000)
            return
        }
        // Een lege kluis (bijvoorbeeld vlak voor het eerste synchroniseren) overschrijft geen back-up
        if (vault.entries.isEmpty()) {
            if (force && autoBackup === settings) {
                _state.update { it.copy(autoBackup = it.autoBackup.copy(status = tr("Er staan nog geen codes in de kluis", "There are no codes in the vault yet"), problem = false)) }
            }
            return
        }
        val signature = AutoBackup.signature(vault)
        if (!force && signature == prefs.string(PREF_BACKUP_SIG)) return
        backupRunning = true
        if (autoBackup === settings) _state.update { it.copy(autoBackup = it.autoBackup.copy(busy = true)) }
        try {
            val text = withContext(Dispatchers.Default) { Backup.export(vault, settings.password.toCharArray()) }
            withContext(Dispatchers.IO) {
                val folder = File(settings.folder)
                if (!folder.isDirectory && !folder.mkdirs()) throw IllegalStateException(tr("de map ${settings.folder} is niet bereikbaar", "the folder ${settings.folder} cannot be reached"))
                // Eerst naast het doel schrijven en dan wisselen, zodat er nooit een half bestand staat
                val target = File(folder, AutoBackup.fileName(java.time.LocalDate.now()))
                val tmp = File(folder, target.name + ".tmp")
                tmp.writeText(text)
                java.nio.file.Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                val names = folder.list()?.toList() ?: emptyList()
                AutoBackup.toDelete(names).forEach { runCatching { File(folder, it).delete() } }
            }
            val ids = vault.visible.map { it.id }.toSet()
            prefs.put(PREF_BACKUP_SIG, signature)
            prefs.put(PREF_BACKUP_AT, now().toString())
            prefs.put(PREF_BACKED_UP, ids.joinToString(","))
            if (autoBackup === settings) {
                _state.update {
                    it.copy(
                        backedUp = ids,
                        autoBackup = it.autoBackup.copy(busy = false, status = lastBackupText(), problem = false),
                        message = if (force) tr("Back-up gemaakt (${ids.size} codes)", "Backup made (${ids.size} codes)") else it.message
                    )
                }
            }
        } catch (e: Exception) {
            if (autoBackup === settings) {
                _state.update {
                    it.copy(
                        autoBackup = it.autoBackup.copy(
                            busy = false, problem = true,
                            status = tr("Automatische back-up mislukt: ${e.message ?: "de map is niet bereikbaar"}", "Automatic backup failed: ${e.message ?: "the folder cannot be reached"}")
                        )
                    )
                }
            }
        } finally {
            backupRunning = false
        }
    }

    // ---- Synchroniseren met de NAS ----

    private fun startSyncTimer() {
        syncTimer?.cancel()
        syncTimer = scope.launch {
            sync(manual = false)
            while (true) {
                delay(SYNC_EVERY_MS)
                sync(manual = false)
            }
        }
    }

    /**
     * Koppelen met de NAS. [code] leeg = eerste toestel: er wordt een nieuwe koppelcode gemaakt en op de NAS
     * vastgelegd. Anders de koppelcode van een toestel dat al gekoppeld is.
     */
    fun syncConnect(address: String, code: String) {
        val k = key ?: return
        if (_state.value.sync.busy) return
        val url = SyncSettings.normalizeUrl(address)
        val first = code.isBlank()
        when {
            url.isEmpty() -> {
                _state.update { it.copy(sync = it.sync.copy(status = tr("Vul het adres van de server in.", "Enter the address of the server."), problem = true)) }
                return
            }
            !first && !SyncKeys.isValid(code) -> {
                _state.update { it.copy(sync = it.sync.copy(status = tr("De koppelcode is 20 tekens (letters en cijfers 2–7).", "The pairing code is 20 characters (letters and digits 2–7)."), problem = true)) }
                return
            }
        }
        _state.update { it.copy(sync = it.sync.copy(busy = true, status = tr("Bezig met koppelen…", "Pairing…"), problem = false)) }
        scope.launch {
            try {
                val useCode = if (first) SyncKeys.newCode() else SyncKeys.format(code)
                withContext(Dispatchers.IO) {
                    val client = SyncClient(HttpTransport(url), SyncKeys.fromCode(useCode))
                    if (first) client.pair()
                    client.check()
                }
                if (key !== k) return@launch
                val settings = SyncSettings(url, SyncKeys.normalize(useCode))
                syncSettings = settings
                folderSync = null
                folderClient = null
                updateFile { it.withSyncSettings(k, settings).withFolderSync(k, null) }
                _state.update {
                    it.copy(sync = SyncUi(configured = true, url = url, code = settings.code, status = tr("Gekoppeld", "Paired")))
                }
                startSyncTimer()
            } catch (e: SyncException) {
                _state.update { it.copy(sync = it.sync.copy(busy = false, status = e.message ?: tr("Koppelen mislukt.", "Pairing failed."), problem = true)) }
            } catch (e: Exception) {
                _state.update { it.copy(sync = it.sync.copy(busy = false, status = tr("Koppelen mislukt: ${e.message}", "Pairing failed: ${e.message}"), problem = true)) }
            }
        }
    }

    /**
     * Synchroniseren via een map: alle toestellen delen één versleuteld bestand in [folder]. [password] is op elk
     * toestel hetzelfde. Staat het bestand er al, dan moet het wachtwoord erbij horen.
     */
    fun folderSyncConnect(folder: String, password: String) {
        val k = key ?: return
        if (_state.value.sync.busy) return
        if (password.length < FolderSync.MIN_PASSWORD) {
            _state.update { it.copy(sync = it.sync.copy(status = tr("Het wachtwoord is minstens ${FolderSync.MIN_PASSWORD} tekens.", "The password is at least ${FolderSync.MIN_PASSWORD} characters."), problem = true)) }
            return
        }
        _state.update { it.copy(sync = it.sync.copy(busy = true, status = tr("Bezig met instellen…", "Setting up…"), problem = false)) }
        scope.launch {
            try {
                val settings = FolderSync.Settings(folder, password)
                val client = FolderSync.Client(FileFolder(File(folder)), password)
                val local = _state.value.vault
                // Leest het bestand als het er al is (controle van het wachtwoord) of maakt het aan
                val result = withContext(Dispatchers.IO) { client.sync(local) }
                if (key !== k) return@launch
                syncSettings = null
                folderSync = settings
                folderClient = client
                updateFile { it.withSyncSettings(k, null).withFolderSync(k, settings) }
                takeRemote(k, result.vault)
                _state.update { it.copy(sync = SyncUi(configured = true, folder = folder, status = tr("Ingesteld", "Set up"))) }
                startSyncTimer()
            } catch (e: WrongCodeException) {
                _state.update {
                    it.copy(sync = it.sync.copy(busy = false, problem = true, status = tr("In deze map staat al een bestand van NVict Auth met een ander wachtwoord. Gebruik het wachtwoord van je andere toestel.", "This folder already holds a file of NVict Auth with a different password. Use the password of your other device.")))
                }
            } catch (e: Exception) {
                _state.update { it.copy(sync = it.sync.copy(busy = false, problem = true, status = tr("Instellen mislukt: ${e.message ?: "de map is niet bereikbaar"}", "Setting up failed: ${e.message ?: "the folder cannot be reached"}"))) }
            }
        }
    }

    fun syncDisconnect() {
        val k = key ?: return
        syncSettings = null
        folderSync = null
        folderClient = null
        syncTimer?.cancel()
        syncSoon?.cancel()
        updateFile { it.withSyncSettings(k, null).withFolderSync(k, null) }
        if (_state.value.wipeAfter > 0) setWipeAfter(0)
        _state.update { it.copy(sync = SyncUi(), message = tr("Synchronisatie staat uit op deze pc", "Sync is off on this PC")) }
    }

    fun syncNow() {
        scope.launch { sync(manual = true) }
    }

    /** Neemt over wat er van de server of uit de map kwam; wat intussen op deze pc gewijzigd is blijft staan. */
    private fun takeRemote(k: ByteArray, remote: Vault) {
        val current = _state.value.vault
        val merged = current.merge(remote)
        if (!merged.sameContent(current)) {
            _state.update { it.copy(vault = merged) }
            publishClients(merged)
            scheduleBackup()
            updateFile { it.write(k, merged) }
        }
    }

    /**
     * Eén ronde: ophalen, samenvoegen, terugsturen; via de eigen server of via de map. Een server die niet bereikbaar
     * is (niet thuis, geen VPN) is geen fout: de volgende ronde probeert het opnieuw.
     */
    private suspend fun sync(manual: Boolean) {
        val nas = syncSettings
        val folder = folderSync
        if (nas == null && folder == null) return
        val k = key ?: return
        if (syncRunning) {
            syncAgain = true
            return
        }
        syncRunning = true
        _state.update { it.copy(sync = it.sync.copy(busy = true)) }
        try {
            val local = _state.value.vault
            val client = folderClient
            val fetched: Pair<Vault, Long?> = withContext(Dispatchers.IO) {
                if (nas != null) {
                    val result = SyncClient(HttpTransport(nas.url), SyncKeys.fromCode(nas.code)).sync(local)
                    Pair(result.vault, result.clockOffsetMs)
                } else {
                    val result = (client ?: throw IllegalStateException(tr("de map is niet ingesteld", "the folder is not set up"))).sync(local)
                    Pair(result.vault, null)
                }
            }
            if (key === k && syncSettings === nas && folderSync === folder) {
                takeRemote(k, fetched.first)
                val time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                // Een klok die meer dan een halve minuut afwijkt geeft codes die geweigerd kunnen worden
                val offset = (fetched.second ?: 0L) / 1000
                _state.update {
                    it.copy(
                        clockOffset = if (kotlin.math.abs(offset) >= CLOCK_WARN_SECONDS) offset else 0,
                        sync = it.sync.copy(busy = false, status = tr("Gesynchroniseerd om $time", "Synced at $time"), problem = false),
                        message = if (manual) tr("Gesynchroniseerd", "Synced") else it.message
                    )
                }
            }
        } catch (e: SyncException) {
            val away = e.kind == SyncException.Kind.UNREACHABLE
            if (key === k) {
                _state.update {
                    it.copy(
                        sync = it.sync.copy(
                            busy = false,
                            status = if (away) tr("De server is nu niet bereikbaar (alleen thuis of via VPN)", "The server cannot be reached right now (only at home or through VPN)") else (e.message ?: tr("Synchroniseren mislukt", "Syncing failed")),
                            problem = !away
                        ),
                        message = if (manual) (e.message ?: tr("Synchroniseren mislukt", "Syncing failed")) else it.message
                    )
                }
            }
        } catch (e: WrongCodeException) {
            if (key === k) {
                val text = tr("Het wachtwoord hoort niet bij het bestand in de map. Zet het synchroniseren uit en stel het opnieuw in.", "The password does not belong to the file in the folder. Turn sync off and set it up again.")
                _state.update { it.copy(sync = it.sync.copy(busy = false, status = text, problem = true), message = if (manual) text else it.message) }
            }
        } catch (e: Exception) {
            if (key === k) {
                val text = if (folder != null) tr("De map is nu niet bereikbaar: ${e.message}", "The folder cannot be reached right now: ${e.message}") else tr("Synchroniseren mislukt: ${e.message}", "Syncing failed: ${e.message}")
                _state.update { it.copy(sync = it.sync.copy(busy = false, status = text, problem = true), message = if (manual) text else it.message) }
            }
        } finally {
            syncRunning = false
            if (key !== k) _state.update { it.copy(sync = it.sync.copy(busy = false)) }
        }
        if (syncAgain) {
            syncAgain = false
            sync(manual = false)
        }
    }

    // ---- Instellingen ----

    fun setLook(look: Appearance) {
        prefs.put(PREF_LOOK_THEME, look.theme)
        prefs.put(PREF_LOOK_ACCENT, look.accent)
        prefs.put(PREF_LOOK_TEXT, look.textSize)
        _state.update { it.copy(look = look) }
    }

    fun setLockMinutes(minutes: Int) {
        prefs.put(PREF_LOCK_MINUTES, minutes)
        _state.update { it.copy(lockMinutes = minutes) }
    }

    fun setLockOnMinimize(on: Boolean) {
        prefs.put(PREF_LOCK_MINIMIZE, on)
        _state.update { it.copy(lockOnMinimize = on) }
    }

    // ---- Nieuwe versie (alleen de versie van www.nvict.nl) ----

    private var latestVersion: nl.nvict.auth.core.VersionCheck.Latest? = null

    fun setCheckUpdates(on: Boolean) {
        prefs.put(PREF_CHECK_UPDATES, on)
        _state.update { it.copy(checkUpdates = on) }
    }

    /**
     * Zoekt op www.nvict.nl naar een nieuwere versie. Vanzelf hooguit eens per 20 uur en alleen als het aan staat;
     * [manual] = de gebruiker vroeg erom en krijgt altijd antwoord. Er wordt niets over de gebruiker meegestuurd.
     */
    fun checkUpdates(manual: Boolean) {
        if (Updates.packaged) return
        val current = AppDir.version
        if (!current.first().isDigit()) return
        if (_state.value.update.busy) return
        if (!manual) {
            if (!_state.value.checkUpdates) return
            val last = prefs.string(PREF_UPDATE_CHECKED)?.toLongOrNull() ?: 0L
            if (System.currentTimeMillis() - last in 0 until UPDATE_EVERY_MS) return
        }
        _state.update { it.copy(update = it.update.copy(busy = true, status = if (manual) tr("Bezig met zoeken…", "Searching…") else it.update.status, problem = false)) }
        scope.launch {
            try {
                val latest = withContext(Dispatchers.IO) { Updates.latest() }
                prefs.put(PREF_UPDATE_CHECKED, System.currentTimeMillis().toString())
                if (latest != null && nl.nvict.auth.core.VersionCheck.newer(latest.version, current)) {
                    latestVersion = latest
                    _state.update { it.copy(update = UpdateUi(version = latest.version, status = tr("Versie ${latest.version} is beschikbaar", "Version ${latest.version} is available"))) }
                } else {
                    latestVersion = null
                    _state.update { it.copy(update = UpdateUi(status = if (manual) tr("Je gebruikt de nieuwste versie ($current)", "You are using the latest version ($current)") else "")) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(update = it.update.copy(busy = false, status = if (manual) tr("www.nvict.nl is niet bereikbaar", "www.nvict.nl cannot be reached") else it.update.status, problem = manual)) }
            }
        }
    }

    /** Haalt de nieuwe versie op, controleert de controlesom en start de installer; [onStarted] sluit daarna het programma. */
    fun installUpdate(onStarted: () -> Unit) {
        val latest = latestVersion ?: return
        if (_state.value.update.busy) return
        _state.update { it.copy(update = it.update.copy(busy = true, status = tr("Versie ${latest.version} ophalen…", "Downloading version ${latest.version}…"), problem = false)) }
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { Updates.download(latest) }
                withContext(Dispatchers.IO) { Updates.install(file) }
                onStarted()
            } catch (e: Exception) {
                _state.update { it.copy(update = it.update.copy(busy = false, status = tr("Bijwerken mislukt: ${e.message}", "Updating failed: ${e.message}"), problem = true)) }
            }
        }
    }

    fun setHideFromCapture(on: Boolean) {
        prefs.put(PREF_HIDE_CAPTURE, on)
        _state.update { it.copy(hideFromCapture = on) }
    }

    fun setWipeAfter(count: Int) {
        prefs.put(PREF_WIPE_AFTER, count)
        _state.update { it.copy(wipeAfter = count) }
    }

    /** "Later": de vraag om een sterkere code komt bij het volgende openen terug. */
    fun dismissWeakCode() {
        _state.update { it.copy(weakCode = false) }
    }

    fun setClipSeconds(seconds: Int) {
        prefs.put(PREF_CLIP_SECONDS, seconds)
        _state.update { it.copy(clipSeconds = seconds) }
    }

    companion object {
        private const val PREF_LOCK_MINUTES = "lock_minutes"
        private const val PREF_LOCK_MINIMIZE = "lock_minimize"
        private const val PREF_HIDE_CAPTURE = "hide_capture"
        private const val PREF_CHECK_UPDATES = "check_updates"
        private const val PREF_UPDATE_CHECKED = "update_checked"
        private const val UPDATE_EVERY_MS = 20L * 60 * 60 * 1000
        private const val PREF_CLIP_SECONDS = "clip_seconds"
        /** true zodra vaststaat dat de code van de kluis aan [CodeRule] voldoet. */
        private const val PREF_CODE_CHECKED = "code_checked"
        private const val MAX_IMPORT_BYTES = 20L * 1024 * 1024
        private const val SYNC_EVERY_MS = 120_000L
        private const val PREF_SORT_CUSTOM = "sort_custom"
        private const val PREF_BACKED_UP = "backed_up_ids"
        private const val PREF_LOOK_THEME = "look_theme"
        private const val PREF_LOOK_ACCENT = "look_accent"
        private const val PREF_LOOK_TEXT = "look_text"
        private const val PREF_BACKUP_SIG = "auto_backup_signature"
        private const val PREF_BACKUP_AT = "auto_backup_at"
        private const val BACKUP_DELAY_MS = 10_000L
        private const val PREF_WIPE_AFTER = "wipe_after"
        private const val PREF_FAILED_CODES = "failed_codes"
        private const val CLOCK_WARN_SECONDS = 30
        const val WIPE_AFTER_CODES = 10
    }
}
