package nl.nvict.auth.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI

/**
 * Zoeken naar een nieuwe versie van het Windows-programma (websiteversie). Het antwoord van de website is een klein
 * bestand met versie, adres van de installer en de controlesom daarvan; zelfde opzet als bij NVict Pass.
 */
object VersionCheck {
    /** Alleen van de eigen website, en alleen over https. */
    private val HOSTS = setOf("www.nvict.nl", "nvict.nl")

    data class Latest(val version: String, val url: String, val sha256: String)

    fun trusted(url: String): Boolean = try {
        val uri = URI(url)
        uri.scheme == "https" && uri.host?.lowercase() in HOSTS
    } catch (e: Exception) {
        false
    }

    private fun parts(version: String): List<Int> = version.split('.').map { part -> part.filter { it.isDigit() }.take(9).toIntOrNull() ?: 0 }

    /** Is [latest] nieuwer dan [current]? "1.0.10" is nieuwer dan "1.0.9". */
    fun newer(latest: String, current: String): Boolean {
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /**
     * Leest het antwoord van de website. Geeft null als het onleesbaar is, het adres niet van de eigen website is of
     * de controlesom ontbreekt: dan wordt er niets aangeboden.
     */
    fun parse(text: String): Latest? = try {
        val root = Json.parseToJsonElement(text) as JsonObject
        fun str(key: String) = (root[key] as? JsonPrimitive)?.content?.trim().orEmpty()
        val latest = Latest(str("version"), str("download_url"), str("sha256").lowercase())
        if (latest.version.isNotEmpty() && trusted(latest.url) && Regex("[0-9a-f]{64}").matches(latest.sha256)) latest else null
    } catch (e: Exception) {
        null
    }
}
