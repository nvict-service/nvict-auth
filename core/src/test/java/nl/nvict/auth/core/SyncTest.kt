package nl.nvict.auth.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.security.MessageDigest

class SyncTest {

    /** Nagebootste NAS met dezelfde regels als `nas/server.py` (handtekening, versies, conflict). */
    private class FakeNas : SyncTransport {
        var authKey: String? = null
        var rev = 0L
        var data: String? = null
        var down = false
        var puts = 0
        var now = 1_800_000_000L
        /** Loopt vlak voor een PUT: om een ander toestel ertussen te laten komen. */
        var beforePut: (() -> Unit)? = null

        override fun request(method: String, path: String, body: ByteArray?, headers: Map<String, String>): SyncResponse {
            if (down) throw SyncException(SyncException.Kind.UNREACHABLE, "weg")
            if (method == "POST" && path == "/setup") {
                val key = VaultJson.parse(String(body!!))!!.str("authKey")
                return when (authKey) {
                    null -> { authKey = key; SyncResponse(200, "{\"ok\":true}") }
                    key -> SyncResponse(200, "{\"ok\":true}")
                    else -> SyncResponse(409, "{\"error\":\"already_paired\"}")
                }
            }
            val key = authKey ?: return SyncResponse(409, "{\"error\":\"not_paired\"}")
            val time = headers["X-NVA-Time"] ?: ""
            val hash = MessageDigest.getInstance("SHA-256").digest(body ?: ByteArray(0)).joinToString("") { "%02x".format(it) }
            val keyBytes = key.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val good = SyncKeys.hmac(keyBytes, listOf(method, path, time, hash).joinToString("\n")).joinToString("") { "%02x".format(it) }
            if (good != headers["X-NVA-Sign"]) return SyncResponse(401, "{\"error\":\"bad_signature\"}")
            if (kotlin.math.abs(time.toLong() - now) > 300) return SyncResponse(401, "{\"error\":\"clock\"}")
            return when ("$method $path") {
                "GET /status" -> SyncResponse(200, "{\"rev\":$rev}")
                "GET /vault" -> if (data == null) SyncResponse(404, "{\"error\":\"empty\"}") else SyncResponse(200, "{\"rev\":$rev,\"data\":\"$data\"}")
                "PUT /vault" -> {
                    beforePut?.also { beforePut = null }?.invoke()
                    val o = VaultJson.parse(String(body!!))!!
                    if (o.long("base") != rev) SyncResponse(409, "{\"error\":\"conflict\",\"rev\":$rev}")
                    else {
                        rev++
                        puts++
                        data = o.str("data")
                        SyncResponse(200, "{\"rev\":$rev}")
                    }
                }
                else -> SyncResponse(404, "{}")
            }
        }
    }

    private val code = "ABCDE-FGHIJ-KLMNO-PQRST"

    private fun client(nas: FakeNas, c: String = code) = SyncClient(nas, SyncKeys.fromCode(c)) { nas.now * 1000 }

    private fun entry(id: String, name: String) = Entry(id = id, issuer = name, secret = "JBSWY3DPEHPK3PXP")

    @Test
    fun codes() {
        val c = SyncKeys.newCode()
        assertEquals(23, c.length)
        assertTrue(SyncKeys.isValid(c))
        assertTrue(SyncKeys.isValid(c.lowercase().replace("-", " ")))
        assertFalse(SyncKeys.isValid("ABCDE-FGHIJ"))
        assertFalse(SyncKeys.isValid("ABCDE-FGHIJ-KLMNO-PQRS1"))
        assertNotEquals(c, SyncKeys.newCode())
        assertEquals("ABCDE-FGHIJ-KLMNO-PQRST", SyncKeys.format("abcdefghij klmno pqrst"))
        val a = SyncKeys.fromCode(code)
        val b = SyncKeys.fromCode("abcde fghij klmno pqrst")
        assertTrue(a.auth.contentEquals(b.auth) && a.enc.contentEquals(b.enc))
        assertFalse(a.auth.contentEquals(a.enc))
        assertEquals(64, a.authHex.length)
    }

