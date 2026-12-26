package org.cortex.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterfaceSettingsTest {

    @Test
    fun defaultsHideInputPanelShowTabsAndExtraKeys() {
        val v = InterfaceSettings.resolve(
            showInputPanel = InterfaceSettings.DEFAULT_SHOW_INPUT_PANEL,
            inputPanelExpanded = InterfaceSettings.DEFAULT_INPUT_PANEL_EXPANDED,
            showExtraKeys = InterfaceSettings.DEFAULT_SHOW_EXTRA_KEYS,
            showSessionTabs = InterfaceSettings.DEFAULT_SHOW_SESSION_TABS,
            sidebarInTopBar = InterfaceSettings.DEFAULT_SIDEBAR_IN_TOP_BAR
        )
        assertTrue(v.topBarVisible)
        assertTrue(v.tabsVisible)
        assertTrue(v.tabsDividerVisible)
        assertTrue("the session sidebar button is in the top bar by default", v.topSidebarVisible)
        assertFalse("no floating fallback is needed when the top bar button is shown", v.floatingSidebarVisible)
        assertTrue(v.extraKeysVisible)
        assertTrue(v.keysDividerVisible)
        assertFalse(v.inputPanelToggleVisible)
        assertFalse(v.inputPanelVisible)
    }

    @Test
    fun inputPanelNeedsItsSettingAndTheToggleToBeExpanded() {
        val configuredCollapsed = InterfaceSettings.resolve(
            showInputPanel = true,
            inputPanelExpanded = false,
            showExtraKeys = true,
            showSessionTabs = true,
            sidebarInTopBar = false
        )
        assertTrue(configuredCollapsed.inputPanelToggleVisible)
        assertFalse(configuredCollapsed.inputPanelVisible)

        val expanded = InterfaceSettings.resolve(
            showInputPanel = true,
            inputPanelExpanded = true,
            showExtraKeys = true,
            showSessionTabs = true,
            sidebarInTopBar = false
        )
        assertTrue(expanded.inputPanelToggleVisible)
        assertTrue(expanded.inputPanelVisible)

        val hiddenBySetting = InterfaceSettings.resolve(
            showInputPanel = false,
            inputPanelExpanded = true,
            showExtraKeys = true,
            showSessionTabs = true,
            sidebarInTopBar = false
        )
        assertFalse(hiddenBySetting.inputPanelToggleVisible)
        assertFalse(hiddenBySetting.inputPanelVisible)
    }

    @Test
    fun hidingBothBarsLeavesTheFloatingSidebarButtonForSettings() {
        val v = InterfaceSettings.resolve(
            showInputPanel = false,
            inputPanelExpanded = false,
            showExtraKeys = false,
            showSessionTabs = false,
            sidebarInTopBar = false
        )
        assertFalse(v.topBarVisible)
        assertFalse(v.extraKeysVisible)
        assertFalse(v.keysDividerVisible)
        assertTrue(v.floatingSidebarVisible)
    }

    @Test
    fun topBarSidebarButtonKeepsTheTopBarWhenTabsAreHidden() {
        val v = InterfaceSettings.resolve(
            showInputPanel = false,
            inputPanelExpanded = false,
            showExtraKeys = false,
            showSessionTabs = false,
            sidebarInTopBar = true
        )
        assertTrue(v.topBarVisible)
        assertFalse(v.tabsVisible)
        assertTrue(v.topSidebarVisible)
        assertTrue(v.tabsDividerVisible)
        assertFalse("the top bar button is already reachable", v.floatingSidebarVisible)
    }

    @Test
    fun aVisibleExtraKeysToolbarDoesNotNeedTheFloatingButton() {
        val v = InterfaceSettings.resolve(
            showInputPanel = false,
            inputPanelExpanded = false,
            showExtraKeys = true,
            showSessionTabs = false,
            sidebarInTopBar = false
        )
        assertFalse(v.topBarVisible)
        assertTrue(v.extraKeysVisible)
        assertFalse(v.floatingSidebarVisible)
    }
}
