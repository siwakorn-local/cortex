package org.cortex.terminal.emulator

/**
 * Decodes the Sixel bitmap language used by DCS ... q sequences. Pure Kotlin (no Android classes)
 * so the decoder can be unit tested on the JVM; the caller turns the ARGB pixels into a Bitmap.
 *
 * Supports raster attributes, RGB and HLS colour registers, colour selection, repeat introducers,
 * carriage return (`$`) and sixel line feed (`-`). Output dimensions and pixel count are bounded so
 * a malicious sequence cannot exhaust memory.
 */
internal object SixelDecoder {
    class Image(val width: Int, val height: Int, val pixels: IntArray)

    private const val MAX_REGISTERS = 4096

    fun decode(data: String, maxDimension: Int = 4096, maxPixels: Int = 4_000_000): Image? {
        if (data.isEmpty() || maxDimension <= 0 || maxPixels <= 0) return null
        val dimLimit = maxDimension.coerceAtMost(8192)
        val pixelLimit = maxPixels.coerceAtMost(64_000_000)

        var buf = IntArray(0)
        var allocW = 0
        var allocH = 0
        var maxX = 0
        var maxY = 0
        var declaredW = 0
        var declaredH = 0
        var x = 0
        var y = 0
        var selected = 0
        val palette = HashMap<Int, Int>()

        fun ensure(w: Int, h: Int) {
            if (w <= allocW && h <= allocH) return
            val nw = maxOf(allocW, w.coerceAtMost(dimLimit)).coerceAtLeast(1)
            val nh = maxOf(allocH, h.coerceAtMost(dimLimit)).coerceAtLeast(1)
            val n = IntArray(nw * nh)
            for (row in 0 until allocH) {
                System.arraycopy(buf, row * allocW, n, row * nw, allocW)
            }
            buf = n
            allocW = nw
            allocH = nh
        }

        fun setPixel(px: Int, py: Int, color: Int) {
            if (px < 0 || py < 0 || px >= dimLimit || py >= dimLimit) return
            if (px.toLong() * dimLimit + py >= pixelLimit) return
            ensure(px + 1, py + 1)
            buf[py * allocW + px] = color
            if (px + 1 > maxX) maxX = px + 1
            if (py + 1 > maxY) maxY = py + 1
        }

        fun drawSixel(code: Int) {
            val bits = code - 63
            val color = palette[selected] ?: 0xffffffff.toInt()
            for (bit in 0 until 6) {
                if ((bits and (1 shl bit)) != 0) setPixel(x, y + bit, color)
            }
            x++
        }

        var i = 0
        while (i < data.length) {
            val c = data[i]
            when {
                c == '"' -> {
                    val r = readParams(data, i + 1)
                    val p = r.first
                    if (p.size >= 4) {
                        if (p[2] > 0) declaredW = p[2].coerceAtMost(dimLimit)
                        if (p[3] > 0) declaredH = p[3].coerceAtMost(dimLimit)
                    }
                    i = r.second
                    continue
                }
                c == '#' -> {
                    val r = readParams(data, i + 1)
                    val p = r.first
                    if (p.isNotEmpty()) {
                        val reg = p[0]
                        selected = reg
                        if (reg in 0 until MAX_REGISTERS && p.size >= 5) {
                            when (p[1]) {
                                2 -> {
                                    val red = (p[2].coerceIn(0, 100) * 255 + 50) / 100
                                    val green = (p[3].coerceIn(0, 100) * 255 + 50) / 100
                                    val blue = (p[4].coerceIn(0, 100) * 255 + 50) / 100
                                    palette[reg] = (0xff shl 24) or (red shl 16) or (green shl 8) or blue
                                }
                                1 -> palette[reg] = hlsToArgb(p[2], p[3], p[4])
                            }
                        }
                    }
                    i = r.second
                    continue
                }
                c == '!' -> {
                    val r = readParams(data, i + 1)
                    val repeat = (r.first.firstOrNull() ?: 1).coerceIn(1, 10000)
                    i = r.second
                    if (i < data.length) {
                        val ch = data[i]
                        if (ch in '?'..'~') {
                            repeat(repeat) { drawSixel(ch.code) }
                            i++
                        }
                    }
                    continue
                }
                c == '$' -> {
                    x = 0
                    i++
                }
                c == '-' -> {
                    x = 0
                    y += 6
                    i++
                }
                c in '?'..'~' -> {
                    drawSixel(c.code)
                    i++
                }
                else -> i++ // whitespace and unknown characters
            }
        }

        val width = maxOf(maxX, declaredW)
        val height = maxOf(maxY, declaredH)
        if (width <= 0 || height <= 0) return null
        if (width.toLong() * height > pixelLimit) return null
        val out = IntArray(width * height)
        val cw = minOf(width, allocW)
        val ch = minOf(height, allocH)
        for (row in 0 until ch) {
            System.arraycopy(buf, row * allocW, out, row * width, cw)
        }
        return Image(width, height, out)
    }

    private fun readParams(s: String, start: Int): Pair<List<Int>, Int> {
        val out = ArrayList<Int>()
        var i = start
        var value = 0
        var has = false
        while (i < s.length) {
            val c = s[i]
            if (c in '0'..'9') {
                value = (value * 10 + (c - '0')).coerceAtMost(1_000_000)
                has = true
                i++
            } else if (c == ';') {
                out.add(if (has) value else 0)
                value = 0
                has = false
                i++
            } else {
                break
            }
        }
        if (has) out.add(value)
        return Pair(out, i)
    }

    /** HLS as used by Sixel: hue 0..360, lightness and saturation 0..100. */
    private fun hlsToArgb(h: Int, l: Int, s: Int): Int {
        val hue = ((h % 360 + 360) % 360) / 360f
        val light = l.coerceIn(0, 100) / 100f
        val sat = s.coerceIn(0, 100) / 100f
        val q = if (light < 0.5f) light * (1 + sat) else light + sat - light * sat
        val p = 2 * light - q
        fun channel(t0: Float): Int {
            var t = t0
            if (t < 0f) t += 1f
            if (t > 1f) t -= 1f
            val v = when {
                t < 1f / 6f -> p + (q - p) * 6 * t
                t < 1f / 2f -> q
                t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6
                else -> p
            }
            return Math.round(v * 255f).coerceIn(0, 255)
        }
        return (0xff shl 24) or (channel(hue + 1f / 3f) shl 16) or (channel(hue) shl 8) or channel(hue - 1f / 3f)
    }
}
