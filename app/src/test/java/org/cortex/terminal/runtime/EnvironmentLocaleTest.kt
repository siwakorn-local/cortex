package org.cortex.terminal.runtime

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EnvironmentLocaleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultLocaleIsCUtf8WhenThaiLocaleIsNotInstalled() {
        val root = tempFolder.newFolder()
        File(root, "usr/lib/locale").mkdirs()
        assertEquals("C.UTF-8", Environment.localeFor(root))
    }

    @Test
    fun thaiLocaleIsUsedOnlyWhenItAlreadyExistsInTheRootfs() {
        val root = tempFolder.newFolder()
        val localeDir = File(root, "usr/lib/locale").apply { mkdirs() }
        assertEquals("C.UTF-8", Environment.localeFor(root))
        File(localeDir, "th_TH.UTF-8").mkdirs()
        assertEquals("th_TH.UTF-8", Environment.localeFor(root))
    }
}
