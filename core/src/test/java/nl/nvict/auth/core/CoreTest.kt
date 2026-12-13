package nl.nvict.auth.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64

class CoreTest {
    private val fast = 1000 // PBKDF2-rondes in de tests (de app gebruikt VaultCrypto.ITERATIONS)

    // ---- TOTP: testwaarden uit RFC 6238, bijlage B ----

    private val seed1 = "12345678901234567890".toByteArray()
    private val seed256 = "12345678901234567890123456789012".toByteArray()
    private val seed512 = "1234567890123456789012345678901234567890123456789012345678901234".toByteArray()

    @Test
    fun rfc6238Vectors() {
        val cases = listOf(
            Triple(59L, "94287082", "46119246") to "90693936",
            Triple(1111111109L, "07081804", "68084774") to "25091201",
            Triple(1111111111L, "14050471", "67062674") to "99943326",
            Triple(1234567890L, "89005924", "91819424") to "93441116",
            Triple(2000000000L, "69279037", "90698825") to "38618901",
            Triple(20000000000L, "65353130", "77737706") to "47863826"
        )
        for ((t, sha512) in cases) {
            val ms = t.first * 1000
            assertEquals(t.second, Totp.code(seed1, ms, 30, 8, Algorithm.SHA1))
            assertEquals(t.third, Totp.code(seed256, ms, 30, 8, Algorithm.SHA256))
            assertEquals(sha512, Totp.code(seed512, ms, 30, 8, Algorithm.SHA512))
        }
    }

    @Test
    fun rfc4226Vectors() {
        val expected = listOf("755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489")
        expected.forEachIndexed { i, code -> assertEquals(code, Totp.hotp(seed1, i.toLong())) }
    }

    @Test
    fun secondsLeftAndSpacing() {
        assertEquals(30, Totp.secondsLeft(0, 30))
        assertEquals(1, Totp.secondsLeft(29_999, 30))
        assertEquals(30, Totp.secondsLeft(30_000, 30))
        assertEquals(10, Totp.secondsLeft(0, 10))
        assertEquals("123 456", Totp.spaced("123456"))
        assertEquals("1234 567", Totp.spaced("1234567"))
        assertEquals("1234 5678", Totp.spaced("12345678"))
    }

    @Test
    fun base32() {
        // RFC 4648
        assertEquals("MZXW6YTBOI", Base32.encode("foobar".toByteArray()))
        assertEquals("foobar", String(Base32.decode("MZXW6YTBOI======")))
        assertEquals("foobar", String(Base32.decode("mzxw 6ytb-oi")))
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", Base32.encode(seed1))
        assertTrue(Base32.isValid("JBSW Y3DP EHPK 3PXP"))
        assertFalse(Base32.isValid("niet geldig 189"))
        assertFalse(Base32.isValid(""))
    }

    // ---- otpauth ----

    @Test
    fun parseOtpAuth() {
        val e = OtpAuth.parse("otpauth://totp/Voorbeeld%20BV:jan+test@voorbeeld.nl?secret=jbswy3dpehpk3pxp&issuer=Voorbeeld%20BV&digits=6&period=30")
        assertNotNull(e)
        assertEquals("Voorbeeld BV", e!!.issuer)
        assertEquals("jan+test@voorbeeld.nl", e.account)
        assertEquals("JBSWY3DPEHPK3PXP", e.secret)
        assertEquals(6, e.digits)
        assertEquals(30, e.period)

        val authy = OtpAuth.parse("otpauth://totp/Dienst?secret=JBSWY3DPEHPK3PXP&digits=7&period=10&algorithm=SHA256")!!
        assertEquals("", authy.issuer)
        assertEquals("Dienst", authy.account)
        assertEquals("Dienst", authy.title)
        assertEquals(7, authy.digits)
        assertEquals(10, authy.period)
        assertEquals(Algorithm.SHA256, authy.algorithm)

        assertNull(OtpAuth.parse("otpauth://hotp/X?secret=JBSWY3DPEHPK3PXP&counter=1"))
        assertNull(OtpAuth.parse("otpauth://totp/X?secret="))
        assertNull(OtpAuth.parse("https://voorbeeld.nl"))
    }

    @Test
    fun uriRoundTrip() {
        val e = Entry(issuer = "Mijn Dienst", account = "ik@voorbeeld.nl", secret = "JBSWY3DPEHPK3PXP", digits = 8, period = 60, algorithm = Algorithm.SHA512)
        val back = OtpAuth.parse(OtpAuth.toUri(e))!!
        assertTrue(back.sameCode(e))
        assertEquals(e.issuer, back.issuer)
        assertEquals(e.account, back.account)
    }

    @Test
    fun parseTextWithSeveralLines() {
        val text = "otpauth://totp/A:a?secret=JBSWY3DPEHPK3PXP&issuer=A\r\n\r\nzomaar een regel\notpauth://totp/B:b?secret=GEZDGNBVGY3TQOJQ&issuer=B\n"
        val list = OtpAuth.parseAll(text)
        assertEquals(listOf("A", "B"), list.map { it.issuer })
    }

