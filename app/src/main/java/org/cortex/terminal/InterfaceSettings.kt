package org.cortex.terminal

/**
 * The persisted interface choices and the visibility they imply. Kept separate from the activity
 * so the "settings stay reachable" rules can be tested without inflating the whole screen.
 */
object InterfaceSettings {
    const val KEY_SHOW_INPUT_PANEL = "show_input_panel"
    const val KEY_SHOW_EXTRA_KEYS = "show_extra_keys"
    const val KEY_SHOW_SESSION_TABS = "show_session_tabs"
    const val KEY_SIDEBAR_IN_TOP_BAR = "sidebar_button_in_top_bar"
    const val KEY_INPUT_PANEL_EXPANDED = "input_panel_expanded"
    const val KEY_INPUT_PANEL_KEEP = "input_panel_keep"

    const val DEFAULT_SHOW_INPUT_PANEL = false
    const val DEFAULT_SHOW_EXTRA_KEYS = true
    const val DEFAULT_SHOW_SESSION_TABS = true
    const val DEFAULT_SIDEBAR_IN_TOP_BAR = false
    const val DEFAULT_INPUT_PANEL_EXPANDED = false

    data class Visibility(
        val topBarVisible: Boolean,
        val tabsVisible: Boolean,
        val topSidebarVisible: Boolean,
        val floatingSidebarVisible: Boolean,
        val tabsDividerVisible: Boolean,
        val extraKeysVisible: Boolean,
        val keysDividerVisible: Boolean,
        val inputPanelToggleVisible: Boolean,
        val inputPanelVisible: Boolean,
        val inputPanelExpanded: Boolean
    )

    fun resolve(
        showInputPanel: Boolean,
        inputPanelExpanded: Boolean,
        showExtraKeys: Boolean,
        showSessionTabs: Boolean,
        sidebarInTopBar: Boolean
    ): Visibility {
        val topBar = showSessionTabs || sidebarInTopBar
        return Visibility(
            topBarVisible = topBar,
            tabsVisible = showSessionTabs,
            topSidebarVisible = sidebarInTopBar,
            // No drawer button in the bars: leave a compact one over the terminal so Settings stays reachable.
            floatingSidebarVisible = !sidebarInTopBar && !showExtraKeys,
            tabsDividerVisible = topBar,
            extraKeysVisible = showExtraKeys,
            keysDividerVisible = showExtraKeys,
            inputPanelToggleVisible = showInputPanel,
            inputPanelVisible = showInputPanel && inputPanelExpanded,
            inputPanelExpanded = inputPanelExpanded
        )
    }
}
