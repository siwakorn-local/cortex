package org.cortex.terminal.emulator

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.ByteArrayOutputStream

/**
 * Native inline graphics state for a terminal session.
 *
 * Understands the Kitty graphics protocol (APC _G ... ST), Sixel (DCS ... q ... ST) and iTerm2
 * inline images (OSC 1337;File=...). Decoded bitmaps live here and are painted by TerminalView as a
 * layer inside the existing Canvas pipeline, so images clip, scroll and move with the text grid
 * without a second rendering surface. A bounded memory/image cache evicts old images and their
 * placements; reset/close releases every bitmap.
 */
class TerminalGraphics {
    class Config(
        val enabled: Boolean = true,
        val maxDimension: Int = 4096,
        val maxMemoryBytes: Long = 32L * 1024 * 1024,
        val maxImages: Int = 64,
        /** auto, kitty, sixel or iterm2: auto accepts every protocol this build decodes. */
        val preferredProtocol: String = "auto"
    )

    private data class Placement(
        val imageId: Int,
        val placementId: Int,
        val col: Int,
        val anchorRow: Int,
        val altScreen: Boolean,
        val cols: Int,
        val rows: Int
    )

    class RenderItem(
        val bitmap: Bitmap,
        val col: Int,
        val drawRow: Int,
        val cols: Int,
        val rows: Int
    )

    @Volatile
    var config = Config()

    private val images = LinkedHashMap<Int, Bitmap>()
    private val placements = ArrayList<Placement>()
    private val pendingKitty = HashMap<Int, ByteArrayOutputStream>()
    private var nextImageId = 1
    private var nextPlacementId = 1
    private var memoryBytes = 0L

    /** Replies (e.g. Kitty query responses) go through the session's PTY writer. */
    var onResponse: ((String) -> Unit)? = null

    @Synchronized
    fun clear() {
        for (bitmap in images.values) {
            try { bitmap.recycle() } catch (_: Exception) {}
        }
        images.clear()
        placements.clear()
        pendingKitty.clear()
        memoryBytes = 0L
    }

    @Synchronized
    fun accepts(protocol: String): Boolean {
        val preferred = config.preferredProtocol
        return preferred == "auto" || preferred == protocol
    }

    @Synchronized
    fun clearAlternateScreen() {
        placements.removeAll { it.altScreen }
    }

    @Synchronized
    fun imageCount(): Int = images.size

    @Synchronized
    fun placementCount(): Int = placements.size

    @Synchronized
    fun memoryBytes(): Long = memoryBytes

    /** Unit-test seam: installs an already decoded bitmap as image [id]. */
    internal fun putBitmap(id: Int, bitmap: Bitmap) {
        storeImage(if (id > 0) id else nextImageId++, bitmap)
    }

    /** Kitty APC payload starts with `G` (the APC prefix has already been consumed). */
    @Synchronized
    fun handleKitty(
        raw: String,
        isAlternate: Boolean,
        anchorAbsoluteRow: Int,
        cursorRow: Int,
        cursorCol: Int
    ) {
        if (!config.enabled || !accepts("kitty") || raw.length < 2 || raw[0] != 'G') return
        val body = raw.substring(1)
        val sep = body.indexOf(';')
        val controlText = if (sep >= 0) body.substring(0, sep) else body
        val payload = if (sep >= 0) body.substring(sep + 1) else ""
        val controls = HashMap<Char, String>()
        for (part in controlText.split(',')) {
            val eq = part.indexOf('=')
            if (eq == 1) controls[part[0]] = part.substring(eq + 1)
        }
        val action = controls['a'] ?: "T"
        val format = controls['f']
        val transmission = controls['t']
        val columns = controls['c']?.toIntOrNull() ?: 0
        val rows = controls['r']?.toIntOrNull() ?: 0
        val pixelWidth = controls['s']?.toIntOrNull() ?: 0
        val pixelHeight = controls['v']?.toIntOrNull() ?: 0
        val placementId = controls['p']?.toIntOrNull() ?: 0
        val requestedId = controls['i']?.toIntOrNull() ?: 0
        val more = controls['m'] == "1"
        val quiet = controls['q'] == "1" || controls['q'] == "2"

        if (action == "q") {
            if (!quiet) onResponse?.invoke("\u001b_Gi=$requestedId;OK\u001b\\")
            return
        }
        if (action == "d") {
            val mode = controls['d'] ?: "a"
            when (mode) {
                "A", "a" -> clear()
                "I", "i" -> deleteImage(requestedId)
                "P", "p" -> deletePlacement(placementId)
            }
            return
        }

        if (action == "p") {
            val id = requestedId
            if (id > 0 && images.containsKey(id)) {
                place(id, placementId, columns, rows, isAlternate, anchorAbsoluteRow, cursorRow, cursorCol)
            }
            return
        }
        if (action != "T" && action != "t") return
        // Only direct data (t=d, the default). Files and shared-memory names are not read.
        if (transmission != null && transmission != "d") return
        val rawRgb = format == null || format == "32" || format == "24"
        if (!rawRgb && format != "100") return

        val chunkKey = if (requestedId > 0) requestedId else 0
        // Kitty chunks are separate Base64 streams (each padded), so decode each chunk and
        // accumulate bytes rather than concatenating their Base64 text.
        val chunk = Base64Lenient.decode(payload, MAX_IMAGE_BYTES) ?: run {
            pendingKitty.remove(chunkKey)
            return
        }
        val buffer = pendingKitty.getOrPut(chunkKey) { ByteArrayOutputStream() }
        if (buffer.size() + chunk.size > MAX_IMAGE_BYTES) {
            pendingKitty.remove(chunkKey)
            return
        }
        buffer.write(chunk)
        if (more) return
        pendingKitty.remove(chunkKey)

        val data = buffer.toByteArray()
        if (data.isEmpty()) return
        val bitmap = if (rawRgb) decodeRawBitmap(data, pixelWidth, pixelHeight, format == "24") else decodeBitmap(data)
        bitmap ?: return
        val id = if (requestedId > 0) requestedId else nextImageId++
        if (id >= nextImageId) nextImageId = id + 1
        storeImage(id, bitmap)
        if (action == "T") {
            place(id, placementId, columns, rows, isAlternate, anchorAbsoluteRow, cursorRow, cursorCol)
        }
    }