    private fun varint(v: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var x = v
        while (x >= 0x80) {
            out.write((x and 0x7F) or 0x80)
            x = x ushr 7
        }
        out.write(x)
        return out.toByteArray()
    }

    private fun lenField(number: Int, bytes: ByteArray) = varint((number shl 3) or 2) + varint(bytes.size) + bytes
    private fun intField(number: Int, value: Int) = varint(number shl 3) + varint(value)

    @Test
    fun parseGoogleMigration() {
        val first = lenField(1, seed1) + lenField(2, "Dienst:ik@voorbeeld.nl".toByteArray()) + lenField(3, "Dienst".toByteArray()) +
            intField(4, 1) + intField(5, 1) + intField(6, 2)
        val eightDigits = lenField(1, seed256) + lenField(2, "Ander".toByteArray()) + intField(4, 2) + intField(5, 2) + intField(6, 2)
        val counterBased = lenField(1, seed1) + lenField(2, "Teller".toByteArray()) + intField(6, 1)
        val payload = lenField(1, first) + lenField(1, eightDigits) + lenField(1, counterBased) + intField(2, 1) + intField(3, 1)
        val data = java.net.URLEncoder.encode(Base64.getEncoder().encodeToString(payload), "UTF-8")
        val list = OtpAuth.parseAll("otpauth-migration://offline?data=$data")
        assertEquals(2, list.size)
        assertEquals("Dienst", list[0].issuer)
        assertEquals("ik@voorbeeld.nl", list[0].account)
        assertEquals("94287082".takeLast(6), list[0].codeAt(59_000))
        assertEquals("Ander", list[1].account)
        assertEquals(8, list[1].digits)
        assertEquals("46119246", list[1].codeAt(59_000))
        assertTrue(OtpAuth.parseMigration("otpauth-migration://offline?data=%%%").isEmpty())
        assertTrue(OtpAuth.parseMigration("otpauth-migration://offline?data=AAEC").isEmpty())
    }

    // ---- kluis ----

