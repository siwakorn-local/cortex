package org.cortex.terminal.audio

import android.content.Context
import android.util.Log
import org.cortex.terminal.LocaleHelper
import org.cortex.terminal.R
import org.cortex.terminal.desktop.DesktopAddon
import org.cortex.terminal.runtime.Environment
import org.cortex.terminal.service.CortexAudio
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * Coordinates the existing Linux→Android sound stack with the user's Audio setting.
 *
 * When enabled it starts [CortexAudio] (the FIFO reader writing to AudioTrack) and asks the
 * installed `cortex-audio` script to ensure its single PulseAudio server on a serialized worker,
 * so concurrent app/service/desktop starts cannot spawn duplicates. When disabled it creates the
 * `audio.disabled` marker that the shell script checks before auto-starting, stops CortexAudio and,
 * if the X11 desktop is not using audio, stops PulseAudio. No new server or dependency is added.
 */
object TerminalAudioManager {
    private const val TAG = "TerminalAudio"

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Cortex-AudioControl").apply { isDaemon = true }
    }

    /** Applies the saved audio preferences immediately and starts/stops the native bridge. */
    fun apply(context: Context) {
        val app = context.applicationContext ?: context
        val enabled = TerminalPrefs.audioEnabled(app)
        val volume = TerminalPrefs.audioVolume(app) / 100f
        val muted = TerminalPrefs.audioMuted(app)
        CortexAudio.setOutput(volume, muted)
        val marker = TerminalPrefs.audioDisabledMarker(app)
        if (enabled) {
            if (marker.exists()) marker.delete()
            CortexAudio.start(DesktopAddon.audioPipe(app))
            ensureBackend(app)
        } else {
            try {
                marker.parentFile?.mkdirs()
                if (!marker.exists()) marker.writeText("disabled by Cortex Settings\n")
            } catch (e: Exception) {
                Log.w(TAG, "could not write audio disabled marker: ${e.message}")
            }
            CortexAudio.stop()
            executor.execute {
                val desktop = try { DesktopAddon.isRunning(app) } catch (_: Exception) { false }
                if (!desktop) runScript(app, "cortex-audio stop")
            }
        }
    }

    /** DesktopActivity: honour settings first, then make sure the bridge is running. */
    fun ensureForDesktop(context: Context) {
        apply(context)
    }

    fun ensureBackend(context: Context) {
        val app = context.applicationContext ?: context
        if (!TerminalPrefs.audioEnabled(app)) return
        executor.execute {
            if (!TerminalPrefs.audioEnabled(app)) return@execute
            if (TerminalPrefs.audioDisabledMarker(app).exists()) return@execute
            runScript(app, "cortex-audio ensure")
        }
    }

    /** Service teardown: stop Android playback and, unless the desktop is open, the bridge server. */
    fun onServiceDestroy(context: Context) {
        val app = context.applicationContext ?: context
        CortexAudio.stop()
        TerminalFeedback.release()
        executor.execute {
            val desktop = try { DesktopAddon.isRunning(app) } catch (_: Exception) { false }
            if (!desktop) runScript(app, "cortex-audio stop")
        }
    }

    private fun runScript(context: Context, command: String) {
        try {
            val script = File(Environment.getUsrDir(context), "local/bin/cortex-audio")
            if (!script.canExecute()) return
            val result = DesktopAddon.run(context, command, 25_000)
            if (result.exitCode != 0) Log.w(TAG, "$command exited ${result.exitCode}: ${result.output.take(200)}")
        } catch (e: Exception) {
            Log.w(TAG, "$command failed: ${e.message}")
        }
    }

    /** Lightweight status for Settings: checks the script's socket/pid files and app preference. */
    fun statusSummary(context: Context): String {
        val app = context.applicationContext ?: context
        val lc = LocaleHelper.wrap(app)
        if (!TerminalPrefs.audioEnabled(app)) return lc.getString(R.string.audio_status_disabled)
        val state = DesktopAddon.stateDir(app)
        val socket = File(state, "pulse.sock")
        val pid = try { File(state, "pulse.pid").readText().trim().toIntOrNull() } catch (_: Exception) { null }
        val alive = pid != null && pid > 0 && File("/proc/$pid").exists()
        return when {
            socket.exists() && alive -> lc.getString(R.string.audio_status_running)
            socket.exists() -> lc.getString(R.string.audio_status_starting)
            else -> lc.getString(R.string.audio_status_stopped)
        }
    }

    /**
     * Settings test: writes a short 880 Hz PCM tone into the shared FIFO while the bridge is
     * running, so playback goes through PulseAudio's sink -> CortexAudio -> AudioTrack.
     */
    fun test(context: Context) {
        val app = context.applicationContext ?: context
        if (!TerminalPrefs.audioEnabled(app) || TerminalPrefs.audioMuted(app)) return
        executor.execute {
            try {
                val state = DesktopAddon.stateDir(app)
                val pid = File(state, "pulse.pid").readText().trim().toIntOrNull() ?: return@execute
                if (!File(state, "pulse.sock").exists() || !File("/proc/$pid").exists()) return@execute
                val fifo = DesktopAddon.audioPipe(app)
                if (!fifo.exists()) return@execute
                val volume = TerminalPrefs.audioVolume(app) / 100f
                val samples = 44100 / 4
                val bytes = ByteArray(samples * 4)
                var i = 0
                for (n in 0 until samples) {
                    val env = kotlin.math.min(1f, kotlin.math.min(n / 400f, (samples - n) / 400f))
                    val v = (kotlin.math.sin(2.0 * Math.PI * 880.0 * n / 44100.0) * 10000.0 * env * volume)
                        .toInt().coerceIn(-32768, 32767)
                    bytes[i++] = (v and 0xff).toByte()
                    bytes[i++] = ((v shr 8) and 0xff).toByte()
                    bytes[i++] = (v and 0xff).toByte()
                    bytes[i++] = ((v shr 8) and 0xff).toByte()
                }
                FileOutputStream(fifo).use { it.write(bytes); it.flush() }
            } catch (e: Exception) {
                Log.w(TAG, "audio test failed: ${e.message}")
            }
        }
    }

    /** True while CortexAudio's reader thread is alive (diagnostics/tests). */
    internal fun isPlaybackRunning(): Boolean = CortexAudio.isRunning()
}
