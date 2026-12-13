package nl.nvict.auth.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Eén 2FA-code. [secret] is de sleutel in Base32. [icon]: leeg = beginletter, "e:<symbool>" = gekozen symbool,
 * "i:<base64>" = eigen afbeelding. [updatedAt] en [deleted] zijn er voor het samenvoegen tussen toestellen:
 * per code wint de laatste wijziging, en een verwijderde code blijft als lege regel bestaan zodat hij op een
 * ander toestel niet terugkomt.
 */
data class Entry(
    val id: String = UUID.randomUUID().toString(),
    val issuer: String = "",
    val account: String = "",
    val secret: String = "",
    val algorithm: Algorithm = Algorithm.SHA1,
    val digits: Int = 6,
    val period: Int = 30,
    val groupId: String = "",
    val icon: String = "",
    /** Vastgezet: staat bovenaan. */
    val favorite: Boolean = false,
    /** Plek in de eigen volgorde (0 = nog niet ingedeeld). */
    val sort: Long = 0,
    /** Vrije notitie, bijvoorbeeld de herstelcodes van de dienst. */
    val note: String = "",
    /** Tijdstip waarop de code in de prullenbak is gezet (0 = niet in de prullenbak). */
    val trashedAt: Long = 0,
    /** Klant bij wie deze code hoort: Klant-id uit IDP lite (debiteur- of crediteurnummer); leeg = geen klant. */
    val clientId: String = "",
    /** Naam van die klant zoals IDP lite hem gaf, om te tonen en op te zoeken. */
    val clientName: String = "",
    val updatedAt: Long = 0,
    val deleted: Boolean = false
) {
    /** Naam in de lijst: de dienst, anders het account. */
    val title: String get() = issuer.ifBlank { account }.ifBlank { tr("Naamloos", "Untitled") }

    fun codeAt(timeMillis: Long): String =
        try {
            Totp.code(Base32.decode(secret), timeMillis, period, digits, algorithm)
        } catch (e: Exception) {
            "-".repeat(digits.coerceIn(1, 9))
        }

    /** Zelfde code als [other] (zelfde sleutel en instellingen), los van naam, groep en logo. */
    fun sameCode(other: Entry): Boolean =
        Base32.normalize(secret) == Base32.normalize(other.secret) && algorithm == other.algorithm &&
            digits == other.digits && period == other.period
}

data class Group(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val sort: Long = 0,
    /** Kleur van de groep als ARGB (0 = geen). */
    val color: Long = 0,
    val updatedAt: Long = 0,
    val deleted: Boolean = false
)

data class Vault(val entries: List<Entry> = emptyList(), val groups: List<Group> = emptyList()) {

    /** Codes die getoond worden (niet verwijderd, niet in de prullenbak), op naam. */
    val visible: List<Entry>
        get() = entries.filter { !it.deleted && it.trashedAt == 0L }.sortedWith(BY_NAME)

    /** Prullenbak, laatst weggegooid bovenaan. */
    val trashed: List<Entry>
        get() = entries.filter { !it.deleted && it.trashedAt != 0L }.sortedByDescending { it.trashedAt }

    /** Volgorde in de lijst: vastgezette codes eerst, daarna op naam of ([custom]) in de eigen volgorde. */
    fun ordered(list: List<Entry>, custom: Boolean): List<Entry> =
        list.sortedWith(compareByDescending<Entry> { it.favorite }.then(if (custom) BY_SORT else BY_NAME))

    /** Naar de prullenbak; blijft [TRASH_DAYS] dagen terug te halen. */
    fun trash(ids: Set<String>, now: Long): Vault = copy(entries = entries.map {
        if (it.id in ids && !it.deleted && it.trashedAt == 0L) it.copy(trashedAt = now, updatedAt = now) else it
    })

    fun restore(ids: Set<String>, now: Long): Vault = copy(entries = entries.map {
        if (it.id in ids && !it.deleted && it.trashedAt != 0L) it.copy(trashedAt = 0, updatedAt = now) else it
    })

