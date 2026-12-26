package org.cortex.terminal

import android.os.Bundle
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat

/** Draws its text in [font] (TypefaceSpan takes a Typeface only from Android 9). */
private class FontSpan(private val font: android.graphics.Typeface) : android.text.style.MetricAffectingSpan() {
    override fun updateDrawState(paint: android.text.TextPaint) { paint.typeface = font }
    override fun updateMeasureState(paint: android.text.TextPaint) { paint.typeface = font }
}

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        // On some systems the window reaches under the navigation bar (seen on Android 14), which then
        // covered the last settings. The list keeps clear of it; elsewhere the inset is 0.
        val container = findViewById<android.view.View>(R.id.settings_container)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(container) { view, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            view.setPadding(bars.left, 0, bars.right, bars.bottom)
            insets
        }

        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.settings_title)

        // In the colors of the terminal's scheme, like the screens of the terminal itself (this
        // screen can be the first of a new process, so the scheme is read here too)
        val themeKey = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
            .getString("terminal_theme", "amoled") ?: "amoled"
        org.cortex.terminal.emulator.TerminalColor.applyTheme(themeKey)
        org.cortex.terminal.view.Chrome.apply(
            org.cortex.terminal.emulator.TerminalColor.SCHEMES.getValue(org.cortex.terminal.emulator.TerminalColor.currentThemeId)
        )
        val p = org.cortex.terminal.view.Chrome.palette
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(p.bg))
        findViewById<android.view.View>(R.id.settings_root).setBackgroundColor(p.bg)
        // The bar: the app's color with a hairline under it, the title in the headline font (Alata)
        val hairline = resources.displayMetrics.density.toInt().coerceAtLeast(1)
        supportActionBar?.setBackgroundDrawable(
            android.graphics.drawable.LayerDrawable(
                arrayOf(android.graphics.drawable.ColorDrawable(p.outline), android.graphics.drawable.ColorDrawable(p.bar))
            ).apply { setLayerInset(1, 0, 0, 0, hairline) }
        )
        supportActionBar?.elevation = 0f
        val headline = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.alata)
        supportActionBar?.title = android.text.SpannableString(getString(R.string.settings_title)).apply {
            setSpan(android.text.style.ForegroundColorSpan(p.text), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(android.text.style.AbsoluteSizeSpan(22, true), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (headline != null) setSpan(FontSpan(headline), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        // The back arrow is the theme's own, white: on the light scheme it could not be seen
        androidx.appcompat.content.res.AppCompatResources.getDrawable(this, R.drawable.ic_arrow_back)?.let {
            supportActionBar?.setHomeAsUpIndicator(it.mutate().apply { setTint(p.text) })
        }
        window.statusBarColor = p.bar
        window.navigationBarColor = p.bar
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !p.dark
        controller.isAppearanceLightNavigationBars = !p.dark

        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.settings_container, SettingsFragment())
                .commit()
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    class SettingsFragment : PreferenceFragmentCompat() {
        override fun onViewCreated(view: android.view.View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)
            // The scheme's colors, like the rest of the app
            SettingsStyle(this).install()
        }

        override fun onResume() {
            super.onResume()
            val context = requireContext()
            val kind = org.cortex.terminal.desktop.DesktopAddon.installedKind(context)
            findPreference<Preference>("desktop_open")?.summary = when (kind) {
                null -> getString(R.string.pref_desktop_open_missing)
                else -> getString(R.string.pref_desktop_open_installed, getString(R.string.desktop_kind_xfce))
            }
            findPreference<Preference>("desktop_remove")?.isVisible = kind != null
            findPreference<Preference>("install_basic_tools")?.summary =
                BasicToolsInstaller.statusSummary(requireContext())
            findPreference<Preference>("audio_status")?.summary =
                org.cortex.terminal.audio.TerminalAudioManager.statusSummary(requireContext())
        }

        override fun onDisplayPreferenceDialog(preference: Preference) {
            if (preference is ListPreference) {
                // The color schemes are shown as they look
                if (preference.key == "terminal_theme") ThemePicker.show(requireContext(), preference)
                else showChoice(preference)
                return
            }
            super.onDisplayPreferenceDialog(preference)
        }

        /** Edits ~/.cortex/keys with the same parser and error messages the terminal uses. */
        private fun showKeysEditor() {
            val context = requireContext()
            val config = org.cortex.terminal.view.ExtraKeysConfig(org.cortex.terminal.runtime.Environment.getHomeDir(context))
            val density = context.resources.displayMetrics.density
            val editor = android.widget.EditText(context).apply {
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = 13f
                setText(config.currentText().ifBlank { org.cortex.terminal.view.ExtraKeysLayout.DEFAULT_TEXT + "\n" })
                hint = context.getString(R.string.pref_edit_keys_hint)
                setHorizontallyScrolling(false)
                setSingleLine(false)
                gravity = android.view.Gravity.TOP or android.view.Gravity.START
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                isVerticalScrollBarEnabled = true
            }
            val container = android.widget.FrameLayout(context).apply { addView(editor) }
            val dialog = androidx.appcompat.app.AlertDialog.Builder(context)
                .setTitle(R.string.pref_edit_keys_title)
                .setView(container)
                .setPositiveButton(R.string.pref_edit_keys_save, null)
                .setNeutralButton(R.string.pref_edit_keys_default, null)
                .setNegativeButton(R.string.cancel, null)
                .create()
            org.cortex.terminal.view.ChromeDialog.style(dialog).show()
            dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                val error = config.save(editor.text?.toString() ?: "")
                if (error != null) {
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.pref_edit_keys_invalid, error),
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                } else {
                    android.widget.Toast.makeText(context, R.string.pref_edit_keys_saved, android.widget.Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }
            }
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                val error = config.save("")
                if (error != null) {
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.pref_edit_keys_save_failed, error),
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                } else {
                    android.widget.Toast.makeText(context, R.string.pref_edit_keys_saved, android.widget.Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }
            }
        }

        /** The choices of a list preference in a dialog of the interface's colors (the library's is a gray one). */
        private fun showChoice(pref: ListPreference) {
            val context = requireContext()
            val entries = pref.entries ?: return
            val values = pref.entryValues ?: return
            val p = org.cortex.terminal.view.Chrome.palette
            val checked = values.indexOfFirst { it.toString() == pref.value }
            val adapter = object : android.widget.ArrayAdapter<CharSequence>(
                context, android.R.layout.simple_list_item_single_choice, entries
            ) {
                override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View {
                    val row = super.getView(position, convertView, parent) as android.widget.CheckedTextView
                    row.setTextColor(p.text)
                    row.checkMarkTintList = android.content.res.ColorStateList.valueOf(p.accent)
                    return row
                }
            }
            val dialog = androidx.appcompat.app.AlertDialog.Builder(context)
                .setTitle(pref.dialogTitle ?: pref.title)
                .setSingleChoiceItems(adapter, checked) { d, which ->
                    val value = values[which].toString()
                    if (pref.callChangeListener(value)) pref.value = value
                    d.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .create()
            org.cortex.terminal.view.ChromeDialog.style(dialog).show()
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.root_preferences, rootKey)

            findPreference<ListPreference>(LocaleHelper.PREF_KEY)?.let { pref ->
                // Show what is really active (on Android 13+ the language can also be changed in system settings).
                val available = resources.getStringArray(R.array.language_values).toList()
                pref.value = LocaleHelper.currentSelection(available)
                pref.setOnPreferenceChangeListener { _, newValue ->
                    LocaleHelper.setLanguage(newValue as String)
                    true
                }
            }

            // A size set with two fingers on the terminal is not one of the list's
            findPreference<ListPreference>("terminal_font_size")?.summaryProvider =
                Preference.SummaryProvider<ListPreference> { pref -> pref.entry ?: pref.value?.let { "$it sp" } }

            // Updates: checked here too (most people look for them in the settings), with the
            // version installed now
            findPreference<Preference>("update_check")?.let { pref ->
                pref.summary = getString(
                    R.string.pref_update_check_summary,
                    "v" + org.cortex.terminal.update.UpdateManager.getInstalledVersionName(requireContext())
                )
                pref.setOnPreferenceClickListener {
                    activity?.let { org.cortex.terminal.update.UpdateManager.checkInteractively(it) }
                    true
                }
            }

            findPreference<Preference>("telegram_contact_pref")?.setOnPreferenceClickListener {
                try {
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://t.me/ratzgn")
                    ).apply {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                } catch (e: Exception) {}
                true
            }

            // Native graphics: limits and protocol selection apply to open sessions immediately.
            val applyGraphicsLive = {
                val context = requireContext().applicationContext
                val all = synchronized(org.cortex.terminal.service.CortexService.getOrCreateSessionManager(context).sessions) {
                    org.cortex.terminal.service.CortexService.getOrCreateSessionManager(context).sessions.toList()
                }
                all.forEach { org.cortex.terminal.audio.TerminalPrefs.applyGraphics(context, it.emulator.graphics) }
            }
            listOf(
                org.cortex.terminal.audio.TerminalPrefs.KEY_GRAPHICS_ENABLED,
                org.cortex.terminal.audio.TerminalPrefs.KEY_GRAPHICS_PROTOCOL,
                org.cortex.terminal.audio.TerminalPrefs.KEY_GRAPHICS_MAX_DIM,
                org.cortex.terminal.audio.TerminalPrefs.KEY_GRAPHICS_MEMORY_MB
            ).forEach { key ->
                findPreference<Preference>(key)?.setOnPreferenceChangeListener { _, _ ->
                    // The value is written after this callback returns; post so we read the new one.
                    android.os.Handler(android.os.Looper.getMainLooper()).post { applyGraphicsLive() }
                    true
                }
            }
            listOf(
                org.cortex.terminal.audio.TerminalPrefs.KEY_AUDIO_ENABLED,
                org.cortex.terminal.audio.TerminalPrefs.KEY_AUDIO_VOLUME,
                org.cortex.terminal.audio.TerminalPrefs.KEY_AUDIO_MUTED
            ).forEach { key ->
                findPreference<Preference>(key)?.setOnPreferenceChangeListener { _, _ ->
                    val app = requireContext().applicationContext
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        org.cortex.terminal.audio.TerminalAudioManager.apply(app)
                        findPreference<Preference>("audio_status")?.summary =
                            org.cortex.terminal.audio.TerminalAudioManager.statusSummary(app)
                    }
                    true
                }
            }
            findPreference<Preference>("audio_test")?.setOnPreferenceClickListener { pref ->
                val app = requireContext().applicationContext
                val starting = app.getString(R.string.audio_status_starting)
                val idle = app.getString(R.string.pref_audio_test_summary)
                org.cortex.terminal.audio.TerminalAudioManager.test(app)
                pref.summary = starting
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    pref.summary = idle
                }, 1200)
                true
            }
            findPreference<Preference>("bell_test")?.setOnPreferenceClickListener {
                org.cortex.terminal.audio.TerminalFeedback.testBellSound(requireContext())
                true
            }
            findPreference<Preference>("notification_test")?.setOnPreferenceClickListener {
                val context = requireContext()
                org.cortex.terminal.audio.TerminalFeedback.showNotification(
                    context,
                    "settings-test",
                    context.getString(R.string.terminal_notif_test_title),
                    context.getString(R.string.terminal_notif_test_body),
                    "system",
                    1
                )
                true
            }

            // Basic tools: first-launch installer can be run or retried from here
            findPreference<Preference>("install_basic_tools")?.let { pref ->
                pref.summary = BasicToolsInstaller.statusSummary(requireContext())
                pref.setOnPreferenceClickListener {
                    BasicToolsInstaller.showDialog(requireActivity()) {
                        pref.summary = BasicToolsInstaller.statusSummary(pref.context)
                    }
                    true
                }
            }

            // Edit layout: back to the terminal with the bar resize handles shown
            findPreference<Preference>("edit_layout")?.setOnPreferenceClickListener {
                org.cortex.terminal.MainActivity.pendingLayoutEdit = true
                activity?.finish()
                true
            }

            // Edit the key toolbar in place, with validation before anything is written
            findPreference<Preference>("edit_keys")?.setOnPreferenceClickListener {
                showKeysEditor()
                true
            }

            // The SSH server, started in a new session where its output (the first time: the
            // installation of openssh-server) and how to connect can be read
            findPreference<Preference>("ssh_server")?.setOnPreferenceClickListener {
                org.cortex.terminal.MainActivity.pendingSessionCommand = "cortex-sshd start"
                activity?.finish()
                true
            }

            // The desktop (X11): opened, installed directly (XFCE + Firefox in a new session) or removed
            findPreference<Preference>("desktop_open")?.setOnPreferenceClickListener {
                val activity = requireActivity()
                if (org.cortex.terminal.desktop.DesktopAddon.installedKind(activity) == null) {
                    org.cortex.terminal.desktop.DesktopUi.startInstall(activity) { activity.finish() }
                } else {
                    startActivity(android.content.Intent(activity, org.cortex.terminal.desktop.DesktopActivity::class.java))
                }
                true
            }
            findPreference<Preference>("desktop_remove")?.setOnPreferenceClickListener {
                val activity = requireActivity()
                org.cortex.terminal.desktop.DesktopUi.showRemoveDialog(activity) { activity.finish() }
                true
            }

            findPreference<Preference>("bug_report")?.setOnPreferenceClickListener { pref ->
                // Reading the log takes a moment; the item stays disabled until the report is shared.
                pref.isEnabled = false
                val app = requireContext().applicationContext
                Thread({
                    val result = runCatching { BugReport.write(app) }
                    activity?.runOnUiThread {
                        pref.isEnabled = true
                        val activity = activity ?: return@runOnUiThread
                        result.mapCatching { BugReport.share(activity, it) }.onFailure { e ->
                            android.widget.Toast.makeText(
                                activity,
                                activity.getString(R.string.bug_report_failed, e.message ?: e.javaClass.simpleName),
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }, "Cortex-BugReport").start()
                true
            }
        }
    }
}
