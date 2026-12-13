package nl.nvict.auth.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Base32 (RFC 4648), zoals de geheime sleutel van een 2FA-code wordt weergegeven. */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /** Sleutel zonder spaties, streepjes en opvulling, in hoofdletters. */
    fun normalize(text: String): String =
        text.uppercase().filter { !it.isWhitespace() && it != '-' && it != '=' }

    fun isValid(text: String): Boolean {
        val clean = normalize(text)
        return clean.isNotEmpty() && clean.all { it in ALPHABET } && decode(clean).isNotEmpty()
    }

    fun decode(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in normalize(text)) {
            val value = ALPHABET.indexOf(c)
            require(value >= 0) { tr("Ongeldig teken in de sleutel: $c", "Invalid character in the key: $c") }
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
                buffer = buffer and ((1 shl bits) - 1)
            }
        }
        return out.toByteArray()
    }

    fun encode(bytes: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                sb.append(ALPHABET[(buffer shr bits) and 0x1F])
                buffer = buffer and ((1 shl bits) - 1)
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 0x1F])
        return sb.toString()
    }
}

enum class Algorithm(val mac: String) {
    SHA1("HmacSHA1"),
    SHA256("HmacSHA256"),
    SHA512("HmacSHA512");

    companion object {
        fun of(name: String?): Algorithm =
            entries.firstOrNull { it.name.equals(name?.trim()?.replace("-", ""), ignoreCase = true) } ?: SHA1
    }
}

/** Tijdgebonden eenmalige codes (RFC 6238) op basis van HOTP (RFC 4226). */
object Totp {
    val DIGIT_CHOICES = listOf(6, 7, 8)

    fun code(
        secret: ByteArray,
        timeMillis: Long,
        period: Int = 30,
        digits: Int = 6,
        algorithm: Algorithm = Algorithm.SHA1
    ): String = hotp(secret, counter(timeMillis, period), digits, algorithm)

    /** Volgnummer van het tijdvak; verandert precies wanneer de code verandert. */
    fun counter(timeMillis: Long, period: Int): Long =
        Math.floorDiv(Math.floorDiv(timeMillis, 1000L), period.coerceAtLeast(1).toLong())

    /** Seconden tot de volgende code (1 t/m period). */
    fun secondsLeft(timeMillis: Long, period: Int): Int {
        val p = period.coerceAtLeast(1)
        return p - Math.floorMod(Math.floorDiv(timeMillis, 1000L), p.toLong()).toInt()
    }

    fun hotp(secret: ByteArray, counter: Long, digits: Int = 6, algorithm: Algorithm = Algorithm.SHA1): String {
        require(secret.isNotEmpty()) { tr("Lege sleutel", "Empty key") }
        val mac = Mac.getInstance(algorithm.mac)
        mac.init(SecretKeySpec(secret, algorithm.mac))
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val d = digits.coerceIn(1, 9)
        var mod = 1
        repeat(d) { mod *= 10 }
        return (binary % mod).toString().padStart(d, '0')
    }

    /** "123 456" / "1234 567" / "1234 5678": leesbaar, de spatie wordt niet gekopieerd. */
    fun spaced(code: String): String {
        val half = (code.length + 1) / 2
        return if (code.length < 5) code else code.substring(0, half) + " " + code.substring(half)
    }
}