    @Test
    fun urls() {
        assertEquals("http://192.168.1.50:8477", SyncSettings.normalizeUrl(" 192.168.1.50 "))
        assertEquals("http://192.168.1.50:9000", SyncSettings.normalizeUrl("192.168.1.50:9000/"))
        assertEquals("https://nas.local:8477", SyncSettings.normalizeUrl("https://nas.local"))
        assertEquals("http://[fd00::1]:8477", SyncSettings.normalizeUrl("http://[fd00::1]"))
        assertEquals("http://[fd00::1]:1234", SyncSettings.normalizeUrl("[fd00::1]:1234"))
        assertEquals("", SyncSettings.normalizeUrl("  "))
    }

    @Test
    fun onlyLocalAddresses() {
        for (ok in listOf("127.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.1", "192.168.1.50", "169.254.1.1", "100.64.0.1", "100.127.255.254", "fd00::1", "::1")) {
            assertTrue(ok, LocalAddress.isLocal(InetAddress.getByName(ok)))
        }
        for (no in listOf("8.8.8.8", "172.32.0.1", "100.128.0.1", "100.63.0.1", "193.168.1.1", "2001:4860:4860::8888")) {
            assertFalse(no, LocalAddress.isLocal(InetAddress.getByName(no)))
        }
        LocalAddress.require("192.168.1.50")
        try {
            HttpTransport("http://8.8.8.8:8477").request("GET", "/health", null, emptyMap())
            fail()
        } catch (e: SyncException) {
            assertEquals(SyncException.Kind.NOT_LOCAL, e.kind)
        }
    }

    @Test
    fun twoDevices() {
        val nas = FakeNas()
        var phone = Vault().save(entry("a", "Alfa"), 10).saveGroup(Group(id = "g", name = "Werk"), 10)

        try {
            client(nas).check()
            fail()
        } catch (e: SyncException) {
            assertEquals(SyncException.Kind.NOT_PAIRED, e.kind)
        }
        client(nas).pair()
        client(nas).pair() // nog een keer met dezelfde code mag
        assertEquals(0, client(nas).check())

        val first = client(nas).sync(phone)
        assertTrue(first.pushed)
        assertFalse(first.pulled)
        assertEquals(1, first.rev)
        // De NAS heeft alleen versleutelde inhoud
        assertFalse(nas.data!!.contains("Alfa"))
        assertFalse(String(java.util.Base64.getDecoder().decode(nas.data), Charsets.ISO_8859_1).contains("JBSWY3DPEHPK3PXP"))

        // Tweede toestel (leeg) haalt alles op en hoeft niets te sturen
        val pc = client(nas).sync(Vault())
        assertTrue(pc.pulled)
        assertFalse(pc.pushed)
        assertTrue(pc.vault.sameContent(phone))
        assertEquals(1, nas.puts)

        // Niets gewijzigd: geen nieuwe versie
        val idle = client(nas).sync(phone)
        assertFalse(idle.pushed || idle.pulled)
        assertEquals(1, nas.rev)

        // Beide wijzigen iets anders; daarna hebben ze allebei alles
        phone = phone.save(entry("b", "Bravo"), 20)
        val pcVault = pc.vault.save(pc.vault.entries.first { it.id == "a" }.copy(issuer = "Alfa pc"), 30).delete("zzz", 30)
        val afterPc = client(nas).sync(pcVault)
        val afterPhone = client(nas).sync(phone)
        assertTrue(afterPhone.pulled && afterPhone.pushed)
        val pcAgain = client(nas).sync(afterPc.vault)
        assertTrue(pcAgain.pulled)
        assertFalse(pcAgain.pushed)
        assertTrue(pcAgain.vault.sameContent(afterPhone.vault))
        assertEquals(listOf("Alfa pc", "Bravo"), pcAgain.vault.visible.map { it.issuer })

        // Verwijderen op de telefoon komt op de pc aan
        val deleted = client(nas).sync(afterPhone.vault.delete("b", 40))
        assertEquals(listOf("Alfa pc"), client(nas).sync(pcAgain.vault).vault.visible.map { it.issuer })
        assertTrue(deleted.pushed)
    }