    private fun place(
        imageId: Int,
        placementId: Int,
        columns: Int,
        rows: Int,
        isAlternate: Boolean,
        anchorAbsoluteRow: Int,
        cursorRow: Int,
        cursorCol: Int
    ) {
        val bitmap = images[imageId] ?: return
        val c = if (columns > 0) columns.coerceAtMost(1000) else ((bitmap.width + FALLBACK_CELL_W - 1) / FALLBACK_CELL_W).coerceAtLeast(1)
        val r = if (rows > 0) rows.coerceAtMost(1000) else ((bitmap.height + FALLBACK_CELL_H - 1) / FALLBACK_CELL_H).coerceAtLeast(1)
        val pid = if (placementId > 0) placementId else nextPlacementId++
        if (placementId >= nextPlacementId) nextPlacementId = placementId + 1
        placements.removeAll { it.imageId == imageId && it.placementId == pid }
        if (placements.size >= MAX_PLACEMENTS) placements.removeAt(0)
        placements.add(
            Placement(
                imageId = imageId,
                placementId = pid,
                col = cursorCol.coerceAtLeast(0),
                anchorRow = if (isAlternate) cursorRow else anchorAbsoluteRow,
                altScreen = isAlternate,
                cols = c,
                rows = r
            )
        )
    }

