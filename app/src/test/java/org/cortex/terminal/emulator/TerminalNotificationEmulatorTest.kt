package org.cortex.terminal.emulator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalNotificationEmulatorTest {

    private val esc = "\u001b"
    private val st = "\u001b\\"

    private fun TerminalEmulator.feed(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        processInput(bytes, 0, bytes.size)
    }

    @Test
    fun osc99QueryGetsResponseAndNotificationsAreDispatched() {
        val e = TerminalEmulator(rows = 5, cols = 80)
        val replies = mutableListOf<String>()
        val shown = mutableListOf<List<Any>>()
        val closed = mutableListOf<String>()
        e.onSendResponse = { replies.add(it) }
        e.onNotification = { id, title, body, sound, urgency -> shown.add(listOf(id, title, body, sound, urgency)) }
        e.onNotificationClose = { closed.add(it) }

        e.feed("${esc}]99;i=opentui-notifications:p=?;$st")
        assertEquals(1, replies.size)
        assertTrue(replies[0].startsWith("${esc}]99;i=opentui-notifications:p=?;"))
        assertTrue(replies[0].contains("p=title,body"))

        e.feed("${esc}]99;i=job7:p=title:d=0;Build$st")
        assertEquals(0, shown.size)
        e.feed("${esc}]99;i=job7:p=body:d=1;done$st")
        assertEquals(listOf(listOf("job7", "Build", "done", "system", 1)), shown)

        e.feed("${esc}]99;i=job7:p=close;$st")
        assertEquals(listOf("job7"), closed)
    }

    @Test
    fun osc9And777BecomeNotificationsButConEmuProgressIsIgnored() {
        val e = TerminalEmulator(rows = 5, cols = 80)
        val shown = mutableListOf<String>()
        e.onNotification = { _, title, body, _, _ -> shown.add("$title|$body") }

        e.feed("${esc}]9;9;4;1;50$st")
        e.feed("${esc}]9;Build finished$st")
        e.feed("${esc}]777;notify;Title;Body$st")
        assertEquals(listOf("Terminal|Build finished", "Title|Body"), shown)
    }

    @Test
    fun belInvokesBellCallbackAndControlStringsDoNotLeakText() {
        val e = TerminalEmulator(rows = 5, cols = 80)
        var bells = 0
        e.onBell = { bells++ }
        e.feed("A\u0007B${esc}_Gnot-an-image$st" + "C${esc}Pnot-sixel$st" + "D")
        assertEquals(1, bells)
        assertEquals("ABCD", e.buffer.screen[e.buffer.cursorRow].getText())
    }
}