    @Test
    fun conflictIsMergedAndRetried() {
        val nas = FakeNas()
        client(nas).pair()
        client(nas).sync(Vault().save(entry("a", "Alfa"), 10))
        // Terwijl de telefoon bezig is, stuurt de pc een wijziging
        nas.beforePut = {
            val other = client(nas).sync(Vault().save(entry("c", "Charlie"), 15))
            assertTrue(other.pushed)
        }
        val result = client(nas).sync(Vault().save(entry("a", "Alfa"), 10).save(entry("b", "Bravo"), 20))
        assertEquals(listOf("Alfa", "Bravo", "Charlie"), result.vault.visible.map { it.issuer })
        assertTrue(result.pushed && result.pulled)
        assertEquals(3, nas.rev)
    }

    @Test
    fun errors() {
        val nas = FakeNas()
        client(nas).pair()
        client(nas).sync(Vault().save(entry("a", "Alfa"), 10))

        try {
            client(nas, "ZZZZZ-ZZZZZ-ZZZZZ-ZZZZZ").pair()
            fail()
        } catch (e: SyncException) {
            assertEquals(SyncException.Kind.ALREADY_PAIRED, e.kind)
        }
        try {
            client(nas, "ZZZZZ-ZZZZZ-ZZZZZ-ZZZZZ").sync(Vault())
            fail()
        } catch (e: SyncException) {
            assertEquals(SyncException.Kind.WRONG_CODE, e.kind)
        }
        try {
            SyncClient(nas, SyncKeys.fromCode(code)) { (nas.now + 3600) * 1000 }.check()
            fail()
        } catch (e: SyncException) {
            assertEquals(SyncException.Kind.CLOCK, e.kind)
        }
        nas.down = true
        try {
            client(nas).sync(Vault())
            fail()
        } catch (e: SyncException) {
            assertEquals(SyncException.Kind.UNREACHABLE, e.kind)
        }
    }

    @Test
    fun settingsInVaultFile() {
        val (file, key) = VaultFile.create("123456".toCharArray(), Vault(), 1000)
        assertNull(file.syncSettings(key))
        val saved = VaultFile.fromJson(file.withSyncSettings(key, SyncSettings("http://192.168.1.50:8477", "abcde-fghij-klmno-pqrst")).toJson())
        assertFalse(saved.toJson().contains("ABCDEFGHIJ"))
        assertFalse(saved.toJson().contains("192.168.1.50"))
        assertEquals(SyncSettings("http://192.168.1.50:8477", "ABCDEFGHIJKLMNOPQRST"), saved.syncSettings(key))
        // Inhoud en code wijzigen laat de instellingen staan
        val changed = saved.write(key, Vault().save(Entry(id = "a", issuer = "A", secret = "JBSWY3DPEHPK3PXP"), 5)).withCode(key, "654321".toCharArray(), 1000)
        assertEquals("http://192.168.1.50:8477", VaultFile.fromJson(changed.toJson()).syncSettings(key)?.url)
        assertNull(VaultFile.fromJson(saved.withSyncSettings(key, null).toJson()).syncSettings(key))
        assertNull(saved.syncSettings(VaultCrypto.newKey()))
    }