    /** Sixel DCS payload (everything after the DCS introducer and before ST). */
    @Synchronized
    fun handleSixel(
        raw: String,
        isAlternate: Boolean,
        anchorAbsoluteRow: Int,
        cursorRow: Int,
        cursorCol: Int
    ) {
        if (!config.enabled || !accepts("sixel") || raw.isEmpty()) return
        // DCS private parameters and intermediate bytes up to the final 'q'.
        var q = -1
        for (i in raw.indices) {
            val c = raw[i]
            if (c == 'q') {
                q = i
                break
            }
            if (!(c in '0'..'9' || c == ';' || c == '?' || c == '<' || c == '=' || c == '>' || c == ':')) return
        }
        if (q < 0) return
        val payload = raw.substring(q + 1)
        if (payload.length > MAX_SIXEL_CHARS) return
        val maxPixels = (config.maxMemoryBytes / 4).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val image = SixelDecoder.decode(payload, config.maxDimension, maxPixels) ?: return
        val bitmap = try {
            Bitmap.createBitmap(image.pixels, image.width, image.height, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            Log.w(TAG, "Sixel bitmap failed: ${e.message}")
            null
        } ?: return
        val id = nextImageId++
        storeImage(id, bitmap)
        place(id, 0, 0, 0, isAlternate, anchorAbsoluteRow, cursorRow, cursorCol)
    }

    /** iTerm2 OSC 1337 ; File=... payload. */
    @Synchronized
    fun handleIterm2(
        arg: String,
        isAlternate: Boolean,
        anchorAbsoluteRow: Int,
        cursorRow: Int,
        cursorCol: Int
    ) {
        if (!config.enabled || !accepts("iterm2") || !arg.startsWith("File=")) return
        val colon = arg.indexOf(':', 5)
        if (colon < 0) return
        val metadata = arg.substring(5, colon)
        val inline = metadata.split(';').any { it == "inline=1" || it == "inline=true" }
        if (!inline) return
        val data = Base64Lenient.decode(arg.substring(colon + 1), MAX_IMAGE_BYTES) ?: return
        val bitmap = decodeBitmap(data) ?: return
        val id = nextImageId++
        storeImage(id, bitmap)
        var c = 0
        var r = 0
        for (part in metadata.split(';')) {
            when {
                part.startsWith("width=") -> part.substring(6).removeSuffix("px").toIntOrNull()?.let { if (it > 0) c = ((it + FALLBACK_CELL_W - 1) / FALLBACK_CELL_W).coerceAtLeast(1) }
                part.startsWith("height=") -> part.substring(7).removeSuffix("px").toIntOrNull()?.let { if (it > 0) r = ((it + FALLBACK_CELL_H - 1) / FALLBACK_CELL_H).coerceAtLeast(1) }
            }
        }
        place(id, 0, c, r, isAlternate, anchorAbsoluteRow, cursorRow, cursorCol)
    }

    /**
     * Placements that intersect the visible screen at the current scroll position. The caller paints
     * them after text; the view clips the image layer to the terminal grid.
     */
    @Synchronized
    fun visiblePlacements(historySize: Int, scrollOffset: Int, isAlternate: Boolean, rows: Int): List<RenderItem> {
        if (placements.isEmpty() || images.isEmpty()) return emptyList()
        val out = ArrayList<RenderItem>(placements.size)
        for (p in placements) {
            if (p.altScreen != isAlternate) continue
            val drawRow = if (isAlternate) p.anchorRow else p.anchorRow - historySize + scrollOffset
            if (drawRow >= rows || drawRow + p.rows <= 0) continue
            val bmp = images[p.imageId] ?: continue
            out.add(RenderItem(bmp, p.col, drawRow, p.cols, p.rows))
        }
        return out
    }


    /** Kitty f=24 (RGB) and f=32 (RGBA) direct pixel payloads, as emitted by chafa. */
    private fun decodeRawBitmap(data: ByteArray, width: Int, height: Int, rgb: Boolean): Bitmap? {
        val maxDim = config.maxDimension.coerceIn(64, 8192)
        if (width <= 0 || height <= 0 || width > maxDim || height > maxDim) return null
        val channels = if (rgb) 3 else 4
        val pixels = width.toLong() * height.toLong()
        if (pixels * 4 > config.maxMemoryBytes || pixels * channels > data.size) return null
        val colors = IntArray(pixels.toInt())
        var p = 0
        for (i in colors.indices) {
            val r = data[p].toInt() and 0xff
            val g = data[p + 1].toInt() and 0xff
            val b = data[p + 2].toInt() and 0xff
            val a = if (rgb) 0xff else data[p + 3].toInt() and 0xff
            colors[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            p += channels
        }
        return try {
            Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            Log.w(TAG, "Kitty pixel bitmap failed: ${e.message}")
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun decodeBitmap(data: ByteArray): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            val ow = bounds.outWidth
            val oh = bounds.outHeight
            if (ow <= 0 || oh <= 0) return null
            val limit = config.maxDimension.coerceIn(64, 8192)
            var sample = 1
            while (ow / sample > limit || oh / sample > limit) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size, opts) ?: return null
            if (bitmap.byteCount.toLong() > config.maxMemoryBytes) {
                bitmap.recycle()
                return null
            }
            bitmap
        } catch (e: Exception) {
            Log.w(TAG, "Image decode failed: ${e.message}")
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Image decode out of memory")
            null
        }
    }

    private fun storeImage(id: Int, bitmap: Bitmap) {
        images.remove(id)?.let { old ->
            memoryBytes = (memoryBytes - old.byteCount.toLong()).coerceAtLeast(0L)
            // Replacing an image keeps placements pointing at the same id.
        }
        val bytes = bitmap.byteCount.toLong()
        if (bytes > config.maxMemoryBytes) {
            bitmap.recycle()
            return
        }
        val maxImages = config.maxImages.coerceAtLeast(1)
        while (images.isNotEmpty() && (memoryBytes + bytes > config.maxMemoryBytes || images.size >= maxImages)) {
            evictOldest()
        }
        if (memoryBytes + bytes > config.maxMemoryBytes || images.size >= maxImages) {
            bitmap.recycle()
            return
        }
        images[id] = bitmap
        memoryBytes += bytes
    }

    private fun evictOldest() {
        val it = images.entries.iterator()
        if (!it.hasNext()) return
        val e = it.next()
        it.remove()
        memoryBytes = (memoryBytes - e.value.byteCount.toLong()).coerceAtLeast(0L)
        val gone = e.key
        val before = placements.size
        placements.removeAll { it.imageId == gone }
        if (placements.size != before) {
            // Placements are merely dropped; no terminal damage is needed.
        }
        e.value.recycle()
    }

    private fun deleteImage(id: Int) {
        val bmp = images.remove(id) ?: return
        memoryBytes = (memoryBytes - bmp.byteCount.toLong()).coerceAtLeast(0L)
        placements.removeAll { it.imageId == id }
        bmp.recycle()
    }

    private fun deletePlacement(id: Int) {
        placements.removeAll { it.placementId == id }
    }

    companion object {
        private const val TAG = "TerminalGraphics"
        const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
        const val MAX_KITTY_BASE64_CHARS = 24 * 1024 * 1024
        const val MAX_SIXEL_CHARS = 24 * 1024 * 1024
        const val MAX_PLACEMENTS = 512
        private const val FALLBACK_CELL_W = 8
        private const val FALLBACK_CELL_H = 16
    }
}
