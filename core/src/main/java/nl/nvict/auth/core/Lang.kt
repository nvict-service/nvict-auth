package nl.nvict.auth.core

import java.util.Locale

/** Taal van de teksten: Nederlands als het toestel op Nederlands staat, anders Engels (zoals NVict Pass). */
object Lang {
    @Volatile
    var dutch: Boolean = Locale.getDefault().language == "nl"
}

/** Tekst in de taal van het toestel. Elke tekst staat op de plek waar hij gebruikt wordt, in beide talen. */
fun tr(nl: String, en: String): String = if (Lang.dutch) nl else en