    /** Tegen de echte server uit `nas/` (alleen als NVA_SYNC_TEST_URL gezet is, bijvoorbeeld http://127.0.0.1:8477). */
    @Test
    fun realServer() {
        val url = System.getenv("NVA_SYNC_TEST_URL") ?: return
        val c = SyncKeys.newCode()
        val http = HttpTransport(url)
        val a = SyncClient(http, SyncKeys.fromCode(c))
        a.pair()
        assertEquals(0, a.check())
        val first = a.sync(Vault().save(entry("a", "Alfa"), 10))
        assertTrue(first.pushed)
        val b = SyncClient(HttpTransport(url), SyncKeys.fromCode(c)).sync(Vault().save(entry("b", "Bravo"), 20))
        assertTrue(b.pulled && b.pushed)
        assertEquals(listOf("Alfa", "Bravo"), a.sync(first.vault).vault.visible.map { it.issuer })
        assertEquals(2, a.check())
        try {
            SyncClient(http, SyncKeys.fromCode(SyncKeys.newCode())).check()
            fail()
        } catch (e: SyncException) {
            assertEquals(SyncException.Kind.WRONG_CODE, e.kind)
        }
        try {
            SyncClient(http, SyncKeys.fromCode(SyncKeys.newCode())).pair()
            fail()
        } catch (e: SyncException) {
            assertEquals(SyncException.Kind.ALREADY_PAIRED, e.kind)
        }
        try {
            SyncClient(http, SyncKeys.fromCode(c)) { System.currentTimeMillis() + 3_600_000 }.check()
            fail()
        } catch (e: SyncException) {
            assertEquals(SyncException.Kind.CLOCK, e.kind)
        }
    }
}

class VaultFeaturesTest {
    private fun e(id: String, name: String, group: String = "") = Entry(id = id, issuer = name, secret = "JBSWY3DPEHPK3PXP", groupId = group)
    private val day = 24L * 60 * 60 * 1000

    private fun base(): Vault {
        var v = Vault()
        v = v.saveGroup(Group(id = "g", name = "Werk", color = 0xFF00D4F8), 1)
        listOf(e("d", "Delta", "g"), e("a", "Alfa"), e("c", "Charlie", "g"), e("b", "Bravo")).forEach { v = v.save(it, 1) }
        return v
    }

    @Test
    fun favoritesFirst() {
        val v = base().setFavorite(setOf("c"), true, 5)
        assertEquals(listOf("Charlie", "Alfa", "Bravo", "Delta"), v.ordered(v.visible, false).map { it.issuer })
        assertEquals(5, v.entries.first { it.id == "c" }.updatedAt)
        assertEquals(1, v.entries.first { it.id == "a" }.updatedAt)
        assertEquals(listOf("Alfa", "Bravo", "Charlie", "Delta"), v.setFavorite(setOf("c"), false, 6).let { it.ordered(it.visible, false) }.map { it.issuer })
    }

    @Test
    fun trashRestoreAndPurge() {
        val v = base().trash(setOf("a", "b"), 10 * day)
        assertEquals(listOf("Charlie", "Delta"), v.visible.map { it.issuer })
        assertEquals(setOf("a", "b"), v.trashed.map { it.id }.toSet())
        assertEquals("JBSWY3DPEHPK3PXP", v.trashed.first().secret)
        assertEquals(30, v.daysLeft(v.trashed.first(), 10 * day))
        assertEquals(1, v.daysLeft(v.trashed.first(), 39 * day + 5))
        val restored = v.restore(setOf("a"), 12 * day)
        assertEquals(listOf("Alfa", "Charlie", "Delta"), restored.visible.map { it.issuer })
        assertTrue(restored.sameContent(restored.purge(39 * day)))
        val purged = restored.purge(40 * day)
        assertTrue(purged.trashed.isEmpty())
        val gone = purged.entries.first { it.id == "b" }
        assertTrue(gone.deleted)
        assertEquals("", gone.secret)
        // Een al gewiste of niet-bestaande code doet niets
        assertTrue(purged.sameContent(purged.trash(setOf("b", "zzz"), 50 * day)))
        // Een code uit de prullenbak telt niet als "staat er al in" bij importeren
        val (again, added) = v.addAll(listOf(e("x", "Alfa")), 11 * day)
        assertEquals(1, added)
        assertEquals(3, again.visible.size)
    }

