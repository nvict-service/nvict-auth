package nl.nvict.auth.core

/**
 * Synchroniseren via een map: alle toestellen lezen en schrijven hetzelfde versleutelde bestand in een map die de
 * gebruiker kiest, bijvoorbeeld een map die door OneDrive, Google Drive of Synology Drive wordt bijgehouden. Er is
 * geen eigen server nodig. Het bestand heeft hetzelfde formaat als een back-up (eigen wachtwoord) en bevat de hele
 * kluis, zodat samenvoegen werkt zoals bij de eigen server: per code en per groep wint de laatste wijziging.
 *
 * Schrijven twee toestellen tegelijk, dan wint in de cloudmap één versie; het andere toestel houdt zijn wijzigingen
 * in de eigen kluis en voegt ze bij de volgende ronde weer samen. Er gaat dus niets verloren.
 */
object FolderSync {
    /** Naam van het bestand in de map. */
    const val FILE = "NVict-Auth-sync." + Backup.EXTENSION
    const val MIN_PASSWORD = 8

    /** [folder]: op Windows het pad van de map, op Android de verwijzing naar de gekozen map. */
    data class Settings(val folder: String, val password: String)

    /** De map, zoals het toestel hem kan lezen en schrijven. */
    interface Store {
        /** Inhoud van het bestand, of null als het er (nog) niet is. Gooit een uitzondering als de map niet bereikbaar is. */
        fun read(name: String): String?

        fun write(name: String, text: String)
    }

    class Result(val vault: Vault, val pulled: Boolean, val pushed: Boolean)

    /**
     * Eén toestel bij één map. Onthoudt wat het de vorige keer las, zodat een ongewijzigd bestand niet opnieuw
     * ontsleuteld hoeft te worden (dat kost telkens een halve seconde rekenwerk).
     */
    class Client(private val store: Store, private val password: String, private val iterations: Int = VaultCrypto.ITERATIONS) {
        private var seenText: String? = null
        private var seenVault: Vault? = null

        /**
         * Leest het bestand, voegt samen met [local] en schrijft terug als het bestand iets mist.
         * Gooit [WrongCodeException] als het wachtwoord niet bij het bestand hoort.
         */
        fun sync(local: Vault): Result {
            val text = store.read(FILE)?.takeIf { it.isNotBlank() }
            val known = seenVault
            val remote = when {
                text == null -> Vault()
                text == seenText && known != null -> known
                else -> Backup.restore(text, password.toCharArray())
            }
            val merged = local.merge(remote)
            var pushed = false
            if (text == null || !merged.sameContent(remote)) {
                val out = Backup.export(merged, password.toCharArray(), iterations)
                store.write(FILE, out)
                seenText = out
                pushed = true
            } else {
                seenText = text
            }
            seenVault = merged
            return Result(merged, pulled = !merged.sameContent(local), pushed = pushed)
        }
    }
}
