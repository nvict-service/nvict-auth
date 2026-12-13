package nl.nvict.auth.core

/**
 * Hoe de app eruitziet: per toestel, niet in de kluis. Dezelfde keuzes en kleuren als NVict Pass
 * (thema, accentkleur, tekstgrootte), zodat de NVict-apps er gelijk uitzien.
 */
data class Appearance(
    /** system / light / dark / black (echt zwart, zuinig op OLED-schermen) */
    val theme: String = "system",
    /** Een van [ACCENTS] of dynamic (kleuren van de achtergrond, alleen Android 12+) */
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
    class Accent(val key: String, val label: String, val light: Long, val dark: Long) {
        /** Op een donker thema is de accentkleur licht: moet de tekst op een accentvlak dan donker zijn? */
        val darkTextOnDark: Boolean get() = key == "graphite" || luminance(dark) > 0.40
    }

    class Option(val key: String, val label: String, val hint: String = "")

    companion object {
        const val DYNAMIC = "dynamic"

        val ACCENTS = listOf(
            Accent("blue", "Blauw", 0xFF10A2DD, 0xFF10A2DD),
            Accent("indigo", "Indigo", 0xFF4755C9, 0xFF8490F2),
            Accent("purple", "Paars", 0xFF8559A5, 0xFFA77FC6),
            Accent("pink", "Roze", 0xFFC2407E, 0xFFF277AD),
            Accent("red", "Rood", 0xFFD13438, 0xFFFF6B6E),
            Accent("orange", "Oranje", 0xFFD2690A, 0xFFF28C28),
            Accent("yellow", "Geel", 0xFFA67800, 0xFFF2C230),
            Accent("green", "Groen", 0xFF23884C, 0xFF3CBF72),
            Accent("teal", "Zeegroen", 0xFF0F8A80, 0xFF2CC4B6),
            Accent("brown", "Bruin", 0xFF8A5A3C, 0xFFC08F6E),
            Accent("graphite", "Grafiet", 0xFF5F6B7A, 0xFF9AA6B4),
            Accent("mono", "Zwart-wit", 0xFF2B2B2B, 0xFFE6E6E6)
        )

        /** Relatieve helderheid (WCAG) van een ARGB-kleur, 0 = zwart, 1 = wit. */
        fun luminance(argb: Long): Double {
            fun channel(shift: Int): Double {
                val v = ((argb shr shift) and 0xFF) / 255.0
                return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }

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