    @Test
    fun ownOrder() {
        val v = base()
        // Hele lijst omgooien
        val all = v.reorder(listOf("d", "c", "b", "a"), 20)
        assertEquals(listOf("Delta", "Charlie", "Bravo", "Alfa"), all.ordered(all.visible, true).map { it.issuer })
        assertEquals(listOf("Alfa", "Bravo", "Charlie", "Delta"), all.ordered(all.visible, false).map { it.issuer })
        // Alleen binnen de groep wisselen: de rest blijft op zijn plek
        val inGroup = all.reorder(listOf("c", "d"), 30)
        assertEquals(listOf("Charlie", "Delta", "Bravo", "Alfa"), inGroup.ordered(inGroup.visible, true).map { it.issuer })
        assertEquals(20, inGroup.entries.first { it.id == "a" }.updatedAt)
        assertEquals(30, inGroup.entries.first { it.id == "c" }.updatedAt)
        // Eerste keer binnen een tabblad: de anderen krijgen hun plek op naam
        val first = v.reorder(listOf("d", "c"), 40)
        assertEquals(listOf("Alfa", "Bravo", "Delta", "Charlie"), first.ordered(first.visible, true).map { it.issuer })
        // Nieuwe code (nog geen plek) komt achteraan, vastgezet blijft bovenaan
        val more = first.save(e("z", "Aardvark"), 50).setFavorite(setOf("b"), true, 50)
        assertEquals(listOf("Bravo", "Alfa", "Delta", "Charlie", "Aardvark"), more.ordered(more.visible, true).map { it.issuer })
    }

    @Test
    fun moveNotesAndJson() {
        var v = base().moveToGroup(setOf("a", "b"), "g", 7)
        assertEquals(4, v.inGroup("g").size)
        v = v.save(v.entries.first { it.id == "a" }.copy(note = "herstel: 1234-5678\nregel 2", favorite = true), 8)
            .reorder(listOf("b", "a"), 9).trash(setOf("d"), 10)
        val back = VaultJson.decode(VaultJson.encode(v))
        assertEquals(v, back)
        assertEquals(0xFF00D4F8, back.group("g")!!.color)
        assertEquals("herstel: 1234-5678\nregel 2", back.entries.first { it.id == "a" }.note)
        // Kluis van versie 1 (zonder de nieuwe velden) blijft leesbaar
        val old = VaultJson.decode("{\"version\":1,\"entries\":[{\"id\":\"q\",\"issuer\":\"Oud\",\"secret\":\"JBSWY3DPEHPK3PXP\"}],\"groups\":[{\"id\":\"h\",\"name\":\"G\"}]}")
        assertEquals(listOf("Oud"), old.visible.map { it.issuer })
        assertFalse(old.visible.first().favorite)
        assertEquals(0, old.group("h")!!.color)
    }

    @Test
    fun trashSyncsBetweenDevices() {
        val phone = base()
        val pc = base().trash(setOf("a"), 100)
        val merged = phone.merge(pc)
        assertEquals(listOf("Bravo", "Charlie", "Delta"), merged.visible.map { it.issuer })
        assertEquals(listOf("Alfa"), merged.merge(phone).restore(setOf("a"), 200).merge(pc).visible.map { it.issuer }.take(1))
    }

