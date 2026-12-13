package nl.nvict.auth.desktop

import nl.nvict.auth.core.tr

/**
 * Eisen aan de code van de kluis op de pc. Het kluisbestand staat in de gebruikersmap; wie dat bestand in handen
 * krijgt kan codes gaan raden. Een korte code met alleen cijfers is dan in minuten gevonden, daarom is de eis hier
 * strenger dan op de telefoon (waar andere apps niet bij het bestand kunnen).
 */
object CodeRule {
    const val MIN_LENGTH = 10

    /** Wat er aan [code] mankeert, of null als hij goed is. */
    fun problem(code: String): String? = when {
        code.length < MIN_LENGTH -> tr("Minstens $MIN_LENGTH tekens", "At least $MIN_LENGTH characters")
        code.all { it.isDigit() } -> tr("Niet alleen cijfers: gebruik ook letters of andere tekens", "Not only digits: also use letters or other characters")
        code.toSet().size < 4 -> tr("Gebruik meer verschillende tekens", "Use more different characters")
        else -> null
    }

    fun ok(code: String): Boolean = problem(code) == null
}