    /** Wat langer dan [TRASH_DAYS] dagen in de prullenbak zit gaat definitief weg. */
    fun purge(now: Long): Vault {
        val old = trashed.filter { now - it.trashedAt >= TRASH_DAYS * DAY_MS }.map { it.id }
        return old.fold(this) { v, id -> v.delete(id, now) }
    }

    /** Dagen tot een code uit de prullenbak definitief verdwijnt (minstens 0). */
    fun daysLeft(entry: Entry, now: Long): Int =
        (TRASH_DAYS - (now - entry.trashedAt) / DAY_MS).toInt().coerceIn(0, TRASH_DAYS)

    fun setFavorite(ids: Set<String>, favorite: Boolean, now: Long): Vault = copy(entries = entries.map {
        if (it.id in ids && !it.deleted && it.favorite != favorite) it.copy(favorite = favorite, updatedAt = now) else it
    })

    fun moveToGroup(ids: Set<String>, groupId: String, now: Long): Vault = copy(entries = entries.map {
        if (it.id in ids && !it.deleted && it.groupId != groupId) it.copy(groupId = groupId, updatedAt = now) else it
    })

    /**
     * Eigen volgorde: [ids] is de nieuwe volgorde van een deel van de codes (een tabblad). Die codes wisselen
     * onderling van plek; de rest blijft staan waar hij stond. De eerste keer krijgt elke code een plek op
     * basis van de volgorde op naam.
     */
    fun reorder(ids: List<String>, now: Long): Vault {
        val rank = visible.sortedWith(BY_SORT).mapIndexed { i, e -> e.id to (i + 1).toLong() }.toMap()
        val known = ids.filter { it in rank }
        val slots = known.map { rank.getValue(it) }.sorted()
        val moved = known.mapIndexed { i, id -> id to slots[i] }.toMap()
        return copy(entries = entries.map { e ->
            val target = moved[e.id] ?: rank[e.id]
            if (target != null && target != e.sort) e.copy(sort = target, updatedAt = now) else e
        })
    }

    val visibleGroups: List<Group>
        get() = groups.filter { !it.deleted }.sortedWith(compareBy({ it.sort }, { it.name.lowercase() }))

    fun group(id: String): Group? = groups.firstOrNull { it.id == id && !it.deleted }

    /** Codes zonder (bestaande) groep. */
    val ungrouped: List<Entry> get() = visible.filter { group(it.groupId) == null }

    fun inGroup(groupId: String): List<Entry> = visible.filter { it.groupId == groupId }

    /** Codes van één klant (op Klant-id, hoofdletters maken niet uit). */
    fun forClient(clientId: String): List<Entry> {
        val id = clientId.trim()
        return if (id.isEmpty()) emptyList() else visible.filter { it.clientId.equals(id, ignoreCase = true) }
    }

    /** Klant-id's waar minstens één code bij hoort (niet in de prullenbak); voor de knop in IDP lite. */
    val clientIds: Set<String>
        get() = visible.map { it.clientId.trim() }.filter { it.isNotEmpty() }.toSet()

    fun setClient(ids: Set<String>, clientId: String, clientName: String, now: Long): Vault = copy(entries = entries.map {
        if (it.id in ids && !it.deleted && (it.clientId != clientId.trim() || it.clientName != clientName.trim())) {
            it.copy(clientId = clientId.trim(), clientName = clientName.trim(), updatedAt = now)
        } else it
    })

