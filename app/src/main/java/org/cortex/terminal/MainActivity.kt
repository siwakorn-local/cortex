package org.cortex.terminal

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.WindowCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.cortex.terminal.databinding.ActivityMainBinding
import org.cortex.terminal.input.ExternalInput
import org.cortex.terminal.runtime.BootstrapManager
import org.cortex.terminal.runtime.Environment
import org.cortex.terminal.service.CortexService
import org.cortex.terminal.session.SessionAdapter
import org.cortex.terminal.session.SessionManager
import org.cortex.terminal.session.TerminalSession
import org.cortex.terminal.update.UpdateManager
import org.cortex.terminal.view.Chrome
import org.cortex.terminal.view.ExtraKeysConfig
import org.cortex.terminal.view.ExtraKeysLayout
import org.cortex.terminal.view.ExtraKeysView
import org.cortex.terminal.view.SessionTabsView
import org.cortex.terminal.view.TerminalSearchBar
import org.cortex.terminal.view.TerminalView
import org.cortex.terminal.view.showInChrome
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    companion object {
        var instance: MainActivity? = null
            private set

        /**
         * A command for a new session, run when the terminal is shown next (Settings > SSH server).
         * Only from inside the app: an intent extra would let other apps run commands.
         */
        @Volatile
        var pendingSessionCommand: String? = null

        /** Set from Settings when the user chooses Edit layout; applied when the main screen resumes. */
        @Volatile
        var pendingLayoutEdit: Boolean = false

        // Base-system extraction is process-wide: if the activity is re-created while it runs (a
        // permission dialog, a configuration change, the user re-opening the app) the new instance
        // must wait for it instead of starting a second extraction over the first one.
        private val bootstrapLock = Any()
        private var bootstrapInProgress = false

        // Once per process: what a previous run left in /tmp is removed before the first session,
        // and the system's configuration is checked in the background.
        @Volatile
        private var startupCleanupDone = false
        private val maintenanceStarted = java.util.concurrent.atomic.AtomicBoolean(false)
    }

    private lateinit var binding: ActivityMainBinding

    private val drawerLayout: DrawerLayout get() = binding.drawerLayout
    private val terminalView: TerminalView get() = binding.terminalView
    private val extraKeysView: ExtraKeysView get() = binding.extraKeysView
    private val searchBar: TerminalSearchBar get() = binding.searchBar
    private val btnDrawerSettings: ImageView get() = binding.btnDrawerSettings
    private val layoutUpdateBadge: android.widget.FrameLayout get() = binding.layoutUpdateBadge
    private val updateRedDot: android.view.View get() = binding.updateRedDot

    private val sessionRecyclerView: RecyclerView get() = binding.sessionRecyclerView
    private lateinit var sessionAdapter: SessionAdapter
    private val btnDrawerKeyboard: TextView get() = binding.btnDrawerKeyboard
    private val btnDrawerNewSession: TextView get() = binding.btnDrawerNewSession

    private lateinit var sessionManager: SessionManager
    private lateinit var extraKeysConfig: ExtraKeysConfig
    private val applyExtraKeysRunnable = Runnable { applyExtraKeys() }
    private var isBootstrapping = false
    private var bootstrapDialog: BootstrapDialog? = null
    private var inputPanelExpanded = false
    private var editLayoutMode = false
    private var extraKeysDefaultBottomDp = LayoutSettings.DEFAULT_BOTTOM_DP

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        extraKeysConfig = ExtraKeysConfig(Environment.getHomeDir(this))

        setupBackPressedDispatcher()
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
        try {
            val mLeftDraggerField = DrawerLayout::class.java.getDeclaredField("mLeftDragger")
            mLeftDraggerField.isAccessible = true
            val leftDragger = mLeftDraggerField.get(drawerLayout)
            val edgeSizeField = leftDragger.javaClass.getDeclaredField("mEdgeSize")
            edgeSizeField.isAccessible = true
            val density = resources.displayMetrics.density
            edgeSizeField.setInt(leftDragger, (40 * density).toInt())
        } catch (e: Exception) {}

        layoutUpdateBadge.setOnClickListener {
            UpdateManager.checkInteractively(this) { available ->
                updateRedDot.visibility = if (available) android.view.View.VISIBLE else android.view.View.GONE
            }
        }

        UpdateManager.cleanUpdates(this)
        // A newer version is offered as Cortex opens (not while the system is being installed)
        UpdateManager.offerAtStartup(this, canShow = { bootstrapDialog?.isShowing != true }) { isAvailable ->
            updateRedDot.visibility = if (isAvailable) android.view.View.VISIBLE else android.view.View.GONE
        }

        terminalView.onTerminalTouchWhenDrawerOpen = {
            if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                drawerLayout.closeDrawer(GravityCompat.START)
                true
            } else {
                false
            }
        }

        // Two fingers change the text size; it is kept like the one chosen in the settings
        terminalView.onTextSizeChangedByPinch = { sp ->
            PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putString("terminal_font_size", sp.toInt().toString())
                .apply()
        }

        extraKeysView.terminalView = terminalView
        extraKeysView.onMenuClick = { openOrCloseSessionsDrawer() }
        binding.btnTopSidebar.setOnClickListener { openOrCloseSessionsDrawer() }
        binding.btnFloatingSidebar.setOnClickListener { openOrCloseSessionsDrawer() }

        // ---- Terminal search (FIND key / swipe right-to-left) ----
        extraKeysView.onSearchToggle = { showTerminalSearch(animated = true) }
        searchBar.onSwipeRight = { hideTerminalSearch(animated = true) }
        searchBar.onRequestClose = { hideTerminalSearch(animated = true) }
        searchBar.onQueryChanged = { query -> terminalView.startSearch(query) }
        searchBar.onNext = { terminalView.nextSearchHit() }
        searchBar.onPrev = { terminalView.prevSearchHit() }
        searchBar.onClose = { terminalView.clearSearch() }
        terminalView.onSearchChanged = { _, index, total -> searchBar.updateCount(index, total) }

        // ---- Clickable URLs -> Copy to clipboard ----
        terminalView.onUrlTapped = { url ->
            try {
                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                if (clipboard != null) {
                    val clip = android.content.ClipData.newPlainText("URL", url)
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(this, getString(R.string.copied_url, url), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, url, Toast.LENGTH_SHORT).show()
            }
        }

        btnDrawerSettings.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        instance = this
        // Start foreground service FIRST so the 5s startForeground() ANR
        // window starts ticking while the UI keeps initializing.
        try {
            CortexService.start(this)
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "CortexService.start failed", e)
        }
        sessionManager = CortexService.getOrCreateSessionManager(this)
        setupInputPanel()
        setupLayoutEditing()

        sessionAdapter = SessionAdapter(
            sessionManager = sessionManager,
            onSelect = { index ->
                sessionManager.switchTo(index)
                drawerLayout.closeDrawer(GravityCompat.START)
            },
            onClose = { index -> closeSession(index) },
            onRename = { index -> renameSession(index) }
        )

        sessionRecyclerView.layoutManager = LinearLayoutManager(this)
        sessionRecyclerView.adapter = sessionAdapter

        // The tabs above the terminal do what the drawer's list does
        binding.sessionTabs.onSelect = { index -> sessionManager.switchTo(index) }
        binding.sessionTabs.onClose = { index -> closeSession(index) }
        binding.sessionTabs.onNew = { createNewSession() }
        binding.sessionTabs.onRename = { index -> renameSession(index) }
        // The directories shown in the drawer are those of the moment it opens
        drawerLayout.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            private var shown = false
            override fun onDrawerSlide(drawerView: View, slideOffset: Float) {
                if (slideOffset > 0f && !shown) {
                    shown = true
                    sessionAdapter.notifyDataSetChanged()
                } else if (slideOffset == 0f) {
                    shown = false
                }
            }
        })

        sessionManager.onSessionChanged = { session ->
            runOnUiThread {
                if (session == null) {
                    if (!isBootstrapping && !isFinishing && !isDestroyed) {
                        CortexService.stop(this)
                        finish()
                    }
                } else {
                    CortexService.updateNotification(this)
                    terminalView.session = session
                    sessionAdapter.notifyDataSetChanged()
                    refreshTabs()
                    terminalView.invalidate()
                }
            }
        }

        btnDrawerKeyboard.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            terminalView.showKeyboard()
        }

        btnDrawerNewSession.setOnClickListener {
            createNewSession()
            drawerLayout.closeDrawer(GravityCompat.START)
        }

        binding.btnDrawerDesktop.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            if (org.cortex.terminal.desktop.DesktopAddon.installedKind(this) == null) {
                // asked first, with about how much it downloads
                org.cortex.terminal.desktop.DesktopUi.startInstall(this) {
                    pendingSessionCommand?.let { createNewSession().write("$it\r") }
                    pendingSessionCommand = null
                }
            } else {
                startActivity(Intent(this, org.cortex.terminal.desktop.DesktopActivity::class.java))
            }
        }

        applyPreferences()
        val root = Environment.getCortexRoot(this)
        val homeDir = Environment.getHomeDir(this)

        val bootstrapInstalledAtStart = BootstrapManager.isBootstrapInstalled(this)
        // A system set up by an older version of the app is updated first, in the background like
        // the extraction (only without its dialog: it takes a second or two).
        val systemReady = bootstrapInstalledAtStart && !BootstrapManager.needsUpdate(this)
        if (systemReady) {
            // Before the first session: the hook library every program loads (rewritten only when
            // this app brings a different one), and the sockets and locks a previous run left in
            // /tmp. Those only when no session of this process runs yet: an activity created again
            // (rotation, a theme or language change) must not delete the running programs' files.
            try {
                BootstrapManager.ensureHookLibrary(this, root)
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Startup ensureHookLibrary failed", e)
            }
            if (!startupCleanupDone && sessionManager.sessions.isEmpty()) {
                startupCleanupDone = true
                try {
                    BootstrapManager.cleanupStaleSocketsAndLocks(root, homeDir)
                } catch (e: Exception) {
                    android.util.Log.e("MainActivity", "Startup cleanup failed", e)
                }
            }
            startMaintenance(root)
        }

        if (!systemReady) {
            isBootstrapping = true
            val progress = if (bootstrapInstalledAtStart) null else BootstrapDialog(this)
            bootstrapDialog = progress
            try {
                progress?.show()
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Failed to show progress dialog", e)
            }
            kotlin.concurrent.thread(name = "Cortex-Bootstrap") {
                // Whatever happens in here, the modal progress dialog below must be dismissed;
                // an uncaught error used to leave "Extracting base system..." on screen forever.
                val success = try {
                    runBootstrapOnce(root) { percent ->
                        runOnUiThread {
                            if (progress != null) {
                                progress.isIndeterminate = false
                                progress.progress = percent
                            }
                        }
                    }
                } catch (t: Throwable) {
                    android.util.Log.e("MainActivity", "Bootstrap failed", t)
                    false
                }

                runOnUiThread {
                    try {
                        if (progress != null && progress.isShowing) {
                            progress.dismiss()
                        }
                    } catch (e: Exception) {}
                    bootstrapDialog = null
                    isBootstrapping = false
                    if (isFinishing || isDestroyed) {
                        // A re-created activity runs its own wait/finish sequence.
                        return@runOnUiThread
                    }
                    if (success) {
                        createNewSession()
                        terminalView.post {
                            terminalView.showKeyboard()
                        }
                        checkAndRequestStoragePermission()
                        BasicToolsInstaller.maybeOfferFirstLaunch(this)
                    } else {
                        android.widget.Toast.makeText(
                            this,
                            getString(R.string.bootstrap_failed),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        } else {
            checkAndRequestStoragePermission()
            if (sessionManager.sessions.isEmpty()) {
                createNewSession()
            } else {
                val current = sessionManager.currentSession ?: sessionManager.sessions[0]
                terminalView.session = current
                sessionAdapter.notifyDataSetChanged()
                refreshTabs()
                terminalView.invalidate()
            }
            terminalView.post {
                terminalView.showKeyboard()
            }
        }
    }

    /**
     * The external text input panel: a normal multiline EditText whose text is typed into the
     * active session only (no second shell, no clipboard, no shell interpolation). Send sends the
     * text without Enter; Enter sends a carriage return; Clear empties the field. In bracketed paste
     * mode lines are kept inside the bracket; otherwise multiline text is warned about and flattened.
     */
    private fun setupInputPanel() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val edit = binding.inputPanelEdit
        val toggle = binding.btnInputPanelToggle
        val keep = binding.inputPanelKeep
        keep.isChecked = prefs.getBoolean(InterfaceSettings.KEY_INPUT_PANEL_KEEP, false)
        keep.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(InterfaceSettings.KEY_INPUT_PANEL_KEEP, checked).apply()
        }
        inputPanelExpanded = prefs.getBoolean(
            InterfaceSettings.KEY_INPUT_PANEL_EXPANDED,
            InterfaceSettings.DEFAULT_INPUT_PANEL_EXPANDED
        )
        fun setExpanded(expanded: Boolean, focus: Boolean) {
            inputPanelExpanded = expanded
            prefs.edit().putBoolean(InterfaceSettings.KEY_INPUT_PANEL_EXPANDED, expanded).apply()
            applyInterfaceVisibility(prefs)
            if (expanded && focus && prefs.getBoolean(
                    InterfaceSettings.KEY_SHOW_INPUT_PANEL,
                    InterfaceSettings.DEFAULT_SHOW_INPUT_PANEL
                )
            ) {
                edit.requestFocus()
                val imm = getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                imm?.showSoftInput(edit, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            }
        }
        setExpanded(inputPanelExpanded, focus = false)
        toggle.setOnClickListener { setExpanded(!inputPanelExpanded, focus = true) }
        binding.inputPanelClear.setOnClickListener { edit.setText("") }
        binding.inputPanelEnter.setOnClickListener {
            val session = activeInputSession() ?: return@setOnClickListener
            session.write("\r")
        }
        binding.inputPanelSend.setOnClickListener {
            val text = edit.text?.toString() ?: ""
            if (text.isEmpty()) return@setOnClickListener
            val session = activeInputSession() ?: return@setOnClickListener
            val bracketed = session.emulator.isBracketedPasteMode
            fun sendNow() {
                // The active session may have changed while the confirmation was up
                if (activeInputSession() !== session) return
                val payload = ExternalInput.payload(
                    text,
                    if (bracketed) session.emulator::bracketedPaste else null,
                    terminalView::sanitizePastedText
                ) ?: return
                session.write(payload)
                if (!keep.isChecked) edit.setText("")
            }
            if (!bracketed && ExternalInput.hasLineBreak(text)) {
                AlertDialog.Builder(this)
                    .setTitle(R.string.input_panel_multiline_title)
                    .setMessage(R.string.input_panel_multiline_message)
                    .setPositiveButton(R.string.input_panel_send) { _, _ -> sendNow() }
                    .setNegativeButton(R.string.cancel, null)
                    .showInChrome()
            } else {
                sendNow()
            }
        }
    }

    /** The session on screen and selected, when it is still running; never another session. */
    private fun activeInputSession(): TerminalSession? {
        val session = terminalView.session ?: return null
        if (!session.isRunning || sessionManager.currentSession !== session) return null
        return session
    }

    /** Ends session [index], after asking when it is the last one (that ends Cortex). */
    /** A long press on a session's tab or card: a name of its own, shown instead of its number. */
    private fun renameSession(index: Int) {
        val session = synchronized(sessionManager.sessions) { sessionManager.sessions.getOrNull(index) } ?: return
        val input = android.widget.EditText(this).apply {
            setText(session.customName ?: "")
            hint = getString(R.string.session_label, index + 1)
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(SessionManager.MAX_NAME_LENGTH))
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            selectAll()
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = android.widget.FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.rename_session)
            .setView(box)
            .setPositiveButton(R.string.ok) { _, _ ->
                sessionManager.rename(index, input.text.toString())
                refreshTabs()
                sessionAdapter.notifyDataSetChanged()
            }
            .setNeutralButton(R.string.rename_session_reset) { _, _ ->
                sessionManager.rename(index, null)
                refreshTabs()
                sessionAdapter.notifyDataSetChanged()
            }
            .setNegativeButton(R.string.cancel, null)
            .showInChrome()
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.performClick()
                true
            } else {
                false
            }
        }
        input.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private fun closeSession(index: Int) {
        val session = sessionManager.sessions.getOrNull(index) ?: return
        if (sessionManager.sessions.size > 1) {
            sessionManager.removeSession(session)
            sessionAdapter.notifyDataSetChanged()
            refreshTabs()
            CortexService.updateNotification(this)
        } else {
            AlertDialog.Builder(this)
                .setTitle(R.string.exit_confirm_title)
                .setMessage(R.string.exit_confirm_message)
                .setPositiveButton(R.string.yes) { _, _ ->
                    CortexService.instance?.exitAll() ?: run {
                        sessionManager.destroyAll()
                        finish()
                    }
                }
                .setNegativeButton(R.string.no, null)
                .showInChrome()
        }
    }

    /** Shows the sessions as tabs: the number of each (or custom name). */
    private fun refreshTabs() {
        if (!::sessionManager.isInitialized) return
        val tabs: List<SessionTabsView.Tab>
        val active: Int
        synchronized(sessionManager.sessions) {
            tabs = sessionManager.sessions.mapIndexed { i, s ->
                SessionTabsView.Tab(s.customName ?: getString(R.string.session_label, i + 1), s.customName)
            }
            active = sessionManager.currentSessionIndex
        }
        binding.sessionTabs.update(tabs, active)
    }

    override fun onResume() {
        super.onResume()
        if (pendingLayoutEdit) {
            pendingLayoutEdit = false
            editLayoutMode = true
        }
        applyPreferences()
        // ~/.cortex/keys: what changed while Cortex was away, then each save at once
        applyExtraKeys()
        extraKeysConfig.watch {
            terminalView.removeCallbacks(applyExtraKeysRunnable)
            terminalView.postDelayed(applyExtraKeysRunnable, 150)
        }
        if (UpdateManager.isUpdateAvailable) {
            updateRedDot.visibility = android.view.View.VISIBLE
        }
        val root = Environment.getCortexRoot(this)
        kotlin.concurrent.thread(name = "Cortex-DnsUpdate") {
            BootstrapManager.updateDnsConfiguration(this@MainActivity, root)
        }
        val current = sessionManager.currentSession
        if (current != null) {
            terminalView.session = current
        } else if (!isBootstrapping && BootstrapManager.isBootstrapInstalled(this) && sessionManager.sessions.isEmpty()) {
            createNewSession()
        }
        if (!isBootstrapping && BootstrapManager.isBootstrapInstalled(this)) {
            pendingSessionCommand?.let { command ->
                pendingSessionCommand = null
                // Typed ahead: the shell reads it once it is ready
                createNewSession().write("$command\r")
            }
            BasicToolsInstaller.maybeOfferFirstLaunch(this)
        }
        terminalView.requestLayout()
        terminalView.postInvalidate()
        refreshTabs()
    }

    override fun onPause() {
        super.onPause()
        terminalView.clearSelection()
        extraKeysConfig.stopWatching()
        terminalView.removeCallbacks(applyExtraKeysRunnable)
    }

    /** Shows the keys of ~/.cortex/keys when it changed (the default ones without it or when it is wrong). */
    private fun applyExtraKeys() {
        val result = extraKeysConfig.loadIfChanged() ?: return
        val rows = result.rows.ifEmpty { ExtraKeysLayout.DEFAULT_ROWS }
        extraKeysView.setKeys(rows)
        extraKeysDefaultBottomDp = ExtraKeysView.barHeightDp(rows.size)
        applyBarHeights()
        result.error?.let {
            Toast.makeText(this, getString(R.string.extra_keys_error, it), Toast.LENGTH_LONG).show()
        }
    }

    private fun applyPreferences() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val fontSize = TerminalAppearance.fontSizeSp(
            prefs.getString("terminal_font_size", "11")
        )
        terminalView.setTerminalTextSize(fontSize)
        terminalView.applyAppearance(
            fontFamily = TerminalAppearance.fontFamily(
                prefs.getString(TerminalAppearance.KEY_FONT_FAMILY, TerminalAppearance.DEFAULT_FONT_FAMILY)
            ),
            lineHeightPercent = TerminalAppearance.lineHeightPercent(
                prefs.getString(TerminalAppearance.KEY_LINE_HEIGHT, TerminalAppearance.DEFAULT_LINE_HEIGHT_PERCENT.toString())
            ),
            letterSpacingEm = TerminalAppearance.letterSpacingEm(
                prefs.getString(TerminalAppearance.KEY_LETTER_SPACING, TerminalAppearance.DEFAULT_LETTER_SPACING_EM.toString())
            )
        )
        terminalView.sideMarginDp = (prefs.getString("terminal_side_margin", null)?.toFloatOrNull() ?: 4f)
            .coerceIn(0f, 64f)

        val themeKey = prefs.getString("terminal_theme", "amoled") ?: "amoled"
        org.cortex.terminal.emulator.TerminalColor.applyTheme(themeKey)
        // The cells of the sessions that were there hold the colors of the scheme they were written
        // under; without this they bring the old one back wherever the terminal shows them again
        // (the rows that appear when the keyboard closes)
        org.cortex.terminal.emulator.TerminalColor.takeRemap()?.let { remap ->
            if (::sessionManager.isInitialized) {
                val all = synchronized(sessionManager.sessions) { sessionManager.sessions.toList() }
                all.forEach { it.emulator.remapColors(remap) }
            }
        }
        Chrome.apply(org.cortex.terminal.emulator.TerminalColor.SCHEMES.getValue(org.cortex.terminal.emulator.TerminalColor.currentThemeId))
        terminalView.applyTheme()
        applyChrome()
        // Native graphics limits/protocol preference apply to every open session immediately.
        if (::sessionManager.isInitialized) {
            val all = synchronized(sessionManager.sessions) { sessionManager.sessions.toList() }
            all.forEach { org.cortex.terminal.audio.TerminalPrefs.applyGraphics(this, it.emulator.graphics) }
        }
        org.cortex.terminal.audio.TerminalAudioManager.apply(this)

        applyBarHeights()
        applyInterfaceVisibility(prefs)
    }

    /** Applies the saved top/bottom bar heights for the orientation shown now. */
    private fun applyBarHeights() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val orientation = resources.configuration.orientation
        val density = resources.displayMetrics.density
        val topDp = LayoutSettings.topHeight(prefs, orientation, LayoutSettings.DEFAULT_TOP_DP)
        val bottomDp = LayoutSettings.bottomHeight(prefs, orientation, extraKeysDefaultBottomDp)
        setBarHeight(binding.topBarFrame, (topDp * density).roundToInt())
        setBarHeight(binding.bottomBarFrame, (bottomDp * density).roundToInt())
    }

    private fun setBarHeight(frame: View, heightPx: Int) {
        if (frame.layoutParams.height != heightPx) {
            frame.layoutParams = frame.layoutParams.apply { height = heightPx }
            frame.requestLayout()
        }
    }

    private fun setupLayoutEditing() {
        binding.btnLayoutDone.setOnClickListener {
            editLayoutMode = false
            applyInterfaceVisibility(PreferenceManager.getDefaultSharedPreferences(this))
        }
        binding.btnLayoutReset.setOnClickListener {
            LayoutSettings.reset(PreferenceManager.getDefaultSharedPreferences(this), resources.configuration.orientation)
            applyBarHeights()
            Toast.makeText(this, R.string.layout_edit_reset_done, Toast.LENGTH_SHORT).show()
        }
        setupResizeHandle(binding.topBarFrame, binding.topBarResizeHandle, isTop = true)
        setupResizeHandle(binding.bottomBarFrame, binding.bottomBarResizeHandle, isTop = false)
    }

    private fun setupResizeHandle(frame: View, handle: View, isTop: Boolean) {
        var startHeightPx = 0
        var startY = 0f
        handle.setOnTouchListener { _, event ->
            val density = resources.displayMetrics.density
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startHeightPx = frame.layoutParams.height
                    startY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val delta = event.rawY - startY
                    val min = if (isTop) LayoutSettings.MIN_TOP_DP else LayoutSettings.MIN_BOTTOM_DP
                    val max = if (isTop) LayoutSettings.MAX_TOP_DP else LayoutSettings.MAX_BOTTOM_DP
                    val rawDp = ((startHeightPx + if (isTop) delta else -delta) / density).roundToInt()
                    val dp = rawDp.coerceIn(min, max)
                    setBarHeight(frame, (dp * density).roundToInt())
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val prefs = PreferenceManager.getDefaultSharedPreferences(this)
                    val orientation = resources.configuration.orientation
                    val dp = (frame.layoutParams.height / density).roundToInt()
                    if (isTop) LayoutSettings.saveTop(prefs, orientation, dp)
                    else LayoutSettings.saveBottom(prefs, orientation, dp)
                    true
                }
                else -> false
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::binding.isInitialized) return
        applyBarHeights()
        applyInterfaceVisibility(PreferenceManager.getDefaultSharedPreferences(this))
    }

    /** Applies every persisted interface visibility/placement choice and keeps Settings reachable. */
    private fun applyInterfaceVisibility(prefs: android.content.SharedPreferences) {
        val visibility = InterfaceSettings.resolve(
            showInputPanel = prefs.getBoolean(
                InterfaceSettings.KEY_SHOW_INPUT_PANEL,
                InterfaceSettings.DEFAULT_SHOW_INPUT_PANEL
            ),
            inputPanelExpanded = inputPanelExpanded,
            showExtraKeys = prefs.getBoolean(
                InterfaceSettings.KEY_SHOW_EXTRA_KEYS,
                InterfaceSettings.DEFAULT_SHOW_EXTRA_KEYS
            ),
            showSessionTabs = prefs.getBoolean(
                InterfaceSettings.KEY_SHOW_SESSION_TABS,
                InterfaceSettings.DEFAULT_SHOW_SESSION_TABS
            ),
            sidebarInTopBar = prefs.getBoolean(
                InterfaceSettings.KEY_SIDEBAR_IN_TOP_BAR,
                InterfaceSettings.DEFAULT_SIDEBAR_IN_TOP_BAR
            )
        )
        binding.topBarFrame.visibility = if (visibility.topBarVisible) View.VISIBLE else View.GONE
        binding.topBarResizeHandle.visibility =
            if (editLayoutMode && visibility.topBarVisible) View.VISIBLE else View.GONE
        binding.sessionTabs.visibility = if (visibility.tabsVisible) View.VISIBLE else View.GONE
        binding.btnTopSidebar.visibility = if (visibility.topSidebarVisible) View.VISIBLE else View.GONE
        binding.btnFloatingSidebar.visibility =
            if (visibility.floatingSidebarVisible && !editLayoutMode) View.VISIBLE else View.GONE
        binding.tabsDivider.visibility = if (visibility.tabsDividerVisible) View.VISIBLE else View.GONE
        applyBottomBarVisibility(visibility.extraKeysVisible)
        binding.bottomBarResizeHandle.visibility =
            if (editLayoutMode && visibility.extraKeysVisible) View.VISIBLE else View.GONE
        binding.layoutEditToolbar.visibility = if (editLayoutMode) View.VISIBLE else View.GONE
        binding.btnInputPanelToggle.visibility = if (visibility.inputPanelToggleVisible) View.VISIBLE else View.GONE
        binding.inputPanel.visibility = if (visibility.inputPanelVisible) View.VISIBLE else View.GONE
        binding.btnInputPanelToggle.setText(
            if (visibility.inputPanelExpanded) R.string.input_panel_hide else R.string.input_panel_show
        )
    }

    /**
     * The extra keys toolbar can be hidden in Settings, but Terminal search uses the same bottom
     * bar: keep it on screen while the search field is visible and hide it again afterwards.
     */
    private fun applyBottomBarVisibility(extraKeysVisible: Boolean) {
        val searching = searchBar.visibility == View.VISIBLE || isSearchAnimating
        val bottomVisible = extraKeysVisible || searching
        binding.bottomBarFrame.visibility = if (bottomVisible) View.VISIBLE else View.GONE
        binding.keysDivider.visibility = if (bottomVisible) View.VISIBLE else View.GONE
        if (!searching) {
            extraKeysView.visibility = if (extraKeysVisible) View.VISIBLE else View.GONE
        }
    }

    private fun updateBottomBarVisibility() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        applyBottomBarVisibility(
            prefs.getBoolean(InterfaceSettings.KEY_SHOW_EXTRA_KEYS, InterfaceSettings.DEFAULT_SHOW_EXTRA_KEYS)
        )
    }

    private fun openOrCloseSessionsDrawer() {
        if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START)
        } else {
            drawerLayout.openDrawer(GravityCompat.START)
        }
    }

    /**
     * Draws everything around the terminal (the tabs, the keys, the drawer, the system bars) in the
     * colors of the terminal's scheme, so that choosing another one changes the whole screen.
     */
    private fun applyChrome() {
        val p = Chrome.palette
        val density = resources.displayMetrics.density
        val hairline = density.toInt().coerceAtLeast(1)

        window.setBackgroundDrawable(ColorDrawable(p.bg))
        drawerLayout.setBackgroundColor(p.bg)
        drawerLayout.setScrimColor(Chrome.withAlpha(Chrome.BLACK, 150))
        binding.topBarFrame.setBackgroundColor(p.bar)
        binding.topBarContainer.setBackgroundColor(p.bar)
        binding.sessionTabs.applyPalette()
        binding.tabsDivider.setBackgroundColor(p.outline)
        binding.bottomBarFrame.setBackgroundColor(p.bar)
        binding.bottomBarContainer.setBackgroundColor(p.bar)
        extraKeysView.applyPalette()
        searchBar.applyPalette()
        binding.inputPanel.setBackgroundColor(p.bar)
        binding.btnInputPanelToggle.setTextColor(p.textDim)
        binding.inputPanelKeep.setTextColor(p.textDim)

        binding.keysDivider.setBackgroundColor(p.outline)

        // The drawer: the bar's color, a hairline on the side that meets the terminal; most of the
        // screen's width on a phone, at most 360 dp on a larger screen
        val screenWidth = resources.displayMetrics.widthPixels
        binding.navDrawer.layoutParams = binding.navDrawer.layoutParams.apply {
            width = minOf((screenWidth * 0.82f).toInt(), (360 * density).toInt())
        }
        binding.navDrawer.background = android.graphics.drawable.LayerDrawable(
            arrayOf(ColorDrawable(p.outline), ColorDrawable(p.bar))
        ).apply { setLayerInset(1, 0, 0, hairline, 0) }
        binding.drawerTitle.setTextColor(p.text)
        binding.drawerDivider.setBackgroundColor(p.outline)
        binding.drawerSessionsLabel.setTextColor(p.textDim)
        // Icon buttons without a frame: a round ripple under the finger
        fun iconButton() = Chrome.ripple(ColorDrawable(0), Chrome.withAlpha(p.accent, 60), 20 * density)
        layoutUpdateBadge.background = iconButton()
        btnDrawerSettings.background = iconButton()
        binding.btnDrawerDesktop.background = iconButton()
        binding.btnTopSidebar.background = iconButton()
        binding.btnTopSidebar.imageTintList = ColorStateList.valueOf(p.text)
        val sidebarPill = 20 * density
        binding.btnFloatingSidebar.background = Chrome.ripple(
            Chrome.rounded(p.raised, sidebarPill, p.outline, hairline),
            Chrome.withAlpha(p.accent, 70),
            sidebarPill
        )
        binding.btnFloatingSidebar.imageTintList = ColorStateList.valueOf(p.text)
        binding.topBarResizeHandle.backgroundTintList = ColorStateList.valueOf(p.textDim)
        binding.bottomBarResizeHandle.backgroundTintList = ColorStateList.valueOf(p.textDim)
        binding.layoutEditToolbar.setBackgroundColor(p.raised)
        binding.layoutEditTitle.setTextColor(p.text)
        val editPill = 18 * density
        binding.btnLayoutReset.background = Chrome.ripple(
            Chrome.rounded(p.raised, editPill, p.outline, hairline),
            Chrome.withAlpha(p.accent, 60),
            editPill
        )
        binding.btnLayoutReset.setTextColor(p.text)
        binding.btnLayoutDone.background = Chrome.buttonBackground(p, editPill, 0, filled = true)
        binding.btnLayoutDone.setTextColor(p.onAccent)
        binding.btnUpdateCheck.imageTintList = ColorStateList.valueOf(p.accent)
        btnDrawerSettings.imageTintList = ColorStateList.valueOf(p.textDim)
        binding.btnDrawerDesktop.imageTintList = ColorStateList.valueOf(p.textDim)
        // The two buttons at the bottom are pills: the keyboard a tonal one, a new session the accent
        val pill = 22 * density
        btnDrawerKeyboard.background = Chrome.ripple(Chrome.rounded(p.raised, pill), Chrome.withAlpha(p.accent, 60), pill)
        btnDrawerKeyboard.setTextColor(p.text)
        btnDrawerNewSession.background = Chrome.buttonBackground(p, pill, 0, filled = true)
        btnDrawerNewSession.setTextColor(p.onAccent)
        if (::sessionAdapter.isInitialized) sessionAdapter.notifyDataSetChanged()

        // The system bars take the bar's color, with icons that can be read on it
        window.statusBarColor = p.bar
        window.navigationBarColor = p.bar
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !p.dark
        controller.isAppearanceLightNavigationBars = !p.dark
    }

    /**
     * Checks the Ubuntu system's configuration (DNS, time zone, certificates, apt, users, Cortex's
     * tools...) off the main thread, once per process. A file is only rewritten when it differs, and
     * then in one step, so the sessions starting meanwhile are not disturbed.
     */
    private fun startMaintenance(root: java.io.File) {
        if (!maintenanceStarted.compareAndSet(false, true)) return
        val app = applicationContext
        kotlin.concurrent.thread(name = "Cortex-StartupMaintenance") {
            val started = android.os.SystemClock.uptimeMillis()
            ExtraKeysConfig(Environment.getHomeDir(app)).writeExample()
            try {
                BootstrapManager.initializeFileSystem(app)
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Startup filesystem init failed", e)
            }
            try {
                BootstrapManager.ensureUbuntuSources(root)
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Startup ensureUbuntuSources failed", e)
            }
            // libc6-dev and its dependencies, and libatomic1, for older installations that never had them
            try {
                BootstrapManager.ensureDevPackages(app, root)
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Startup C development packages failed", e)
            }
            // The fastest Ubuntu mirror, chosen once (it needs the network: again on a later start
            // when none answered)
            try {
                org.cortex.terminal.runtime.MirrorSelector.selectOnce(root)
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Choosing a mirror failed", e)
            }
            android.util.Log.i(
                "MainActivity",
                "Start-up maintenance took ${android.os.SystemClock.uptimeMillis() - started} ms"
            )
        }
    }

    /**
     * Extracts the Ubuntu base system, at most once at a time per process. A caller that arrives
     * while another extraction is running waits for it and reports whether it succeeded.
     */
    private fun runBootstrapOnce(root: java.io.File, onProgress: ((Int) -> Unit)? = null): Boolean {
        val isOwner = synchronized(bootstrapLock) {
            if (bootstrapInProgress) {
                false
            } else {
                bootstrapInProgress = true
                true
            }
        }
        if (!isOwner) {
            while (synchronized(bootstrapLock) { bootstrapInProgress }) {
                Thread.sleep(300)
            }
            return BootstrapManager.isBootstrapInstalled(this)
        }
        try {
            if (BootstrapManager.isBootstrapInstalled(this)) {
                // Installed by an older version of the app: no session runs yet in this process.
                if (!startupCleanupDone && sessionManager.sessions.isEmpty()) {
                    startupCleanupDone = true
                    BootstrapManager.cleanupStaleSocketsAndLocks(root, Environment.getHomeDir(this))
                }
                BootstrapManager.updateInstalledSystem(this)
                startMaintenance(root)
                return true
            }
            val installed = BootstrapManager.installBootstrapFromAssets(this, onProgress)
            if (installed) {
                // The base system is in place and configured; a hiccup in the C development
                // packages must not turn a working install into "Failed to initialize environment".
                startupCleanupDone = true
                maintenanceStarted.set(true)
                try {
                    BootstrapManager.ensureDevPackages(this, root)
                } catch (t: Throwable) {
                    android.util.Log.e("MainActivity", "Post-bootstrap setup failed", t)
                }
                // Measuring the mirrors takes up to 15 s: not before the first session
                kotlin.concurrent.thread(name = "Cortex-Mirror") {
                    try {
                        org.cortex.terminal.runtime.MirrorSelector.selectOnce(root)
                    } catch (e: Exception) {
                        android.util.Log.e("MainActivity", "Choosing a mirror failed", e)
                    }
                }
            }
            return installed
        } finally {
            synchronized(bootstrapLock) { bootstrapInProgress = false }
        }
    }

    private fun createNewSession(): TerminalSession {
        val session = sessionManager.newSession(
            rows = terminalView.rows,
            cols = terminalView.cols,
            widthPx = terminalView.width,
            heightPx = terminalView.height
        )
        terminalView.session = session
        sessionAdapter.notifyDataSetChanged()
        refreshTabs()
        return session
    }

    private var isSearchAnimating = false

    private fun showTerminalSearch(animated: Boolean = true) {
        if (searchBar.visibility == View.VISIBLE && !isSearchAnimating) return
        if (isSearchAnimating) return

        // Search shares the bottom bar with the extra keys; show it even when that bar is hidden.
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val extraKeysVisible = prefs.getBoolean(
            InterfaceSettings.KEY_SHOW_EXTRA_KEYS,
            InterfaceSettings.DEFAULT_SHOW_EXTRA_KEYS
        )
        binding.bottomBarFrame.visibility = View.VISIBLE
        binding.keysDivider.visibility = View.VISIBLE
        if (!extraKeysVisible) {
            extraKeysView.visibility = View.GONE
        }

        val width = extraKeysView.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val widthF = width.toFloat()

        if (!animated) {
            extraKeysView.visibility = View.GONE
            extraKeysView.translationX = 0f
            searchBar.visibility = View.VISIBLE
            searchBar.translationX = 0f
            searchBar.alpha = 1f
            searchBar.focusInput()
            return
        }

        isSearchAnimating = true

        searchBar.visibility = View.VISIBLE
        searchBar.translationX = widthF
        searchBar.alpha = 0f

        extraKeysView.animate()
            .translationX(-widthF)
            .alpha(0f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                extraKeysView.visibility = View.GONE
                extraKeysView.translationX = 0f
                extraKeysView.alpha = 1f
            }
            .start()

        searchBar.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                isSearchAnimating = false
                searchBar.focusInput()
            }
            .start()
    }

    private fun hideTerminalSearch(animated: Boolean = true) {
        if (searchBar.visibility != View.VISIBLE && !isSearchAnimating) return
        if (isSearchAnimating) return

        val width = searchBar.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val widthF = width.toFloat()

        searchBar.clearInputAndKeyboard()

        if (!animated) {
            searchBar.visibility = View.GONE
            searchBar.translationX = 0f
            terminalView.clearSearch()
            extraKeysView.translationX = 0f
            extraKeysView.alpha = 1f
            updateBottomBarVisibility()
            return
        }

        isSearchAnimating = true

        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val extraKeysVisible = prefs.getBoolean(
            InterfaceSettings.KEY_SHOW_EXTRA_KEYS,
            InterfaceSettings.DEFAULT_SHOW_EXTRA_KEYS
        )
        extraKeysView.visibility = if (extraKeysVisible) View.VISIBLE else View.GONE
        extraKeysView.translationX = -widthF
        extraKeysView.alpha = 0f

        searchBar.animate()
            .translationX(widthF)
            .alpha(0f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                searchBar.visibility = View.GONE
                searchBar.translationX = 0f
                searchBar.alpha = 1f
                terminalView.clearSearch()
            }
            .start()

        extraKeysView.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                isSearchAnimating = false
                updateBottomBarVisibility()
            }
            .start()
    }

    private fun toggleTerminalSearch() {
        if (searchBar.visibility == View.VISIBLE) {
            hideTerminalSearch(animated = true)
        } else {
            showTerminalSearch(animated = true)
        }
    }

    private fun setupBackPressedDispatcher() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (searchBar.visibility == View.VISIBLE) {
                    hideTerminalSearch(animated = true)
                    return
                }
                if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START)
                    return
                }

                if (sessionManager.sessions.size > 1) {
                    val current = sessionManager.currentSession
                    if (current != null) {
                        // A session whose program still runs (a build, an editor) is closed only when
                        // the user says so: Back and the edge swipe are easily done by mistake
                        if (current.isRunning) {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle(R.string.exit_confirm_title)
                                .setMessage(R.string.exit_confirm_message)
                                .setPositiveButton(R.string.yes) { _, _ -> closeCurrentFromBack(current) }
                                .setNegativeButton(R.string.no, null)
                                .showInChrome()
                        } else {
                            closeCurrentFromBack(current)
                        }
                        return
                    }
                }

                AlertDialog.Builder(this@MainActivity)
                    .setTitle(R.string.exit_confirm_title)
                    .setMessage(R.string.exit_confirm_message)
                    .setPositiveButton(R.string.yes) { _, _ ->
                        CortexService.instance?.exitAll() ?: run {
                            sessionManager.destroyAll()
                            finish()
                        }
                    }
                    .setNegativeButton(R.string.no, null)
                    .showInChrome()
            }
        })
    }

    private fun closeCurrentFromBack(session: TerminalSession) {
        sessionManager.removeSession(session)
        sessionAdapter.notifyDataSetChanged()
        refreshTabs()
        CortexService.updateNotification(this)
    }

    private fun checkAndRequestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!android.os.Environment.isExternalStorageManager()) {
                AlertDialog.Builder(this)
                    .setTitle(R.string.storage_permission_title)
                    .setMessage(R.string.storage_permission_message)
                    .setCancelable(false)
                    .setPositiveButton(R.string.storage_permission_grant) { _, _ ->
                        try {
                            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                data = Uri.parse("package:$packageName")
                            }
                            startActivity(intent)
                        } catch (e: Exception) {
                            try {
                                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                            } catch (e2: Exception) {
                                Toast.makeText(this, R.string.storage_permission_open_failed, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .setNegativeButton(R.string.later, null)
                    .showInChrome()
            }
        } else {
            val permissions = arrayOf(
                android.Manifest.permission.READ_EXTERNAL_STORAGE,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
            val missing = permissions.filter {
                ContextCompat.checkSelfPermission(this, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (missing.isNotEmpty()) {
                ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1001)
            }
        }
    }

    override fun onDestroy() {
        try {
            if (bootstrapDialog?.isShowing == true) {
                bootstrapDialog?.dismiss()
            }
        } catch (e: Exception) {}
        bootstrapDialog = null
        sessionManager.onSessionChanged = null
        try { if (searchBar.isShowing()) searchBar.hide() } catch (_: Exception) {}
        terminalView.onUrlTapped = null
        terminalView.onTextSizeChangedByPinch = null
        terminalView.onSearchChanged = null
        terminalView.session = null
        if (instance == this) instance = null
        if (sessionManager.sessions.isEmpty()) {
            CortexService.stop(this)
        }
        super.onDestroy()
    }
}