    private fun sample(): Vault {
        var v = Vault()
        v = v.saveGroup(Group(id = "g1", name = "Werk"), 10)
        v = v.saveGroup(Group(id = "g2", name = "Privé"), 10)
        v = v.save(Entry(id = "e1", issuer = "Zeta", account = "a", secret = "jbsw y3dp ehpk 3pxp", groupId = "g1"), 20)
        v = v.save(Entry(id = "e2", issuer = "alfa", account = "b", secret = "GEZDGNBVGY3TQOJQ", groupId = "g2", icon = "e:\uD83C\uDFE6"), 20)
        v = v.save(Entry(id = "e3", issuer = "", account = "los@voorbeeld.nl", secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", digits = 8), 20)
        return v
    }

    @Test
    fun vaultBasics() {
        val v = sample()
        assertEquals(listOf("alfa", "los@voorbeeld.nl", "Zeta"), v.visible.map { it.title })
        assertEquals("JBSWY3DPEHPK3PXP", v.entries.first { it.id == "e1" }.secret)
        assertEquals(listOf("Werk", "Privé"), v.visibleGroups.map { it.name })
        assertEquals(listOf("e1"), v.inGroup("g1").map { it.id })
        assertEquals(listOf("e3"), v.ungrouped.map { it.id })
        assertEquals(listOf("e1"), v.search("werk").map { it.id })
        assertEquals(listOf("e3"), v.search("LOS voorbeeld").map { it.id })

        val moved = v.moveGroup("g2", up = true, now = 30)
        assertEquals(listOf("Privé", "Werk"), moved.visibleGroups.map { it.name })
        assertEquals(moved, moved.moveGroup("g2", up = true, now = 31))

        val noGroup = v.deleteGroup("g1", 40)
        assertEquals(listOf("Privé"), noGroup.visibleGroups.map { it.name })
        assertEquals(setOf("e1", "e3"), noGroup.ungrouped.map { it.id }.toSet())

        val deleted = v.delete("e1", 50)
        assertEquals(2, deleted.visible.size)
        val tombstone = deleted.entries.first { it.id == "e1" }
        assertTrue(tombstone.deleted)
        assertEquals("", tombstone.secret)
    }

    @Test
    fun jsonRoundTrip() {
        val v = sample().delete("e3", 60)
        assertEquals(v, VaultJson.decode(VaultJson.encode(v)))
        try {
            VaultJson.decode("{\"version\":99}")
            fail()
        } catch (e: VaultException) {
            assertTrue(e.message!!.contains("nieuwere versie") || e.message!!.contains("newer version"))
        }
    }

    @Test
    fun addAllSkipsDuplicates() {
        val v = sample()
        val (after, added) = v.addAll(
            listOf(
                Entry(issuer = "ZETA", account = "A", secret = "JBSWY3DPEHPK3PXP"),      // staat er al
                Entry(issuer = "Nieuw", account = "n", secret = "JBSWY3DPEHPK3PXP"),      // zelfde sleutel, andere naam
                Entry(issuer = "Fout", account = "x", secret = "!!"),                    // geen geldige sleutel
                Entry(issuer = "Nieuw", account = "n", secret = "JBSWY3DPEHPK3PXP")       // dubbel in de import zelf
            ), 70
        )
        assertEquals(1, added)
        assertEquals(4, after.visible.size)
    }

    @Test
    fun mergeLatestWins() {
        val base = sample()
        val phone = base.save(base.entries.first { it.id == "e1" }.copy(issuer = "Zeta telefoon"), 100)
            .save(Entry(id = "p1", issuer = "Alleen telefoon", secret = "JBSWY3DPEHPK3PXP"), 100)
        val pc = base.save(base.entries.first { it.id == "e1" }.copy(issuer = "Zeta pc"), 200)
            .delete("e2", 150)
            .saveGroup(Group(id = "g3", name = "Alleen pc"), 150)
        val a = phone.merge(pc)
        val b = pc.merge(phone)
        assertEquals(a.entries.associateBy { it.id }, b.entries.associateBy { it.id })
        assertEquals(a.groups.associateBy { it.id }, b.groups.associateBy { it.id })
        assertEquals("Zeta pc", a.entries.first { it.id == "e1" }.issuer)
        assertTrue(a.entries.first { it.id == "e2" }.deleted)
        assertTrue(a.visible.any { it.id == "p1" })
        assertTrue(a.visibleGroups.any { it.id == "g3" })
    }

    // ---- versleuteling ----

    @Test
    fun vaultFileRoundTrip() {
        val (created, key) = VaultFile.create("1234".toCharArray(), sample(), fast)
        val json = created.toJson()
        assertFalse(json.contains("JBSWY3DPEHPK3PXP"))
        assertFalse(json.contains("Zeta"))
        val file = VaultFile.fromJson(json)
        assertFalse(file.hasBio)
        val unlocked = file.unlock("1234".toCharArray())
        assertTrue(key.contentEquals(unlocked))
        assertEquals(sample(), file.read(unlocked))

        try {
            file.unlock("1235".toCharArray())
            fail()
        } catch (e: WrongCodeException) {
        }

        val changed = file.write(unlocked, sample().delete("e1", 5))
        assertEquals(2, VaultFile.fromJson(changed.toJson()).read(unlocked).visible.size)
        assertFalse(changed.data.contentEquals(file.data))
    }

    @Test
    fun changeCodeKeepsContentAndBio() {
        val (created, key) = VaultFile.create("oud".toCharArray(), sample(), fast)
        val withBio = created.withBio(byteArrayOf(1, 2, 3), byteArrayOf(4, 5, 6))
        val changed = VaultFile.fromJson(withBio.withCode(key, "nieuw €".toCharArray(), fast).toJson())
        assertTrue(changed.hasBio)
        assertTrue(byteArrayOf(4, 5, 6).contentEquals(changed.byBio))
        assertTrue(key.contentEquals(changed.unlock("nieuw €".toCharArray())))
        try {
            changed.unlock("oud".toCharArray())
            fail()
        } catch (e: WrongCodeException) {
        }
        assertFalse(VaultFile.fromJson(changed.withoutBio().toJson()).hasBio)
    }

    @Test
    fun tamperedVaultIsRejected() {
        val (file, key) = VaultFile.create("1234".toCharArray(), sample(), fast)
        val broken = file.data.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        try {
            file.copy(data = broken).read(key)
            fail()
        } catch (e: VaultException) {
        }
        try {
            VaultFile.fromJson("{\"type\":\"backup\"}")
            fail()
        } catch (e: VaultException) {
        }
    }

    @Test
    fun backupRoundTrip() {
        val text = Backup.export(sample(), "geheim wachtwoord".toCharArray(), fast)
        assertTrue(Backup.isBackup(text))
        assertFalse(Backup.isBackup("otpauth://totp/A?secret=JBSWY3DPEHPK3PXP"))
        assertFalse(text.contains("JBSWY3DPEHPK3PXP"))
        assertEquals(sample(), Backup.restore(text, "geheim wachtwoord".toCharArray()))
        try {
            Backup.restore(text, "fout".toCharArray())
            fail()
        } catch (e: WrongCodeException) {
        }
    }

    @Test
    fun textsFollowTheLanguageOfTheDevice() {
        val before = Lang.dutch
        try {
            Lang.dutch = true
            assertEquals("Opslaan", tr("Opslaan", "Save"))
            Lang.dutch = false
            assertEquals("Save", tr("Opslaan", "Save"))
        } finally {
            Lang.dutch = before
        }
    }
}