    fun search(query: String, within: List<Entry> = visible): List<Entry> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return within
        return within.filter { e ->
            val text = (e.issuer + " " + e.account + " " + (group(e.groupId)?.name ?: "") + " " + e.clientName + " " + e.clientId).lowercase()
            words.all { it in text }
        }
    }

    fun save(entry: Entry, now: Long): Vault {
        val stamped = entry.copy(secret = Base32.normalize(entry.secret), updatedAt = now, deleted = false)
        return if (entries.any { it.id == entry.id }) copy(entries = entries.map { if (it.id == entry.id) stamped else it })
        else copy(entries = entries + stamped)
    }

    /** Definitief verwijderen; laat een lege regel achter (zonder sleutel), zie [Entry]. */
    fun delete(entryId: String, now: Long): Vault = copy(entries = entries.map {
        if (it.id == entryId) Entry(id = it.id, updatedAt = now, deleted = true) else it
    })

    fun saveGroup(group: Group, now: Long): Vault {
        val stamped = group.copy(name = group.name.trim(), updatedAt = now, deleted = false)
        return if (groups.any { it.id == group.id }) copy(groups = groups.map { if (it.id == group.id) stamped else it })
        else copy(groups = groups + stamped.copy(sort = (visibleGroups.maxOfOrNull { it.sort } ?: 0L) + 1))
    }

    /** Groep weg; de codes erin blijven bestaan, zonder groep. */
    fun deleteGroup(groupId: String, now: Long): Vault = copy(
        groups = groups.map { if (it.id == groupId) Group(id = it.id, updatedAt = now, deleted = true) else it },
        entries = entries.map { if (it.groupId == groupId && !it.deleted) it.copy(groupId = "", updatedAt = now) else it }
    )

    /** Groep één plek naar voren ([up]) of naar achteren. */
    fun moveGroup(groupId: String, up: Boolean, now: Long): Vault {
        val order = visibleGroups.toMutableList()
        val from = order.indexOfFirst { it.id == groupId }
        val to = if (up) from - 1 else from + 1
        if (from < 0 || to < 0 || to >= order.size) return this
        val moved = order.removeAt(from)
        order.add(to, moved)
        val sorts = order.mapIndexed { i, g -> g.id to (i + 1).toLong() }.toMap()
        return copy(groups = groups.map { g ->
            val s = sorts[g.id]
            if (s != null && s != g.sort) g.copy(sort = s, updatedAt = now) else g
        })
    }

    /**
     * Voegt [new] toe en slaat codes over die er al zijn (zelfde sleutel én zelfde naam en account).
     * Geeft de nieuwe kluis en het aantal toegevoegde codes.
     */
    fun addAll(new: List<Entry>, now: Long): Pair<Vault, Int> {
        var vault = this
        var added = 0
        for (e in new) {
            val exists = vault.visible.any {
                it.sameCode(e) && it.issuer.equals(e.issuer, true) && it.account.equals(e.account, true)
            }
            if (exists || !Base32.isValid(e.secret)) continue
            vault = vault.save(e.copy(id = UUID.randomUUID().toString()), now)
            added++
        }
        return vault to added
    }

    /** Zelfde inhoud, los van de volgorde waarin codes en groepen in het bestand staan. */
    fun sameContent(other: Vault): Boolean =
        entries.associateBy { it.id } == other.entries.associateBy { it.id } &&
            groups.associateBy { it.id } == other.groups.associateBy { it.id }

    /**
     * Samenvoegen met een andere kopie (back-up terugzetten, later: een ander toestel): per code en per groep
     * wint de laatste wijziging; wat maar aan één kant bestaat komt erbij.
     */
    fun merge(other: Vault): Vault {
        val entryIds = (entries.map { it.id } + other.entries.map { it.id }).distinct()
        val mine = entries.associateBy { it.id }
        val theirs = other.entries.associateBy { it.id }
        val groupIds = (groups.map { it.id } + other.groups.map { it.id }).distinct()
        val myGroups = groups.associateBy { it.id }
        val theirGroups = other.groups.associateBy { it.id }
        return Vault(
            entries = entryIds.map { id ->
                val a = mine[id]
                val b = theirs[id]
                if (a == null) b!! else if (b == null) a else if (b.updatedAt > a.updatedAt) b else a
            },
            groups = groupIds.map { id ->
                val a = myGroups[id]
                val b = theirGroups[id]
                if (a == null) b!! else if (b == null) a else if (b.updatedAt > a.updatedAt) b else a
            }
        )
    }
}

private val BY_NAME: Comparator<Entry> = compareBy({ it.title.lowercase() }, { it.account.lowercase() })
private val BY_SORT: Comparator<Entry> = compareBy<Entry> { if (it.sort == 0L) Long.MAX_VALUE else it.sort }.then(BY_NAME)

