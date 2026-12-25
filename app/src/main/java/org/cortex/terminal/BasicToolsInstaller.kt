package org.cortex.terminal

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.preference.PreferenceManager
import org.cortex.terminal.runtime.BootstrapManager
import org.cortex.terminal.runtime.Environment
import org.cortex.terminal.runtime.ShellScriptsInstaller
import org.cortex.terminal.view.Chrome
import org.cortex.terminal.view.ChromeDialog
import kotlin.concurrent.thread

/**
 * Installs the everyday command-line tools (curl, git, nano, python3, tmux, fzf ...) inside the
 * Cortex Ubuntu system with the bundled cortex-install-tools script.
 *
 * The first launch offers it once with visible progress. The script runs off the main thread and
 * never blocks startup; no network (exit 69) and a busy/locked apt (exit 75) are reported with
 * Retry and Skip, and the same dialog can be opened again from Settings at any time.
 */
object BasicToolsInstaller {
    private const val TAG = "BasicToolsInstaller"

    const val PREF_PROMPTED = "basic_tools_prompted"
    const val PREF_STATE = "basic_tools_state"
    const val PREF_LAST_RESULT = "basic_tools_last_result"

    const val STATE_DONE = "done"
    const val STATE_SKIPPED = "skipped"

    const val EXIT_NETWORK = 69
    const val EXIT_BUSY = 75

    private const val STATUS_PREFIX = "CORTEX_TOOLS_STATUS:"
    private const val ERROR_PREFIX = "CORTEX_TOOLS_ERROR:"
    private val ANSI = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

    interface Listener {
        fun onProgress(message: String)
        fun onFinished(exitCode: Int)
    }

    private class Run {
        val listeners = mutableListOf<Listener>()
        var finished = false

        @Volatile
        var message = ""
    }

    private val lock = Any()
    private var active: Run? = null

    /** Shows the installation dialog once on the first launch after the base system is ready. */
    fun maybeOfferFirstLaunch(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        if (prefs.getBoolean(PREF_PROMPTED, false)) return
        prefs.edit().putBoolean(PREF_PROMPTED, true).apply()
        val state = prefs.getString(PREF_STATE, "")
        if (state == STATE_DONE || state == STATE_SKIPPED) return
        showDialog(activity)
    }

    fun isRunning(): Boolean = synchronized(lock) {
        val run = active
        run != null && !run.finished
    }

    fun statusSummary(context: Context): String {
        if (isRunning()) return context.getString(R.string.pref_basic_tools_summary_running)
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return when (prefs.getString(PREF_STATE, "")) {
            STATE_DONE -> context.getString(R.string.pref_basic_tools_summary_installed)
            STATE_SKIPPED -> context.getString(R.string.pref_basic_tools_summary_skipped)
            else -> when (prefs.getInt(PREF_LAST_RESULT, 0)) {
                EXIT_BUSY -> context.getString(R.string.pref_basic_tools_summary_busy)
                EXIT_NETWORK -> context.getString(R.string.pref_basic_tools_summary_network)
                0 -> context.getString(R.string.pref_basic_tools_summary_default)
                else -> context.getString(R.string.pref_basic_tools_summary_failed)
            }
        }
    }

