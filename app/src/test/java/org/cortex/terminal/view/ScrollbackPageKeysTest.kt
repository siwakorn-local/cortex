package org.cortex.terminal.view

import androidx.appcompat.app.AppCompatActivity
import org.cortex.terminal.R
import org.cortex.terminal.emulator.TerminalColor
import org.cortex.terminal.session.TerminalSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** PageUp/PageDown browse local scrollback instead of sending keys to the main-screen shell. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScrollbackPageKeysTest {
    private lateinit var view: TerminalView
    private lateinit var session: TerminalSession
    private val sent = ByteArrayOutputStream()

    @Before
    fun setUp() {
        TerminalColor.applyTheme("catppuccin")
        Chrome.apply(TerminalColor.SCHEMES.getValue("catppuccin"))
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).create().get()
        activity.setTheme(R.style.Theme_Cortex)
        session = TerminalSession(activity).apply {
            markRunningForTest(true)
            testOutputObserver = { bytes -> sent.write(bytes) }
        }
        view = TerminalView(activity)
        view.session = session
        val width = android.view.View.MeasureSpec.makeMeasureSpec(800, android.view.View.MeasureSpec.EXACTLY)
        val height = android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY)
        view.measure(width, height)
        view.layout(0, 0, 800, 600)
    }

    private fun feed(text: String) {
        val bytes = text.toByteArray()
        session.emulator.processInput(bytes, 0, bytes.size)
    }

    @Test
    fun pageUpConsumesWithoutSendingAndPageDownReturnsToPrompt() {
        feed((1..200).joinToString("\r\n") { "line $it" })
        sent.reset()
        assertTrue(view.scrollScrollbackPage(up = true))
        assertTrue(view.scrollOffset > 0)
        assertTrue("main-screen PageUp must not reach the shell", sent.size() == 0)

        var guard = 0
        while (view.scrollOffset > 0 && guard++ < 100) {
            assertTrue(view.scrollScrollbackPage(up = false))
        }
        assertEquals(0, view.scrollOffset)
        // At either end the key is still consumed, never turned into ESC[5~/ESC[6~ for the shell.
        assertTrue(view.scrollScrollbackPage(up = false))
        assertEquals("no xterm PageDown sequence may reach the shell", 0, sent.size())
    }

    @Test
    fun fullScreenAndMouseTrackingProgramsStillReceivePageKeys() {
        feed("\u001b[?1049h")
        assertFalse(view.scrollScrollbackPage(up = true))
        feed("\u001b[?1049l\u001b[?1000h")
        assertFalse(view.scrollScrollbackPage(up = false))
    }
}
