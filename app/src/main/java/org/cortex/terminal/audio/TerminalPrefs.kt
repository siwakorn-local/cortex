package org.cortex.terminal.audio

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import org.cortex.terminal.emulator.TerminalGraphics
import org.cortex.terminal.desktop.DesktopAddon
import java.io.File

/**
 * Preferences shared by native graphics, the Linux audio bridge and terminal feedback (BEL and
 * OSC desktop notifications). Reads are side-effect free so both UI code and the PTY reader
 * threads can use them safely.
 */
object TerminalPrefs {
    const val KEY_GRAPHICS_ENABLED = "terminal_graphics_enabled"
    const val KEY_GRAPHICS_PROTOCOL = "terminal_graphics_protocol"
    const val KEY_GRAPHICS_MAX_DIM = "terminal_graphics_max_dim"
    const val KEY_GRAPHICS_MEMORY_MB = "terminal_graphics_memory_mb"

    const val KEY_AUDIO_ENABLED = "terminal_audio_enabled"
    const val KEY_AUDIO_VOLUME = "terminal_audio_volume"
    const val KEY_AUDIO_MUTED = "terminal_audio_muted"

    const val KEY_BELL_ENABLED = "terminal_bell_enabled"
    const val KEY_BELL_SOUND = "terminal_bell_sound"
    const val KEY_NOTIFICATIONS_ENABLED = "terminal_notifications_enabled"
    const val KEY_NOTIFICATION_SOUND = "terminal_notification_sound"
    const val KEY_NOTIFICATION_VOLUME = "terminal_notification_volume"

    const val SOUND_SYSTEM = "system"
    const val SOUND_CHIME = "chime"
    const val SOUND_CLICK = "click"
    const val SOUND_SILENT = "silent"
    const val SOUND_NONE = "none"

    const val PROTOCOL_AUTO = "auto"
    const val PROTOCOL_KITTY = "kitty"
    const val PROTOCOL_SIXEL = "sixel"
    const val PROTOCOL_ITERM2 = "iterm2"

    fun prefs(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext ?: context)

    fun graphicsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_GRAPHICS_ENABLED, true)

    fun graphicsConfig(context: Context): TerminalGraphics.Config {
        val p = prefs(context)
        val maxDim = p.getString(KEY_GRAPHICS_MAX_DIM, "4096")?.toIntOrNull()?.coerceIn(512, 8192) ?: 4096
        val memoryMb = p.getString(KEY_GRAPHICS_MEMORY_MB, "32")?.toIntOrNull()?.coerceIn(8, 256) ?: 32
        val protocol = p.getString(KEY_GRAPHICS_PROTOCOL, PROTOCOL_AUTO) ?: PROTOCOL_AUTO
        return TerminalGraphics.Config(
            enabled = p.getBoolean(KEY_GRAPHICS_ENABLED, true),
            maxDimension = maxDim,
            maxMemoryBytes = memoryMb.toLong() * 1024L * 1024L,
            maxImages = 64,
            preferredProtocol = protocol
        )
    }

    /** Applies the saved graphics settings to a session's emulator. */
    fun applyGraphics(context: Context, graphics: TerminalGraphics) {
        graphics.config = graphicsConfig(context)
    }

    fun audioEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUDIO_ENABLED, true)

    fun audioVolume(context: Context): Int =
        (prefs(context).getString(KEY_AUDIO_VOLUME, "100")?.toIntOrNull() ?: 100).coerceIn(0, 100)

    fun audioMuted(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUDIO_MUTED, false)

    fun bellEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BELL_ENABLED, true)

    fun bellSound(context: Context): String =
        normaliseSound(prefs(context).getString(KEY_BELL_SOUND, SOUND_SYSTEM), SOUND_SYSTEM)

    fun notificationsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NOTIFICATIONS_ENABLED, true)

    fun notificationSound(context: Context): String =
        normaliseSound(prefs(context).getString(KEY_NOTIFICATION_SOUND, SOUND_SYSTEM), SOUND_SYSTEM)

    fun notificationVolume(context: Context): Int =
        (prefs(context).getString(KEY_NOTIFICATION_VOLUME, "80")?.toIntOrNull() ?: 80).coerceIn(0, 100)

    private fun normaliseSound(value: String?, fallback: String): String =
        when (value) {
            SOUND_SYSTEM, SOUND_CHIME, SOUND_CLICK, SOUND_SILENT, SOUND_NONE -> value
            else -> fallback
        }

    /** Marker that tells the shell audio script not to auto-start PulseAudio while disabled. */
    fun audioDisabledMarker(context: Context): File =
        File(DesktopAddon.stateDir(context.applicationContext ?: context), "audio.disabled")
}
