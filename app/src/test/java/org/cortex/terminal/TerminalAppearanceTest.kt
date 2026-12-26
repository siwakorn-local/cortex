package org.cortex.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

class TerminalAppearanceTest {
    @Test
    fun fontFamilyFallsBackToTheBundledDefault() {
        assertEquals("jetbrains", TerminalAppearance.fontFamily(null))
        assertEquals("jetbrains", TerminalAppearance.fontFamily("unknown"))
        assertEquals("system", TerminalAppearance.fontFamily("system"))
        assertEquals("jetbrains", TerminalAppearance.fontFamily("jetbrains"))
    }

    @Test
    fun fontSizeIsClampedAndMalformedValuesAreIgnored() {
        assertEquals(11f, TerminalAppearance.fontSizeSp(null), 0f)
        assertEquals(11f, TerminalAppearance.fontSizeSp("not a number"), 0f)
        assertEquals(11f, TerminalAppearance.fontSizeSp("NaN"), 0f)
        assertEquals(6f, TerminalAppearance.fontSizeSp("1"), 0f)
        assertEquals(40f, TerminalAppearance.fontSizeSp("999"), 0f)
        assertEquals(16f, TerminalAppearance.fontSizeSp("16"), 0f)
        assertEquals(6f, TerminalAppearance.fontSizeSp(-3f), 0f)
        assertEquals(11f, TerminalAppearance.fontSizeSp(Float.POSITIVE_INFINITY), 0f)
        assertEquals(11f, TerminalAppearance.fontSizeSp(Float.NEGATIVE_INFINITY), 0f)
    }

    @Test
    fun lineHeightIsClampedToUsablePercentages() {
        assertEquals(100, TerminalAppearance.lineHeightPercent(null))
        assertEquals(100, TerminalAppearance.lineHeightPercent("bad"))
        assertEquals(100, TerminalAppearance.lineHeightPercent("50"))
        assertEquals(160, TerminalAppearance.lineHeightPercent("300"))
        assertEquals(125, TerminalAppearance.lineHeightPercent("125"))
    }

    @Test
    fun letterSpacingIsClampedToUsableEms() {
        assertEquals(0f, TerminalAppearance.letterSpacingEm(null), 0f)
        assertEquals(0f, TerminalAppearance.letterSpacingEm("bad"), 0f)
        assertEquals(0f, TerminalAppearance.letterSpacingEm("-0.5"), 0f)
        assertEquals(0.08f, TerminalAppearance.letterSpacingEm("9"), 0f)
        assertEquals(0.02f, TerminalAppearance.letterSpacingEm("0.02"), 0f)
        assertEquals(0f, TerminalAppearance.letterSpacingEm(Float.NaN), 0f)
        assertEquals(0f, TerminalAppearance.letterSpacingEm(Float.POSITIVE_INFINITY), 0f)
    }
}
