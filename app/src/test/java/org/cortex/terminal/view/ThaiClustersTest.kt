package org.cortex.terminal.view

import org.cortex.terminal.emulator.TerminalEmulator
import org.cortex.terminal.emulator.TerminalRow
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which cells of a row are shaped and drawn together as one Thai cluster. */
class ThaiClustersTest {

    private fun rowOf(text: String): TerminalRow {
        val emulator = TerminalEmulator(rows = 3, cols = 40)
        val bytes = text.toByteArray(Charsets.UTF_8)
        emulator.processInput(bytes, 0, bytes.size)
        return emulator.buffer.screen[0]
    }

    private fun rowOf(vararg texts: String): TerminalRow {
        val emulator = TerminalEmulator(rows = 3, cols = 40)
        for (text in texts) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            emulator.processInput(bytes, 0, bytes.size)
        }
        return emulator.buffer.screen[0]
    }

    @Test
    fun aConsonantWithCombiningVowelsAndTonesIsOneCell() {
        for (text in listOf("ที่", "นี่", "ปู่", "ผู้", "ฝั่ง", "กิ้")) {
            val row = rowOf(text)
            assertEquals(text, 1, ThaiClusters.spanAt(row, 0, row.cols))
            assertEquals(text, 0, ThaiClusters.startOf(row, 0, row.cols))
        }
    }

    @Test
    fun saraAmJoinsTheConsonantBeforeItInTheSameCluster() {
        for (text in listOf("กำ", "ก่ำ", "น้ำ", "ซ้ำ")) {
            val row = rowOf(text)
            assertEquals(text, 2, ThaiClusters.spanAt(row, 0, row.cols))
            assertEquals("the SARA AM cell belongs to the cluster", 0, ThaiClusters.startOf(row, 1, row.cols))
        }
    }

    @Test
    fun trailingSpacingVowelsStayWithTheirConsonant() {
        for (text in listOf("ป้า", "ฟ้า", "ปะ", "เปา", "เกาะ")) {
            val row = rowOf(text)
            assertEquals(text, text.length, ThaiClusters.spanAt(row, 0, row.cols))
        }
    }

    @Test
    fun aLeadingVowelJoinsTheConsonantAfterIt() {
        for (text in listOf("เก", "เก่ง", "แป้ง", "โต๊ะ", "ใจ")) {
            val expected = when (text) {
                "เก่ง", "แป้ง" -> 2
                else -> text.length
            }
            val row = rowOf(text)
            assertEquals(text, expected, ThaiClusters.spanAt(row, 0, row.cols))
            assertEquals(text, 0, ThaiClusters.startOf(row, 1, row.cols))
        }
    }

    @Test
    fun aFollowingConsonantStartsItsOwnCluster() {
        val row = rowOf("ฝั่ง")
        assertEquals(1, ThaiClusters.spanAt(row, 0, row.cols))
        assertEquals("ง is a separate consonant", 1, ThaiClusters.spanAt(row, 1, row.cols))
        assertEquals(1, ThaiClusters.startOf(row, 1, row.cols))

        val leading = rowOf("เก่ง")
        assertEquals(2, ThaiClusters.spanAt(leading, 0, leading.cols))
        assertEquals(2, ThaiClusters.startOf(leading, 2, leading.cols))
    }

    @Test
    fun aSpacingVowelWithoutItsConsonantIsDrawnByItself() {
        val row = rowOf("ำ", " ", "a")
        assertEquals(1, ThaiClusters.spanAt(row, 0, row.cols))
        assertEquals(1, ThaiClusters.spanAt(row, 2, row.cols))
        assertEquals(2, ThaiClusters.startOf(row, 2, row.cols))
    }
}
