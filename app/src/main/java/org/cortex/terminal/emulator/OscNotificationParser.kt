package org.cortex.terminal.emulator

import java.nio.charset.StandardCharsets

/**
 * Parser for the Kitty desktop-notification protocol (OSC 99). OpenCode's OpenTUI client probes
 * this protocol (`i=...:p=?`) before enabling notifications, then sends title/body chunks that
 * may be Base64 encoded and terminate with `d=1`. Kept pure so it is unit-testable.
 */
internal class OscNotificationParser {
    sealed class Action {
        data class Query(val id: String) : Action()
        data class Alive(val id: String, val alive: List<String>) : Action()
        data class Close(val id: String) : Action()
        data class Show(
            val id: String,
            val title: String,
            val body: String,
            val sound: String,
            val urgency: Int
        ) : Action()
    }

    private class Pending(var title: StringBuilder = StringBuilder(), var body: StringBuilder = StringBuilder())

    private val pending = LinkedHashMap<String, Pending>()
    private val shown = LinkedHashSet<String>()
    private var sequence = 0

    /** [arg] is everything after `OSC 99;`, i.e. `metadata;payload`. */
    fun parse(arg: String): List<Action> {
        val sep = arg.indexOf(';')
        val meta = if (sep >= 0) arg.substring(0, sep) else arg
        val payload = if (sep >= 0) arg.substring(sep + 1) else ""
        val keys = HashMap<Char, String>()
        for (part in meta.split(':')) {
            val eq = part.indexOf('=')
            if (eq == 1) keys[part[0]] = part.substring(eq + 1)
        }
        val rawId = keys['i']
        val id = sanitizeId(rawId)
        val type = keys['p'] ?: "title"
        val encoded = keys['e'] == "1"
        val done = keys['d'] != "0"
        val soundKey = keys['s'] ?: "system"
        val decodedSound = decode(soundKey, true)
        val sound = if (decodedSound.isNotBlank() && decodedSound.all { it.code in 0x20..0x7e }) decodedSound else soundKey
        val urgency = keys['u']?.toIntOrNull()?.coerceIn(0, 2) ?: 1

        return when (type) {
            "?" -> listOf(Action.Query(id))
            "alive" -> listOf(Action.Alive(id, shown.toList()))
            "close" -> {
                pending.remove(id)
                shown.remove(id)
                listOf(Action.Close(id))
            }
            "title", "body" -> {
                val text = decode(payload, encoded).take(MAX_TEXT_CHARS)
                if (text.isEmpty()) return emptyList()
                val item = pending.getOrPut(id) { Pending() }
                if (type == "title") item.title.append(text) else item.body.append(text)
                if (!done) return emptyList()
                pending.remove(id)
                val title = item.title.toString().trim()
                val body = item.body.toString().trim()
                if (title.isEmpty() && body.isEmpty()) return emptyList()
                val finalTitle = title.ifEmpty { body }
                val finalBody = if (title.isEmpty()) "" else body
                shown.add(id)
                if (shown.size > MAX_ALIVE_IDS) shown.remove(shown.first())
                listOf(Action.Show(id, finalTitle, finalBody, sound, urgency))
            }
            else -> emptyList() // icon, buttons and future payload types are ignored
        }
    }

    private fun decode(raw: String, encoded: Boolean): String {
        if (!encoded) return raw
        val bytes = Base64Lenient.decode(raw, MAX_TEXT_BYTES) ?: return ""
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun sanitizeId(raw: String?): String {
        if (raw.isNullOrEmpty()) return "0"
        val cleaned = buildString {
            for (c in raw) {
                if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '-' || c == '+' || c == '.') append(c)
                if (length >= 128) break
            }
        }
        return cleaned.ifEmpty { "0" }
    }

    /** Response to p=? advertising only what this app really handles. */
    fun queryResponse(id: String): String =
        "\u001b]99;i=$id:p=?;p=title,body:a=focus:c=1:s=system,silent:u=0,1,2\u001b\\"

    fun aliveResponse(id: String, alive: List<String>): String =
        "\u001b]99;i=$id:p=alive;${alive.joinToString(",")}\u001b\\"

    companion object {
        private const val MAX_TEXT_BYTES = 256 * 1024
        private const val MAX_TEXT_CHARS = 4096
        private const val MAX_ALIVE_IDS = 64
    }
}
