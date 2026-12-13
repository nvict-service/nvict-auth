package nl.nvict.auth.core

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Synchroniseren via de eigen NAS (map `nas/` in de repo). De NAS bewaart alleen de versleutelde kluis.
 *
 * Alles hangt aan de **koppelcode**: 20 willekeurige tekens die het eerste toestel maakt en die je op elk
 * volgend toestel invult. Daaruit komen twee sleutels: [auth] (staat ook op de NAS, om aanvragen te
 * ondertekenen) en [enc] (staat alleen op de toestellen, om de kluis te versleutelen). Uit de ene is de
 * andere niet af te leiden, dus de NAS kan de kluis niet lezen.
 */
class SyncKeys private constructor(val auth: ByteArray, val enc: ByteArray) {
    val authHex: String get() = auth.joinToString("") { "%02x".format(it) }

    companion object {
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        const val CODE_LENGTH = 20

        /** Nieuwe koppelcode, in groepjes van vijf: "ABCDE-FGHIJ-KLMNO-PQRST" (100 bits). */
        fun newCode(): String {
            val random = SecureRandom()
            val chars = (1..CODE_LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
            return chars.chunked(5).joinToString("-")
        }

        /** Alleen de tekens die tellen, in hoofdletters (streepjes en spaties mogen bij het intypen). */
        fun normalize(code: String): String = code.uppercase().filter { it in ALPHABET }

        fun isValid(code: String): Boolean = normalize(code).length == CODE_LENGTH

        /** Zoals de code getoond wordt. */
        fun format(code: String): String = normalize(code).chunked(5).joinToString("-")

        fun fromCode(code: String): SyncKeys {
            val secret = normalize(code).toByteArray(Charsets.UTF_8)
            require(secret.size == CODE_LENGTH) { tr("Ongeldige koppelcode", "Invalid pairing code") }
            return SyncKeys(hmac(secret, "nvict-auth sync auth v1"), hmac(secret, "nvict-auth sync enc v1"))
        }

        internal fun hmac(key: ByteArray, text: String): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            return mac.doFinal(text.toByteArray(Charsets.UTF_8))
        }
    }
}

/** Adres van de NAS en de koppelcode; bewaard in het (versleutelde) kluisbestand van het toestel. */
data class SyncSettings(val url: String, val code: String) {
    companion object {
        const val DEFAULT_PORT = 8477

        /** "192.168.1.50" → "http://192.168.1.50:8477"; een eigen poort of https blijft staan. */
        fun normalizeUrl(input: String): String {
            var text = input.trim().trimEnd('/')
            if (text.isEmpty()) return ""
            if (!text.startsWith("http://", true) && !text.startsWith("https://", true)) text = "http://$text"
            val rest = text.substringAfter("://")
            val host = rest.substringBefore('/')
            val hasPort = if (host.startsWith("[")) host.substringAfter(']').startsWith(":") else host.contains(':')
            return if (hasPort) text else text.substringBefore("://") + "://" + host + ":" + DEFAULT_PORT + rest.removePrefix(host)
        }
    }
}

class SyncException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind {
        /** NAS niet bereikbaar (niet thuis en geen VPN): niets aan de hand, later opnieuw. */
        UNREACHABLE,
        /** Het adres is geen adres op het thuisnetwerk of via VPN. */
        NOT_LOCAL,
        /** De koppelcode hoort niet bij deze NAS. */
        WRONG_CODE,
        /** Op de NAS is nog niets gekoppeld. */
        NOT_PAIRED,
        /** De NAS is al gekoppeld met een andere koppelcode. */
        ALREADY_PAIRED,
        /** De klok van het toestel en de NAS lopen te ver uiteen. */
        CLOCK,
        OTHER
    }
}

/** Alleen adressen op het eigen netwerk of via VPN; al het andere wordt niet benaderd. */
object LocalAddress {
    fun isLocal(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress) return true
        val b = address.address
        return when (address) {
            // 100.64.0.0/10: het bereik dat sommige VPN's (Tailscale) gebruiken
            is Inet4Address -> (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64
            // fc00::/7: lokale IPv6-adressen
            is Inet6Address -> (b[0].toInt() and 0xFE) == 0xFC
            else -> false
        }
    }

