package org.cortex.terminal

import android.content.Context
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BasicToolsInstallerTest {

    private lateinit var context: Context
    private lateinit var prefs: android.content.SharedPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().clear().commit()
    }

    @Test
    fun summaryShowsDefaultBeforeAnAttempt() {
        assertEquals(context.getString(R.string.pref_basic_tools_summary_default), BasicToolsInstaller.statusSummary(context))
    }

    @Test
    fun summaryReportsInstalledSkippedBusyAndNetworkStates() {
        prefs.edit().putString(BasicToolsInstaller.PREF_STATE, BasicToolsInstaller.STATE_DONE).commit()
        assertEquals(context.getString(R.string.pref_basic_tools_summary_installed), BasicToolsInstaller.statusSummary(context))

        prefs.edit().putString(BasicToolsInstaller.PREF_STATE, BasicToolsInstaller.STATE_SKIPPED).commit()
        assertEquals(context.getString(R.string.pref_basic_tools_summary_skipped), BasicToolsInstaller.statusSummary(context))

        prefs.edit().remove(BasicToolsInstaller.PREF_STATE)
            .putInt(BasicToolsInstaller.PREF_LAST_RESULT, BasicToolsInstaller.EXIT_BUSY).commit()
        assertEquals(context.getString(R.string.pref_basic_tools_summary_busy), BasicToolsInstaller.statusSummary(context))

        prefs.edit().putInt(BasicToolsInstaller.PREF_LAST_RESULT, BasicToolsInstaller.EXIT_NETWORK).commit()
        assertEquals(context.getString(R.string.pref_basic_tools_summary_network), BasicToolsInstaller.statusSummary(context))

        prefs.edit().putInt(BasicToolsInstaller.PREF_LAST_RESULT, 1).commit()
        assertEquals(context.getString(R.string.pref_basic_tools_summary_failed), BasicToolsInstaller.statusSummary(context))
    }

    @Test
    fun theScriptAssetNamesEveryRequiredTool() {
        val script = context.assets.open("scripts/install-basic-tools.sh").bufferedReader().use { it.readText() }
        for (pkg in listOf(
            "curl", "ca-certificates", "git", "nano", "unzip", "zip", "file",
            "python3", "openssh-client", "tmux", "fzf", "chafa"
        )) {
            org.junit.Assert.assertTrue("missing $pkg in installer script", script.contains(pkg))
        }
        org.junit.Assert.assertTrue(script.contains("CORTEX_TOOLS_STATUS:"))
        org.junit.Assert.assertTrue(script.contains("69"))
        org.junit.Assert.assertTrue(script.contains("75"))
    }
}