    @Test
    fun clients() {
        var v = base().setClient(setOf("a", "c"), " D30012 ", " Voorbeeld BV ", 9)
        assertEquals(listOf("Alfa", "Charlie"), v.forClient("d30012").map { it.issuer })
        assertTrue(v.forClient("").isEmpty())
        assertEquals("Voorbeeld BV", v.entries.first { it.id == "a" }.clientName)
        assertEquals(9, v.entries.first { it.id == "a" }.updatedAt)
        assertEquals(1, v.entries.first { it.id == "b" }.updatedAt)
        assertEquals(listOf("Alfa", "Charlie"), v.search("voorbeeld").map { it.issuer })
        assertEquals(listOf("Alfa", "Charlie"), v.search("D30012").map { it.issuer })
        assertEquals(v, VaultJson.decode(VaultJson.encode(v)))
        // Zelfde klant nog een keer zetten verandert niets; weghalen wel
        assertEquals(v, v.setClient(setOf("a"), "D30012", "Voorbeeld BV", 10))
        v = v.setClient(setOf("a"), "", "", 11)
        assertEquals(listOf("Charlie"), v.forClient("D30012").map { it.issuer })
        // Een code in de prullenbak telt niet mee
        assertTrue(v.trash(setOf("c"), 12).forClient("D30012").isEmpty())
    }

    @Test
    fun clientIdsOnlyFromVisibleCodes() {
        var v = Vault()
        v = v.save(Entry(id = "a", issuer = "A", secret = "JBSWY3DPEHPK3PXP", clientId = " D31001 "), 1)
        v = v.save(Entry(id = "b", issuer = "B", secret = "JBSWY3DPEHPK3PXP", clientId = "D31002"), 2)
        v = v.save(Entry(id = "c", issuer = "C", secret = "JBSWY3DPEHPK3PXP"), 3)
        assertEquals(setOf("D31001", "D31002"), v.clientIds)
        v = v.trash(setOf("b"), 4)
        assertEquals(setOf("D31001"), v.clientIds)
        v = v.delete("a", 5)
        assertEquals(emptySet<String>(), v.clientIds)
    }

    @Test
    fun deviceSettingsKeepEachOther() {
        val (created, key) = VaultFile.create("123456".toCharArray(), iterations = 1000)
        val sync = SyncSettings("http://192.168.1.50:8477", SyncKeys.newCode())
        val backup = AutoBackup.Settings("C:\\Back-up", "een lang wachtwoord")
        var file = created.withSyncSettings(key, sync).withAutoBackup(key, backup)
        file = VaultFile.fromJson(file.toJson())
        assertEquals(sync.url, file.syncSettings(key)?.url)
        assertEquals(backup, file.autoBackup(key))
        // Ontkoppelen laat de back-up staan, en andersom
        file = file.withSyncSettings(key, null)
        assertEquals(null, file.syncSettings(key))
        assertEquals(backup, file.autoBackup(key))
        file = file.withSyncSettings(key, sync).withAutoBackup(key, null)
        assertEquals(null, file.autoBackup(key))
        assertEquals(sync.url, file.syncSettings(key)?.url)
        assertEquals(null, file.withSyncSettings(key, null).settings)
    }

    @Test
    fun autoBackupKeepsTheLastTen() {
        val day = java.time.LocalDate.of(2026, 12, 7)
        assertEquals("NVict-Auth-auto-2026-12-07.nvauth", AutoBackup.fileName(day))
        val names = (0L until 13L).map { AutoBackup.fileName(day.minusDays(it)) } + listOf("NVict-Auth-2026-12-01.nvauth", "foto.jpg")
        val gone = AutoBackup.toDelete(names)
        assertEquals((10L until 13L).map { AutoBackup.fileName(day.minusDays(it)) }, gone)
        var v = Vault().save(Entry(id = "a", issuer = "A", secret = "JBSWY3DPEHPK3PXP"), 1)
        val first = AutoBackup.signature(v)
        assertEquals(first, AutoBackup.signature(v))
        v = v.save(Entry(id = "b", issuer = "B", secret = "JBSWY3DPEHPK3PXP"), 2)
        assertTrue(first != AutoBackup.signature(v))
    }

    /** Een map in het geheugen, die telt hoe vaak er geschreven is. */
    private class MemoryFolder : FolderSync.Store {
        val files = mutableMapOf<String, String>()
        var writes = 0
        override fun read(name: String): String? = files[name]
        override fun write(name: String, text: String) {
            files[name] = text
            writes++
        }
    }

