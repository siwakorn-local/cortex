package org.cortex.terminal.view

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExtraKeysConfigTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun blankSaveRestoresDefaultAndMissingFileReadsEmpty() {
        val config = ExtraKeysConfig(temp.root)
        assertEquals("", config.currentText())
        assertNull(config.loadIfChanged()?.error)
        assertTrue(config.loadIfChanged() == null)

        assertNull(config.save("CTRL_P CTRL_N\n"))
        assertEquals("CTRL_P CTRL_N\n", config.currentText())
        val loaded = config.loadIfChanged()
        assertNotNull(loaded)
        assertNull(loaded!!.error)
        assertEquals(listOf("^P", "^N"), loaded.rows.single().map { it.label })

        assertNull(config.save("   \n"))
        assertTrue(!File(temp.root, ".cortex/keys").exists())
        assertEquals("", config.currentText())
        val restored = config.loadIfChanged()!!
        assertNull(restored.error)
        assertEquals(ExtraKeysLayout.DEFAULT_ROWS, restored.rows)
    }

    @Test
    fun invalidTextIsNotWrittenAndTheErrorIsReturned() {
        val config = ExtraKeysConfig(temp.root)
        val error = config.save("ESC\nNOT_A_KEY\n")
        assertNotNull(error)
        assertTrue(error!!.contains("line 2"))
        assertTrue(error.contains("unknown key NOT_A_KEY"))
        assertTrue("an invalid edit must leave no file behind", !config.file.exists())
    }
}
