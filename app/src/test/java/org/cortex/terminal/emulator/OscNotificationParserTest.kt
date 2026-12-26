package org.cortex.terminal.emulator

import java.nio.charset.StandardCharsets
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OscNotificationParserTest {

    @Test
    fun answersOpenTuiCapabilityQueryWithSanitisedId() {
        val parser = OscNotificationParser()
        val actions = parser.parse("i=opentui-notifications:p=?;")
        assertEquals(listOf(OscNotificationParser.Action.Query("opentui-notifications")), actions)
        val response = parser.queryResponse("opentui-notifications")
        assertTrue(response.startsWith("\u001b]99;i=opentui-notifications:p=?;"))
        assertTrue(response.contains("p=title,body"))
        assertTrue(response.contains("s=system,silent"))
        assertFalse(response.contains("w=1"))
        val badId = (parser.parse("i=bad:id!$:p=?;").first() as OscNotificationParser.Action.Query).id
        assertEquals("bad", badId)
    }

    @Test
    fun accumulatesTitleAndBodyUntilDone() {
        val parser = OscNotificationParser()
        assertTrue(parser.parse("i=job1:d=0;Build").isEmpty())
        val actions = parser.parse("i=job1:p=body:d=1;all green")
        assertEquals(
            listOf(OscNotificationParser.Action.Show("job1", "Build", "all green", "system", 1)),
            actions
        )
        val alive = parser.parse("i=probe:p=alive;").first() as OscNotificationParser.Action.Alive
        assertEquals(listOf("job1"), alive.alive)
    }

    @Test
    fun decodesBase64TitleBodyAndSoundName() {
        val parser = OscNotificationParser()
        val title = Base64.getEncoder().encodeToString("เสร็จแล้ว".toByteArray(StandardCharsets.UTF_8))
        val body = Base64.getEncoder().encodeToString("งานเสร็จ".toByteArray(StandardCharsets.UTF_8))
        val chime = Base64.getEncoder().encodeToString("chime".toByteArray(StandardCharsets.UTF_8))
        assertTrue(parser.parse("i=job2:p=title:e=1:d=0;$title").isEmpty())
        val shown = parser.parse("i=job2:p=body:e=1:d=1:s=$chime;$body")
        val expected = OscNotificationParser.Action.Show("job2", "เสร็จแล้ว", "งานเสร็จ", "chime", 1)
        assertEquals(listOf(expected), shown)
        assertEquals(OscNotificationParser.Action.Close("job2"), parser.parse("i=job2:p=close;").first())
        assertTrue(parser.parse("i=probe:p=alive;").first().let { (it as OscNotificationParser.Action.Alive).alive.isEmpty() })
    }

    @Test
    fun usesBodyAsTitleWhenNoTitle() {
        val parser = OscNotificationParser()
        val show = parser.parse("i=x:p=body;Only body").first() as OscNotificationParser.Action.Show
        assertEquals("Only body", show.title)
        assertEquals("", show.body)
    }

    @Test
    fun findsStandardSound() {
        val parser = OscNotificationParser()
        val silent = Base64.getEncoder().encodeToString("silent".toByteArray(StandardCharsets.UTF_8))
        val show = parser.parse("i=snd:p=title:s=$silent:e=0;Hi").first() as OscNotificationParser.Action.Show
        assertEquals("silent", show.sound)
    }
}