    /** Gooit [SyncException] als [host] niet (alleen) naar lokale adressen wijst. */
    fun require(host: String) {
        val addresses = try {
            InetAddress.getAllByName(host.removePrefix("[").removeSuffix("]"))
        } catch (e: IOException) {
            throw SyncException(SyncException.Kind.UNREACHABLE, tr("Het adres $host is niet te vinden.", "The address $host cannot be found."))
        }
        if (addresses.isEmpty() || addresses.any { !isLocal(it) }) {
            throw SyncException(
                SyncException.Kind.NOT_LOCAL,
                tr("$host is geen adres op je thuisnetwerk of via VPN. NVict Auth synchroniseert alleen lokaal.", "$host is not an address on your home network or VPN. NVict Auth only syncs locally.")
            )
        }
    }
}

/** [serverTime]: tijd van de NAS volgens het antwoord (ms; 0 = onbekend). */
class SyncResponse(val code: Int, val body: String, val serverTime: Long = 0)

/** De verbinding met de NAS; los van [SyncClient] zodat die zonder netwerk te testen is. */
interface SyncTransport {
    fun request(method: String, path: String, body: ByteArray?, headers: Map<String, String>): SyncResponse
}

class HttpTransport(baseUrl: String, private val connectMs: Int = 3000, private val readMs: Int = 15000) : SyncTransport {
    private val base = SyncSettings.normalizeUrl(baseUrl)

    override fun request(method: String, path: String, body: ByteArray?, headers: Map<String, String>): SyncResponse {
        val url = try {
            URL(base + path)
        } catch (e: IOException) {
            throw SyncException(SyncException.Kind.OTHER, tr("Het adres van de NAS klopt niet.", "The address of the server is not right."))
        }
        LocalAddress.require(url.host)
        try {
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = connectMs
                conn.readTimeout = readMs
                conn.useCaches = false
                conn.instanceFollowRedirects = false
                headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setFixedLengthStreamingMode(body.size)
                    conn.outputStream.use { it.write(body) }
                }
                val code = conn.responseCode
                val stream = if (code < 400) conn.inputStream else conn.errorStream
                val text = stream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
                return SyncResponse(code, text, conn.date)
            } finally {
                conn.disconnect()
            }
        } catch (e: IOException) {
            throw SyncException(SyncException.Kind.UNREACHABLE, tr("De NAS is nu niet bereikbaar.", "The server cannot be reached right now."))
        }
    }
}

class SyncResult(
    /** De kluis na samenvoegen (lokaal + NAS). */
    val vault: Vault,
    /** Versie op de NAS na deze ronde. */
    val rev: Long,
    /** Er kwam iets nieuws van de NAS. */
    val pulled: Boolean,
    /** Er is iets naar de NAS gestuurd. */
    val pushed: Boolean,
    /** Klok van de NAS min de klok van dit toestel in ms, of null als de NAS geen tijd meegaf. */
    val clockOffsetMs: Long? = null
)

