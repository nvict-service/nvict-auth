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
