package org.cortex.terminal.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalInputTest {

    @Test
    fun emptyTextSendsNothing() {
        assertNull(ExternalInput.payload("", null) { it })
        assertNull(ExternalInput.payload("", { it }) { it })
    }

    @Test
    fun withoutBracketedPasteTheTextIsFlattenedWithoutPressingEnter() {
        val raw = "echo หนึ่ง\nrm -rf /\u000f"
        val out = ExternalInput.payload(raw, null) { s ->
            s.replace(Regex("[\r\n]+"), " ").filter { it >= ' ' }
        }
        assertEquals("echo หนึ่ง rm -rf /", out)
        assertTrue(ExternalInput.hasLineBreak(raw))
        assertFalse(out!!.any { it == '\n' || it == '\r' })
    }

    @Test
    fun bracketedPasteKeepsMultilineTextInsideTheBrackets() {
        val raw = "ภาษาไทย\nบรรทัดสอง"
        val out = ExternalInput.payload(raw, { "\u001b[200~" + it.replace("\n", "\r") + "\u001b[201~" }) { it }
        assertEquals("\u001b[200~ภาษาไทย\rบรรทัดสอง\u001b[201~", out)
        assertTrue(ExternalInput.hasLineBreak(raw))
    }

    @Test
    fun singleLineThaiTextIsSentAsItIs() {
        assertEquals("ภาษาไทย", ExternalInput.payload("ภาษาไทย", null) { it })
        assertFalse(ExternalInput.hasLineBreak("ภาษาไทย"))
    }
}
