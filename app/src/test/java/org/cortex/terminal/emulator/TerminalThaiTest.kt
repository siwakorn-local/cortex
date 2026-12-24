package org.cortex.terminal.emulator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Thai text: a base character takes a cell and each combining mark (mai han-akat, the vowels above
 * and below, the tone marks) takes none and is kept on the base it belongs to, so the terminal's
 * cursor is where bash's wcwidth() says it is and the marks are copied and redrawn with their base.
 */
class TerminalThaiTest {

    private val sample = "ภาษาไทย สวัสดีครับ เก่งมาก น้ำ กำลังพัฒนา เก้าอี้ ผู้ใช้ คีย์บอร์ด ปัญหาภาษาไทย ทดสอบสระและวรรณยุกต์"

    private fun TerminalEmulator.feed(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        processInput(bytes, 0, bytes.size)
    }

    private fun TerminalEmulator.row(r: Int = 0) = buffer.screen[r]

    @Test
    fun aThaiStringTakesTheCellsWcwidthCountsAndKeepsEveryCodePoint() {
        val e = TerminalEmulator(rows = 3, cols = 120)
        e.feed(sample)
        assertEquals(sample, e.row().getText())
        // 100 UTF-16 characters, 19 of them combining marks: 81 cells
        assertEquals(81, e.buffer.cursorCol)
        assertEquals(0, e.buffer.cursorRow)
    }

    @Test
    fun aCombiningMarkStaysOnItsBaseWithoutMovingTheCursor() {
        val e = TerminalEmulator(rows = 3, cols = 20)
        // ko kai + mai han-akat + mai tho: one cell with two marks
        e.feed("ก\u0E31\u0E49")
        val row = e.row()
        assertEquals('ก', row.chars[0])
        assertEquals(" the marks are not cells of their own", ' ', row.chars[1])
        assertEquals(1, e.buffer.cursorCol)
        assertEquals("ก\u0E31\u0E49", row.getText())
        assertEquals("\u0E31\u0E49", String(row.marksAt(0)!!))
        assertNull(row.marksAt(1))
        assertTrue(row.hasMarks)
    }

    @Test
    fun saraAmIsASpacingCharacterOfOneCell() {
        val e = TerminalEmulator(rows = 3, cols = 10)
        e.feed("กำ")
        val row = e.row()
        assertEquals('ก', row.chars[0])
        assertEquals('\u0E33', row.chars[1])
        assertNull(row.marksAt(0))
        assertEquals(2, e.buffer.cursorCol)
        assertEquals("กำ", row.getText())
    }

    @Test
    fun marksFollowTheirBaseWhenTheLineWraps() {
        val e = TerminalEmulator(rows = 3, cols = 2)
        e.feed("abก\u0E31")
        assertEquals("ab", e.row(0).getText())
        assertTrue(e.row(0).isWrapped)
        assertEquals("ก\u0E31", e.row(1).getText())
        assertEquals('ก', e.row(1).chars[0])
        assertEquals("\u0E31", String(e.row(1).marksAt(0)!!))
        assertEquals(1, e.buffer.cursorRow)
        assertEquals(1, e.buffer.cursorCol)
    }

    @Test
    fun reflowKeepsMarksWithTheirBase() {
        val e = TerminalEmulator(rows = 2, cols = 4)
        e.feed("ก\u0E31ข\u0E34ค\u0E38")
        assertEquals(3, e.buffer.cursorCol)
        e.buffer.resize(2, 2)
        assertEquals("ก\u0E31ข\u0E34", e.buffer.screen[0].getText())
        assertEquals("ค\u0E38", e.buffer.screen[1].getText())
        assertEquals("\u0E31", String(e.buffer.screen[0].marksAt(0)!!))
        assertEquals("\u0E34", String(e.buffer.screen[0].marksAt(1)!!))
        assertEquals("\u0E38", String(e.buffer.screen[1].marksAt(0)!!))
        assertEquals(1, e.buffer.cursorRow)
        assertEquals(1, e.buffer.cursorCol)
    }

    @Test
    fun copyAndTranscriptKeepTheMarks() {
        val e = TerminalEmulator(rows = 2, cols = 20)
        e.feed("aก\u0E31b")
        assertEquals("aก\u0E31b", e.buffer.transcript(10))
        assertEquals("ก\u0E31", e.buffer.getSelectedText(0, 1, 0, 1))
        assertEquals("aก\u0E31b", e.buffer.getSelectedText(0, 0, 0, 2))
        // textColumns maps the mark to the cell of its base
        val row = e.row()
        assertEquals(listOf(0, 1, 1, 2), row.textColumns()!!.toList())
    }

    @Test
    fun aMarkOnAWideCharacterStaysOnItsHeadCell() {
        val e = TerminalEmulator(rows = 3, cols = 10)
        e.feed("中\u0E31b")
        val row = e.row()
        assertEquals("中\u0E31b", row.getText())
        assertEquals("\u0E31", String(row.marksAt(0)!!))
        assertNull(row.marksAt(1))
        assertEquals(3, e.buffer.cursorCol)
        assertEquals("中\u0E31b", e.buffer.transcript(10))
    }
}