    @Test
    fun folderSyncBetweenTwoDevices() {
        val folder = MemoryFolder()
        val phone = FolderSync.Client(folder, "een lang wachtwoord", iterations = 1000)
        val pc = FolderSync.Client(folder, "een lang wachtwoord", iterations = 1000)
        var onPhone = Vault().save(Entry(id = "a", issuer = "A", secret = "JBSWY3DPEHPK3PXP"), 1)
        // Eerste toestel maakt het bestand
        var r = phone.sync(onPhone)
        assertTrue(r.pushed)
        assertEquals(1, folder.writes)
        // Tweede toestel haalt de code op en heeft zelf niets nieuws: niet schrijven
        var onPc = Vault()
        r = pc.sync(onPc)
        onPc = r.vault
        assertTrue(r.pulled)
        assertEquals(listOf("a"), onPc.visible.map { it.id })
        assertEquals(1, folder.writes)
        // Niets gewijzigd: geen schrijfactie, ook niet bij herhalen
        phone.sync(onPhone)
        pc.sync(onPc)
        assertEquals(1, folder.writes)
        // Beide wijzigen iets; na een ronde heen en weer hebben ze hetzelfde
        onPc = onPc.save(Entry(id = "b", issuer = "B", secret = "JBSWY3DPEHPK3PXP"), 5)
        onPhone = onPhone.trash(setOf("a"), 6)
        onPc = pc.sync(onPc).vault
        onPhone = phone.sync(onPhone).vault
        onPc = pc.sync(onPc).vault
        assertTrue(onPc.sameContent(onPhone))
        assertEquals(listOf("b"), onPc.visible.map { it.id })
        assertEquals(listOf("a"), onPc.trashed.map { it.id })
        // Het bestand is ook als back-up terug te zetten
        assertTrue(Backup.isBackup(folder.files.getValue(FolderSync.FILE)))
    }

    @Test
    fun folderSyncRefusesAnotherPassword() {
        val folder = MemoryFolder()
        FolderSync.Client(folder, "een lang wachtwoord", iterations = 1000)
            .sync(Vault().save(Entry(id = "a", issuer = "A", secret = "JBSWY3DPEHPK3PXP"), 1))
        val before = folder.files.getValue(FolderSync.FILE)
        try {
            FolderSync.Client(folder, "iets heel anders", iterations = 1000).sync(Vault())
            org.junit.Assert.fail("een ander wachtwoord hoort geweigerd te worden")
        } catch (e: WrongCodeException) {
            // goed: het bestand blijft zoals het was
        }
        assertEquals(before, folder.files.getValue(FolderSync.FILE))
    }

    @Test
    fun versionCheckOnlyTrustsTheOwnWebsite() {
        assertTrue(VersionCheck.newer("1.0.10", "1.0.9"))
        assertTrue(VersionCheck.newer("1.1", "1.0.99"))
        assertTrue(!VersionCheck.newer("1.0.9", "1.0.9"))
        assertTrue(!VersionCheck.newer("1.0.8", "1.0.9"))
        val sum = "ab".repeat(32)
        val good = VersionCheck.parse("""{"version":"1.0.20","download_url":"https://www.nvict.nl/software/NVict_Auth/NVictAuth-setup.msi","sha256":"$sum"}""")
        assertEquals("1.0.20", good?.version)
        // Ander adres, geen https of geen controlesom: niets aanbieden
        assertEquals(null, VersionCheck.parse("""{"version":"9","download_url":"https://www.nvict.nl.example.com/x.msi","sha256":"$sum"}"""))
        assertEquals(null, VersionCheck.parse("""{"version":"9","download_url":"http://www.nvict.nl/x.msi","sha256":"$sum"}"""))
        assertEquals(null, VersionCheck.parse("""{"version":"9","download_url":"https://www.nvict.nl/x.msi","sha256":""}"""))
        assertEquals(null, VersionCheck.parse("geen json"))
    }
}
