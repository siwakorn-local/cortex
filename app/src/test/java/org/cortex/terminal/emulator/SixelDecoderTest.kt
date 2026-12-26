package org.cortex.terminal.emulator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SixelDecoderTest {

    @Test
    fun decodesRgbRegistersAndSixelBands() {
        // Red register 0, green register 1. Two red columns (repeat 2) fill the first 6-pixel band;
        // after '-' a green bit in row 0 of the next band is drawn.
        val data = "#0;2;100;0;0#1;2;0;100;0!2~-#1!2@"
        val image = SixelDecoder.decode(data)!!
        assertEquals(2, image.width)
        assertEquals(12, image.height)
        assertEquals(0xffff0000.toInt(), image.pixels[0])
        assertEquals(0xffff0000.toInt(), image.pixels[1])
        assertEquals(0xffff0000.toInt(), image.pixels[6 * 2])
        assertEquals(0xff00ff00.toInt(), image.pixels[6 * 2 + 0])
        // row 1 of the second band is empty
        assertEquals(0, image.pixels[7 * 2 + 0])
    }

    @Test
    fun respectsRasterAttributesAndEmptyPixels() {
        val image = SixelDecoder.decode("\"1;1;3;9#0;2;0;0;100#")!!
        assertEquals(3, image.width)
        assertEquals(9, image.height)
        assertEquals(0xff0000ff.toInt(), image.pixels.first())
    }

    @Test
    fun rejectsEmptyOrOversizedInputs() {
        assertNull(SixelDecoder.decode(""))
        assertNull(SixelDecoder.decode("!!!~", maxDimension = 2, maxPixels = 4))
        val image = SixelDecoder.decode("!10000~", maxDimension = 8, maxPixels = 1000)
        assertTrue(image == null || image.width <= 8)
    }
}
