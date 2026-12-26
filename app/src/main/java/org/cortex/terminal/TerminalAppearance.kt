package org.cortex.terminal

/**
 * Keys, defaults and input validation for the terminal's typography choices. Kept free of Android
 * types so the same sanitizers used by the settings screen can be unit tested on the JVM.
 */
object TerminalAppearance {
    const val KEY_FONT_FAMILY = "terminal_font_family"
    const val KEY_LINE_HEIGHT = "terminal_line_height"
    const val KEY_LETTER_SPACING = "terminal_letter_spacing"

    const val FONT_JETBRAINS = "jetbrains"
    const val FONT_SYSTEM = "system"
    const val DEFAULT_FONT_FAMILY = FONT_JETBRAINS

    const val MIN_FONT_SIZE_SP = 6f
    const val MAX_FONT_SIZE_SP = 40f
    const val DEFAULT_FONT_SIZE_SP = 11f

    const val MIN_LINE_HEIGHT_PERCENT = 100
    const val MAX_LINE_HEIGHT_PERCENT = 160
    const val DEFAULT_LINE_HEIGHT_PERCENT = 100

    const val MIN_LETTER_SPACING_EM = 0f
    const val MAX_LETTER_SPACING_EM = 0.08f
    const val DEFAULT_LETTER_SPACING_EM = 0f

    private val FONT_FAMILIES = setOf(FONT_JETBRAINS, FONT_SYSTEM)

    /** A known font family, or the bundled JetBrains Mono default for anything else. */
    fun fontFamily(value: String?): String =
        value?.takeIf { it in FONT_FAMILIES } ?: DEFAULT_FONT_FAMILY

    /** A readable font size in sp; missing, malformed and out-of-range values fall back safely. */
    fun fontSizeSp(value: String?): Float {
        val parsed = value?.toFloatOrNull()
        return if (parsed == null || !parsed.isFinite()) DEFAULT_FONT_SIZE_SP
        else parsed.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)
    }

    /** Convenience overload for the result of a pinch gesture or a direct value. */
    fun fontSizeSp(value: Float): Float =
        if (!value.isFinite()) DEFAULT_FONT_SIZE_SP else value.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)

    /** Line height in percent of the font's natural line box, clamped to a usable range. */
    fun lineHeightPercent(value: String?): Int {
        val parsed = value?.toIntOrNull()
        return (parsed ?: DEFAULT_LINE_HEIGHT_PERCENT)
            .coerceIn(MIN_LINE_HEIGHT_PERCENT, MAX_LINE_HEIGHT_PERCENT)
    }

    /** Extra advance per cell in em (1 em = the current text size), clamped to a usable range. */
    fun letterSpacingEm(value: String?): Float {
        val parsed = value?.toFloatOrNull()
        return if (parsed == null || !parsed.isFinite()) DEFAULT_LETTER_SPACING_EM
        else parsed.coerceIn(MIN_LETTER_SPACING_EM, MAX_LETTER_SPACING_EM)
    }

    /** Convenience overload for a float preference value. */
    fun letterSpacingEm(value: Float): Float =
        if (!value.isFinite()) DEFAULT_LETTER_SPACING_EM else value.coerceIn(MIN_LETTER_SPACING_EM, MAX_LETTER_SPACING_EM)
}
