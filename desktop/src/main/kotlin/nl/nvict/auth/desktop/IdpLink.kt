package nl.nvict.auth.desktop

import nl.nvict.auth.core.tr
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom

/** Klant uit IDP lite: Klant-id (debiteur-/crediteurnummer) en naam. */
data class IdpClient(val id: String, val name: String, val city: String)

/**
 * Koppeling met IDP lite op deze pc. Alles blijft op 127.0.0.1 en elke kant bewijst met een sleutel uit de eigen
 * gegevensmap dat hij onder hetzelfde Windows-account draait. Er gaan nooit codes of sleutels naar IDP lite:
 * NVict Auth vraagt alleen de klantenlijst op en IDP lite vraagt alleen om de codes van één klant te tonen.
 */
object IdpLink {
    /** Poort waarop NVict Auth luistert. */
    const val PORT = 47831

    /** Poort van IDP lite. */
    private const val IDP_PORT = 47821

    private const val TOKEN_FILE = "link.token"
    private const val IDP_TOKEN_FILE = "nvictauth.token"
    private const val PATH_FILE = "app.path"

    /** Klant-id's waarvoor er codes zijn (alleen de id's); IDP lite leest dit bestand voor de knop 2FA-codes. */
    const val CLIENTS_FILE = "clients.txt"

    private var server: HttpServer? = null

    private fun newToken(): String = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private fun same(a: String, b: String): Boolean =
        a.isNotEmpty() && MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    /**
     * Start de luisteraar. [onFront] = venster tonen (tweede start van het programma); [onClient] = de codes van
     * deze klant tonen (vanuit IDP lite).
     */
    fun start(dir: File, onFront: () -> Unit, onClient: (id: String, name: String) -> Unit) {
        if (server != null) return
        val token = newToken()
        runCatching {
            File(dir, TOKEN_FILE).writeText(token)
            // Waar het programma staat, zodat IDP lite het kan starten als het nog niet draait
            ProcessHandle.current().info().command().ifPresent { File(dir, PATH_FILE).writeText(it) }
        }
        runCatching {
            val s = HttpServer.create(InetSocketAddress("127.0.0.1", PORT), 8)
            s.createContext("/ping") { ex -> reply(ex, 200, """{"ok":true,"app":"NVict Auth"}""") }
            s.createContext("/show") { ex ->
                if (ex.requestMethod != "POST") reply(ex, 405, """{"ok":false}""")
                // Een webpagina in de browser stuurt altijd een Origin mee; alleen programma's op deze pc mogen dit
                else if (ex.requestHeaders.getFirst("Origin") != null) reply(ex, 403, """{"ok":false}""")
                else {
                    ex.requestBody.readBytes()
                    onFront()
                    reply(ex, 200, """{"ok":true}""")
                }
            }
            s.createContext("/client") { ex ->
                val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
                val sent = ex.requestHeaders.getFirst("X-NVA-Token") ?: ""
                val json = runCatching { Json.parseToJsonElement(body) as JsonObject }.getOrNull()
                when {
                    ex.requestMethod != "POST" -> reply(ex, 405, """{"ok":false}""")
                    !same(sent, token) -> reply(ex, 403, """{"ok":false,"error":"sleutel klopt niet"}""")
                    json == null -> reply(ex, 400, """{"ok":false,"error":"geen geldige JSON"}""")
                    else -> {
                        val id = (json["id"] as? JsonPrimitive)?.content?.trim().orEmpty()
                        val name = (json["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                        if (id.isEmpty()) reply(ex, 400, """{"ok":false,"error":"id ontbreekt"}""")
                        else {
                            onClient(id.take(40), name.take(200))
                            onFront()
                            reply(ex, 200, """{"ok":true}""")
                        }
                    }
                }
            }
            s.executor = null
            s.start()
            server = s
        }
    }

    /** Tweede start: de draaiende instantie vragen zijn venster te tonen, eventueel met de codes van een klant. */
    fun forward(dir: File, clientId: String?, clientName: String?) {
        runCatching {
            if (clientId.isNullOrBlank()) post("http://127.0.0.1:$PORT/show", "", emptyMap())
            else {
                val token = File(dir, TOKEN_FILE).readText().trim()
                val body = buildJsonObject {
                    put("id", clientId)
                    put("name", clientName ?: "")
                }.toString()
                post("http://127.0.0.1:$PORT/client", body, mapOf("X-NVA-Token" to token))
            }
        }
    }

    /** Klanten (contacten met een Klant-id) uit IDP lite. Gooit een uitzondering met uitleg als dat niet lukt. */
    fun clients(): List<IdpClient> {
        val tokenFile = File(AppDir.idpLite, IDP_TOKEN_FILE)
        if (!tokenFile.exists()) {
            throw IllegalStateException(tr("IDP lite draait niet op deze pc, of de versie is te oud voor de koppeling. Start IDP lite en probeer het opnieuw.", "IDP lite is not running on this PC, or the version is too old for the link. Start IDP lite and try again."))
        }
        val token = tokenFile.readText().trim()
        val conn = try {
            (URI("http://127.0.0.1:$IDP_PORT/clients").toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 15000
                requestMethod = "GET"
                setRequestProperty("X-IDP-Token", token)
            }
        } catch (e: Exception) {
            throw IllegalStateException(tr("IDP lite is niet bereikbaar.", "IDP lite cannot be reached."))
        }
        try {
            val code = try {
                conn.responseCode
            } catch (e: Exception) {
                throw IllegalStateException(tr("IDP lite draait niet. Start IDP lite en probeer het opnieuw.", "IDP lite is not running. Start IDP lite and try again."))
            }
            if (code == 404) throw IllegalStateException(tr("Deze versie van IDP lite kent de koppeling met NVict Auth nog niet. Werk IDP lite bij.", "This version of IDP lite does not know the link with NVict Auth yet. Update IDP lite."))
            if (code != 200) throw IllegalStateException(tr("IDP lite gaf een fout ($code). Start IDP lite opnieuw en probeer het nog eens.", "IDP lite gave an error ($code). Restart IDP lite and try again."))
            val text = conn.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
            val root = Json.parseToJsonElement(text) as? JsonObject ?: throw IllegalStateException(tr("Onleesbaar antwoord van IDP lite.", "Unreadable answer from IDP lite."))
            val list = root["clients"] as? JsonArray ?: return emptyList()
            return list.mapNotNull { item ->
                val o = item as? JsonObject ?: return@mapNotNull null
                fun str(key: String) = (o[key] as? JsonPrimitive)?.content?.trim().orEmpty()
                val id = str("id")
                if (id.isEmpty()) null else IdpClient(id, str("name").ifEmpty { id }, str("city"))
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun post(url: String, body: String, headers: Map<String, String>) {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 1500
        c.readTimeout = 3000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        c.responseCode
        c.disconnect()
    }

    private fun reply(ex: HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }
}
