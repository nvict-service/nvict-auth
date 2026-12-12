package nl.nvict.auth.core

/**
 * Hoe de app eruitziet: per toestel, niet in de kluis. Dezelfde keuzes en kleuren als NVict Pass
 * (thema, accentkleur, tekstgrootte), zodat de NVict-apps er gelijk uitzien.
 */
data class Appearance(
    /** system / light / dark / black (echt zwart, zuinig op OLED-schermen) */
    val theme: String = "system",
    /** blue / purple / green / orange / red / graphite / dynamic (kleuren van de achtergrond, alleen Android 12+) */
    val accent: String = "blue",
    /** small / normal / large / xlarge */
    val textSize: String = "normal"
) {
    val fontScale: Float
        get() = when (textSize) {
            "small" -> 0.9f
            "large" -> 1.15f
            "xlarge" -> 1.3f
            else -> 1f
        }

    /** Donker? [systemDark] = wat het toestel zelf aangeeft (voor "Zoals het toestel"). */
    fun isDark(systemDark: Boolean): Boolean = when (theme) {
        "light" -> false
        "dark", "black" -> true
        else -> systemDark
    }

    val isBlack: Boolean get() = theme == "black"

    /** Een accentkleur als ARGB: [light] op een lichte achtergrond, [dark] op een donkere. */
    class Accent(val key: String, val label: String, val light: Long, val dark: Long)

    class Option(val key: String, val label: String, val hint: String = "")

    companion object {
        const val DYNAMIC = "dynamic"

        val ACCENTS = listOf(
            Accent("blue", "Blauw", 0xFF10A2DD, 0xFF10A2DD),
            Accent("purple", "Paars", 0xFF8559A5, 0xFFA77FC6),
            Accent("green", "Groen", 0xFF23884C, 0xFF3CBF72),
            Accent("orange", "Oranje", 0xFFD2690A, 0xFFF28C28),
            Accent("red", "Rood", 0xFFD13438, 0xFFFF6B6E),
            Accent("graphite", "Grafiet", 0xFF5F6B7A, 0xFF9AA6B4)
        )

        fun accent(key: String): Accent = ACCENTS.firstOrNull { it.key == key } ?: ACCENTS.first()

        val THEMES = listOf(
            Option("system", "Zoals het toestel"),
            Option("light", "Licht"),
            Option("dark", "Donker"),
            Option("black", "Echt zwart", "Donker met een zwarte achtergrond; zuinig op OLED-schermen")
        )

        val TEXT_SIZES = listOf(
            Option("small", "Klein"),
            Option("normal", "Normaal"),
            Option("large", "Groot"),
            Option("xlarge", "Extra groot")
        )

        fun themeLabel(key: String): String = (THEMES.firstOrNull { it.key == key } ?: THEMES.first()).label

        fun textSizeLabel(key: String): String = (TEXT_SIZES.firstOrNull { it.key == key } ?: TEXT_SIZES[1]).label
    }
}
