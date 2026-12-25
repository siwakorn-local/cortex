package org.cortex.terminal.view

import org.cortex.terminal.emulator.TerminalRow

/**
 * The cells of one Thai cluster, which have to be shaped and drawn together so the vowels and tone
 * marks are placed on their consonant instead of in separate cells. A cluster keeps the cells the
 * terminal gives its characters: SARA AM and the other spacing vowels still take their cells, they
 * are only drawn in the same call as the consonant before them.
 */
internal object ThaiClusters {

    /** How far back [startOf] looks for the beginning of a cluster. */
    private const val MAX_CLUSTER_CELLS = 8

    const val SARA_AM = 0x0E33
    private const val SARA_A = 0x0E30
    private const val SARA_AA = 0x0E32
    private const val LAKKHANGYAO = 0x0E45

    fun isThai(cp: Int): Boolean = cp in 0x0E00..0x0E7F

    private fun isLeadingVowel(cp: Int): Boolean = cp in 0x0E40..0x0E44

    private fun isConsonant(cp: Int): Boolean = cp in 0x0E01..0x0E2E

    /** Spacing vowels written after the consonant: ะ, า, ำ and ๅ. */
    private fun isTrailingVowel(cp: Int): Boolean =
        cp == SARA_A || cp == SARA_AA || cp == SARA_AM || cp == LAKKHANGYAO

    private fun codeAt(row: TerminalRow, col: Int, end: Int): Int =
        if (col in 0 until end) row.chars[col].code else -1

    /**
     * How many cells the Thai cluster starting at [start] covers, within the first [limit] cells of
     * the row. A non-Thai cell, or a Thai character without a following consonant/vowel to join,
     * covers one cell of its own.
     */
    fun spanAt(row: TerminalRow, start: Int, limit: Int): Int {
        val end = minOf(row.cols, limit)
        if (start !in 0 until end) return 1
        val first = row.chars[start].code
        if (!isThai(first)) return 1

        if (isLeadingVowel(first)) {
            val base = start + 1
            if (base >= end || !isConsonant(codeAt(row, base, end))) return 1
            var after = base + 1
            while (after < end && isTrailingVowel(codeAt(row, after, end))) after++
            return after - start
        }

        if (isConsonant(first)) {
            var after = start + 1
            while (after < end && isTrailingVowel(codeAt(row, after, end))) after++
            return after - start
        }

        return 1
    }

    /**
     * The first cell of the cluster that contains [col], within the first [limit] cells of the row.
     * The cell itself when no multi-cell cluster covers it.
     */
    fun startOf(row: TerminalRow, col: Int, limit: Int): Int {
        val end = minOf(row.cols, limit)
        if (col !in 0 until end) return col
        val earliest = maxOf(0, col - MAX_CLUSTER_CELLS + 1)
        for (start in earliest..col) {
            val span = spanAt(row, start, end)
            if (span > 1 && col < start + span) return start
        }
        return col
    }
}