    /** Opens the progress dialog, starting an install or attaching to the one already running. */
    fun showDialog(activity: Activity, onDismiss: (() -> Unit)? = null) {
        if (activity.isFinishing || activity.isDestroyed) return

        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_basic_tools, null)
        val progress = view.findViewById<ProgressBar>(R.id.basicToolsProgress)
        val status = view.findViewById<TextView>(R.id.basicToolsStatus)
        val p = Chrome.palette
        status.setTextColor(p.textDim)
        status.text = activity.getString(R.string.basic_tools_status_starting)
        progress.progressTintList = ColorStateList.valueOf(p.accent)

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.basic_tools_title)
            .setView(view)
            .setNegativeButton(R.string.basic_tools_skip, null)
            .setPositiveButton(R.string.retry, null)
            .create()
        ChromeDialog.style(dialog)
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)

        var runFinished = false
        val listener = object : Listener {
            override fun onProgress(message: String) {
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed || !dialog.isShowing) return@runOnUiThread
                    if (!runFinished) status.text = message
                }
            }

            override fun onFinished(exitCode: Int) {
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed || !dialog.isShowing) return@runOnUiThread
                    runFinished = true
                    if (exitCode == 0) {
                        status.text = activity.getString(R.string.basic_tools_status_success)
                        Toast.makeText(activity, R.string.basic_tools_status_success, Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                    } else {
                        status.text = activity.getString(errorString(exitCode))
                        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.visibility = View.VISIBLE
                    }
                }
            }
        }

        dialog.setOnDismissListener { onDismiss?.invoke() }
        dialog.setOnShowListener {
            // ChromeDialog's colors, with our buttons wired after the dialog is laid out
            dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.setTextColor(Chrome.palette.text)
            dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(Chrome.palette.textDim)
            val buttons = intArrayOf(
                DialogInterface.BUTTON_POSITIVE,
                DialogInterface.BUTTON_NEGATIVE,
                DialogInterface.BUTTON_NEUTRAL
            )
            for (which in buttons) dialog.getButton(which)?.setTextColor(Chrome.palette.accent)

            val retry = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            retry?.visibility = View.GONE
            retry?.setOnClickListener {
                runFinished = false
                retry.visibility = View.GONE
                status.text = activity.getString(R.string.basic_tools_status_starting)
                startOrAttach(activity, listener)
            }
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.setOnClickListener {
                val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
                prefs.edit().putBoolean(PREF_PROMPTED, true).apply()
                if (prefs.getString(PREF_STATE, "") != STATE_DONE) {
                    prefs.edit().putString(PREF_STATE, STATE_SKIPPED).apply()
                }
                dialog.dismiss()
            }
            startOrAttach(activity, listener)
        }
        dialog.show()
    }

    private fun errorString(exitCode: Int): Int = when (exitCode) {
        EXIT_BUSY -> R.string.basic_tools_error_busy
        EXIT_NETWORK -> R.string.basic_tools_error_network
        else -> R.string.basic_tools_error_failed
    }

    private fun startOrAttach(activity: Activity, listener: Listener) {
        val app = activity.applicationContext
        val runToStart: Run?
        synchronized(lock) {
            val current = active
            if (current != null && !current.finished) {
                current.listeners.add(listener)
                val message = current.message
                if (message.isNotEmpty()) listener.onProgress(message)
                return
            }
            val run = Run()
            run.listeners.add(listener)
            active = run
            runToStart = run
        }
        val run = runToStart ?: return
        thread(name = "Cortex-BasicTools", isDaemon = true) {
            val code = try {
                execute(app) { message -> publish(run, message) }
            } catch (t: Throwable) {
                Log.e(TAG, "Basic tools installation failed unexpectedly", t)
                1
            }
            finish(run, code, app)
        }
    }

    private fun publish(run: Run, message: String) {
        val listeners: List<Listener>
        synchronized(lock) {
            run.message = message
            listeners = run.listeners.toList()
        }
        for (l in listeners) l.onProgress(message)
    }

    private fun finish(run: Run, exitCode: Int, app: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val edit = prefs.edit().putInt(PREF_LAST_RESULT, exitCode)
        if (exitCode == 0) edit.putString(PREF_STATE, STATE_DONE)
        edit.apply()
        val listeners: List<Listener>
        synchronized(lock) {
            run.finished = true
            if (active === run) active = null
            listeners = run.listeners.toList()
        }
        for (l in listeners) l.onFinished(exitCode)
    }

    private fun execute(context: Context, onStatus: (String) -> Unit): Int {
        val root = Environment.getCortexRoot(context)
        try {
            ShellScriptsInstaller.ensureBasicToolsInstaller(root, context)
        } catch (t: Throwable) {
            Log.w(TAG, "Could not refresh the tools installer script", t)
        }
        val pending = StringBuilder()
        fun handleLine(raw: String) {
            val line = ANSI.replace(raw, "").replace("\r", "").trim()
            if (line.startsWith(STATUS_PREFIX)) {
                val message = line.removePrefix(STATUS_PREFIX).trim()
                if (message.isNotEmpty()) onStatus(message)
            } else if (line.startsWith(ERROR_PREFIX)) {
                Log.w(TAG, line.removePrefix(ERROR_PREFIX).trim())
            }
        }
        return try {
            val code = BootstrapManager.runBackgroundCommand(context, "cortex-install-tools") { chunk ->
                pending.append(chunk)
                while (true) {
                    val nl = pending.indexOf("\n")
                    if (nl < 0) break
                    val line = pending.substring(0, nl)
                    pending.delete(0, nl + 1)
                    handleLine(line)
                }
            }
            if (pending.isNotEmpty()) handleLine(pending.toString())
            if (code < 0) 1 else code
        } catch (t: Throwable) {
            Log.e(TAG, "Running cortex-install-tools failed", t)
            1
        }
    }
}