class SyncClient(
    private val transport: SyncTransport,
    private val keys: SyncKeys,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    /** Klokverschil met de NAS uit het laatste antwoord (zie [SyncResult.clockOffsetMs]). */
    var clockOffsetMs: Long? = null
        private set

    /** Eerste toestel: legt de koppeling op de NAS vast. Mag opnieuw met dezelfde code. */
    fun pair() {
        val body = buildJsonObject { put("authKey", keys.authHex) }.toString().toByteArray(Charsets.UTF_8)
        val r = transport.request("POST", "/setup", body, emptyMap())
        when (r.code) {
            200 -> Unit
            409 -> throw SyncException(
                SyncException.Kind.ALREADY_PAIRED,
                tr("Deze NAS is al gekoppeld. Vul de koppelcode van je andere toestel in, of verwijder op de NAS het bestand data/auth.key om opnieuw te beginnen.", "This server is already paired. Enter the pairing code of your other device, or delete the file data/auth.key on the server to start again.")
            )
            else -> throw unexpected(r)
        }
    }

    /** Controleert adres en koppelcode; geeft de versie op de NAS (0 = nog leeg). */
    fun check(): Long {
        val r = signed("GET", "/status", null)
        if (r.code != 200) throw failure(r)
        return VaultJson.parse(r.body)?.long("rev") ?: 0
    }

    /**
     * Eén ronde: ophalen, samenvoegen met [local] (per code wint de laatste wijziging) en terugsturen als de
     * NAS daardoor iets mist. Was een ander toestel net eerder, dan opnieuw (hooguit vier keer).
     */
    fun sync(local: Vault): SyncResult {
        var pulled = false
        repeat(4) {
            val get = signed("GET", "/vault", null)
            val remoteRev: Long
            val remote: Vault?
            when (get.code) {
                200 -> {
                    val o = VaultJson.parse(get.body) ?: throw unexpected(get)
                    remoteRev = o.long("rev")
                    remote = open(o.str("data"))
                }
                404 -> {
                    remoteRev = 0
                    remote = null
                }
                else -> throw failure(get)
            }
            val merged = if (remote != null) local.merge(remote) else local
            if (remote != null && !merged.sameContent(local)) pulled = true
            if (remote != null && merged.sameContent(remote)) return SyncResult(merged, remoteRev, pulled, false, clockOffsetMs)
            val body = buildJsonObject {
                put("base", remoteRev)
                put("data", VaultCrypto.b64(VaultCrypto.seal(keys.enc, VaultJson.encode(merged).toByteArray(Charsets.UTF_8))))
            }.toString().toByteArray(Charsets.UTF_8)
            val put = signed("PUT", "/vault", body)
            when (put.code) {
                200 -> return SyncResult(merged, VaultJson.parse(put.body)?.long("rev") ?: remoteRev + 1, pulled, true, clockOffsetMs)
                409 -> Unit
                else -> throw failure(put)
            }
        }
        throw SyncException(SyncException.Kind.OTHER, tr("Synchroniseren lukt nu niet (een ander toestel is steeds eerder). Probeer het zo opnieuw.", "Syncing does not work right now (another device keeps getting in first). Try again in a moment."))
    }

    private fun open(data: String): Vault =
        try {
            VaultJson.decode(String(VaultCrypto.open(keys.enc, VaultCrypto.unb64(data)), Charsets.UTF_8))
        } catch (e: GeneralSecurityException) {
            throw SyncException(SyncException.Kind.WRONG_CODE, tr("De kluis op de NAS is met een andere koppelcode gemaakt.", "The vault on the server was made with a different pairing code."))
        } catch (e: IllegalArgumentException) {
            throw SyncException(SyncException.Kind.OTHER, tr("De kluis op de NAS is beschadigd.", "The vault on the server is damaged."))
        } catch (e: VaultException) {
            throw SyncException(SyncException.Kind.OTHER, e.message ?: tr("De kluis op de NAS is onleesbaar.", "The vault on the server cannot be read."))
        }

    private fun signed(method: String, path: String, body: ByteArray?): SyncResponse {
        val time = (clock() / 1000).toString()
        val hash = MessageDigest.getInstance("SHA-256").digest(body ?: ByteArray(0)).joinToString("") { "%02x".format(it) }
        val sign = SyncKeys.hmac(keys.auth, listOf(method, path, time, hash).joinToString("\n")).joinToString("") { "%02x".format(it) }
        val response = transport.request(method, path, body, mapOf("X-NVA-Time" to time, "X-NVA-Sign" to sign))
        // De tijd in het antwoord is op de seconde; het verschil is dus tot een seconde nauwkeurig
        if (response.serverTime > 0) clockOffsetMs = response.serverTime - clock()
        return response
    }

    private fun failure(r: SyncResponse): SyncException {
        val error = VaultJson.parse(r.body)?.str("error") ?: ""
        return when {
            r.code == 401 && error == "clock" -> SyncException(SyncException.Kind.CLOCK, tr("De klok van dit toestel en die van de NAS lopen te ver uiteen.", "The clock of this device and the clock of the server are too far apart."))
            r.code == 401 -> SyncException(SyncException.Kind.WRONG_CODE, tr("De koppelcode hoort niet bij deze NAS.", "The pairing code does not belong to this server."))
            r.code == 409 && error == "not_paired" -> SyncException(SyncException.Kind.NOT_PAIRED, tr("Op de NAS is nog niets gekoppeld. Kies op het eerste toestel \"Nieuwe koppeling\".", "Nothing has been paired on the server yet. Choose \"New pairing\" on the first device."))
            r.code == 403 -> SyncException(SyncException.Kind.NOT_LOCAL, tr("De NAS weigert dit adres; synchroniseren kan alleen op het thuisnetwerk of via VPN.", "The server refuses this address; syncing only works on the home network or through VPN."))
            else -> unexpected(r)
        }
    }

    private fun unexpected(r: SyncResponse): SyncException =
        SyncException(SyncException.Kind.OTHER, tr("Onverwacht antwoord van de NAS (${r.code}). Draait NVict Auth-sync op dit adres?", "Unexpected answer from the server (${r.code}). Is NVict Auth sync running at this address?"))
}
