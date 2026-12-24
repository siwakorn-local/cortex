package org.cortex.terminal.input

/**
 * What the external text input panel sends to the terminal. It only types text into the active
 * session's PTY (through [bracketedPaste] or by flattening): it never starts a shell, never uses the
 * clipboard, and never runs anything by itself. Enter is a separate action.
 */
object ExternalInput {

    /** Whether [text] has more than one line (a line break the user typed, not a trailing one only). */
    fun hasLineBreak(text: String): Boolean = text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0

    /**
     * The text to write for [raw], or null when there is nothing to send. When the program enabled
     * bracketed paste [bracketedPaste] wraps it (and keeps its lines); otherwise [sanitize] flattens
     * it to one line and removes control characters, so a paste can never press Enter or a control
     * key.
     */
    fun payload(
        raw: String,
        bracketedPaste: ((String) -> String?)?,
        sanitize: (String) -> String
    ): String? {
        if (raw.isEmpty()) return null
        val out = if (bracketedPaste != null) bracketedPaste(raw) else sanitize(raw)
        return out?.takeIf { it.isNotEmpty() }
    }
}
