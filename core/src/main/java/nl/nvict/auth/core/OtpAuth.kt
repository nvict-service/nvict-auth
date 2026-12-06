package nl.nvict.auth.core

import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64

/**
 * Leest de inhoud van een 2FA-QR-code: `otpauth://totp/…` (één code) en `otpauth-migration://offline?data=…`
 * (de exportcodes van Google Authenticator, met meerdere codes tegelijk).
 */
object OtpAuth {

    /** Alle codes in [text]: per regel een otpauth-adres, of één QR-inhoud. Onbekende regels worden overgeslagen. */
    fun parseAll(text: String): List<Entry> =
        text.split('\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }.flatMap { line ->
            when {
                line.startsWith("otpauth-migration://", ignoreCase = true) -> parseMigration(line)
                line.startsWith("otpauth://", ignoreCase = true) -> listOfNotNull(parse(line))
                else -> emptyList()
            }
        }

    /** Eén `otpauth://totp/…`-adres; null als het geen bruikbare tijdcode is (bijvoorbeeld een tellercode, hotp). */
    fun parse(uri: String): Entry? {
        val trimmed = uri.trim()
        if (!trimmed.startsWith("otpauth://", ignoreCase = true)) return null
        val rest = trimmed.substring("otpauth://".length)
        val type = rest.substringBefore('/').lowercase()
        if (type != "totp") return null
        val afterType = rest.substringAfter('/', "")
        val label = decodePath(afterType.substringBefore('?'))
        val params = afterType.substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
            it.substringBefore('=').lowercase() to decodeQuery(it.substringAfter('='))
        }
        val secret = Base32.normalize(params["secret"] ?: "")
        if (!Base32.isValid(secret)) return null
        val labelIssuer = if (label.contains(':')) label.substringBefore(':').trim() else ""
        val account = if (label.contains(':')) label.substringAfter(':').trim() else label.trim()
        return Entry(
            issuer = (params["issuer"] ?: "").trim().ifBlank { labelIssuer },
            account = account,
            secret = secret,
            algorithm = Algorithm.of(params["algorithm"]),
            digits = (params["digits"]?.toIntOrNull() ?: 6).coerceIn(6, 8),
            period = (params["period"]?.toIntOrNull() ?: 30).coerceIn(5, 300)
        )
    }

    /** Het otpauth-adres van een code (voor een QR-code of tekstexport). */
    fun toUri(e: Entry): String {
        val label = if (e.issuer.isNotBlank() && e.account.isNotBlank()) "${e.issuer}:${e.account}" else e.title
        val sb = StringBuilder("otpauth://totp/").append(encode(label))
        sb.append("?secret=").append(Base32.normalize(e.secret))
        if (e.issuer.isNotBlank()) sb.append("&issuer=").append(encode(e.issuer))
        if (e.algorithm != Algorithm.SHA1) sb.append("&algorithm=").append(e.algorithm.name)
        if (e.digits != 6) sb.append("&digits=").append(e.digits)
        if (e.period != 30) sb.append("&period=").append(e.period)
        return sb.toString()
    }

    /** Exportcode van Google Authenticator. Tellercodes (hotp) en onbekende soorten worden overgeslagen. */
    fun parseMigration(uri: String): List<Entry> {
        val data = uri.substringAfter("data=", "").substringBefore('&')
        if (data.isEmpty()) return emptyList()
        val bytes = try {
            Base64.getDecoder().decode(decodeQuery(data).replace(' ', '+'))
        } catch (e: IllegalArgumentException) {
            return emptyList()
        }
        val result = mutableListOf<Entry>()
        try {
            for (field in ProtoReader(bytes).fields()) {
                if (field.number != 1 || field.bytes == null) continue
                var secret = ByteArray(0)
                var name = ""
                var issuer = ""
                var algorithm = 1
                var digits = 1
                var type = 2
                for (f in ProtoReader(field.bytes).fields()) {
                    when (f.number) {
                        1 -> secret = f.bytes ?: ByteArray(0)
                        2 -> name = f.bytes?.toString(Charsets.UTF_8) ?: ""
                        3 -> issuer = f.bytes?.toString(Charsets.UTF_8) ?: ""
                        4 -> algorithm = f.value.toInt()
                        5 -> digits = f.value.toInt()
                        6 -> type = f.value.toInt()
                    }
                }
                if (type != 2 || secret.isEmpty()) continue
                val alg = when (algorithm) {
                    2 -> Algorithm.SHA256
                    3 -> Algorithm.SHA512
                    0, 1 -> Algorithm.SHA1
                    else -> continue
                }
                val labelIssuer = if (name.contains(':')) name.substringBefore(':').trim() else ""
                result += Entry(
                    issuer = issuer.trim().ifBlank { labelIssuer },
                    account = if (name.contains(':')) name.substringAfter(':').trim() else name.trim(),
                    secret = Base32.encode(secret),
                    algorithm = alg,
                    digits = if (digits == 2) 8 else 6
                )
            }
        } catch (e: IndexOutOfBoundsException) {
            // Afgebroken of beschadigde code: wat al gelezen is blijft staan
        }
        return result
    }

    private fun decodePath(text: String): String =
        try {
            URLDecoder.decode(text.replace("+", "%2B"), "UTF-8")
        } catch (e: IllegalArgumentException) {
            text
        }

    private fun decodeQuery(text: String): String =
        try {
            URLDecoder.decode(text, "UTF-8")
        } catch (e: IllegalArgumentException) {
            text
        }

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private class ProtoField(val number: Int, val value: Long, val bytes: ByteArray?)

    /** Net genoeg van het protobuf-formaat om de exportcode te lezen. */
    private class ProtoReader(private val data: ByteArray) {
        private var pos = 0

        fun fields(): List<ProtoField> {
            val out = mutableListOf<ProtoField>()
            while (pos < data.size) {
                val key = varint()
                val number = (key ushr 3).toInt()
                when ((key and 7).toInt()) {
                    0 -> out += ProtoField(number, varint(), null)
                    1 -> pos += 8
                    2 -> {
                        val length = varint().toInt()
                        if (length < 0 || pos + length > data.size) throw IndexOutOfBoundsException()
                        out += ProtoField(number, 0, data.copyOfRange(pos, pos + length))
                        pos += length
                    }
                    5 -> pos += 4
                    else -> throw IndexOutOfBoundsException()
                }
            }
            return out
        }

        private fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                if (pos >= data.size || shift > 63) throw IndexOutOfBoundsException()
                val b = data[pos++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
        }
    }
}