/** Dagen dat een code in de prullenbak blijft. */
const val TRASH_DAYS = 30
private const val DAY_MS = 24L * 60 * 60 * 1000

/** De kluis als JSON (alleen binnen de versleutelde bestanden). */
object VaultJson {
    /**
     * 2 = met favoriet, eigen volgorde, notitie, prullenbak en groepskleur; 3 = met klant (Klant-id en naam uit IDP lite).
     * Oudere versies blijven leesbaar; een oudere app weigert een nieuwere kluis, omdat hij de nieuwe velden zou weggooien.
     */
    const val VERSION = 3
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(vault: Vault): String = buildJsonObject {
        put("version", VERSION)
        put("entries", buildJsonArray {
            vault.entries.forEach { e ->
                add(buildJsonObject {
                    put("id", e.id)
                    put("issuer", e.issuer)
                    put("account", e.account)
                    put("secret", e.secret)
                    put("algorithm", e.algorithm.name)
                    put("digits", e.digits)
                    put("period", e.period)
                    put("group", e.groupId)
                    put("icon", e.icon)
                    put("fav", e.favorite)
                    put("sort", e.sort)
                    put("note", e.note)
                    put("trashed", e.trashedAt)
                    put("client", e.clientId)
                    put("clientName", e.clientName)
                    put("updated", e.updatedAt)
                    put("deleted", e.deleted)
                })
            }
        })
        put("groups", buildJsonArray {
            vault.groups.forEach { g ->
                add(buildJsonObject {
                    put("id", g.id)
                    put("name", g.name)
                    put("sort", g.sort)
                    put("color", g.color)
                    put("updated", g.updatedAt)
                    put("deleted", g.deleted)
                })
            }
        })
    }.toString()

    fun decode(text: String): Vault {
        val root = json.parseToJsonElement(text) as? JsonObject ?: throw VaultException(tr("Onleesbare kluis", "Unreadable vault"))
        val version = root.int("version", 1)
        if (version > VERSION) throw VaultException(tr("Deze kluis is van een nieuwere versie van NVict Auth; werk de app bij.", "This vault is from a newer version of NVict Auth; update the app."))
        return Vault(
            entries = root.list("entries").map { e ->
                Entry(
                    id = e.str("id").ifBlank { UUID.randomUUID().toString() },
                    issuer = e.str("issuer"),
                    account = e.str("account"),
                    secret = e.str("secret"),
                    algorithm = Algorithm.of(e.str("algorithm")),
                    digits = e.int("digits", 6),
                    period = e.int("period", 30),
                    groupId = e.str("group"),
                    icon = e.str("icon"),
                    favorite = e.bool("fav"),
                    sort = e.long("sort"),
                    note = e.str("note"),
                    trashedAt = e.long("trashed"),
                    clientId = e.str("client"),
                    clientName = e.str("clientName"),
                    updatedAt = e.long("updated"),
                    deleted = e.bool("deleted")
                )
            },
            groups = root.list("groups").map { g ->
                Group(
                    id = g.str("id").ifBlank { UUID.randomUUID().toString() },
                    name = g.str("name"),
                    sort = g.long("sort"),
                    color = g.long("color"),
                    updatedAt = g.long("updated"),
                    deleted = g.bool("deleted")
                )
            }
        )
    }

    internal fun parse(text: String): JsonObject? =
        try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (e: Exception) {
            null
        }
}

class VaultException(message: String) : Exception(message)

internal fun JsonObject.prim(key: String): JsonPrimitive? = (this[key] as? JsonPrimitive)?.takeIf { it.content != "null" || it.isString }
internal fun JsonObject.str(key: String): String = prim(key)?.content ?: ""
internal fun JsonObject.int(key: String, default: Int = 0): Int = prim(key)?.content?.toIntOrNull() ?: default
internal fun JsonObject.long(key: String, default: Long = 0): Long = prim(key)?.content?.toLongOrNull() ?: default
internal fun JsonObject.bool(key: String): Boolean = prim(key)?.content == "true"
internal fun JsonObject.list(key: String): List<JsonObject> =
    (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
