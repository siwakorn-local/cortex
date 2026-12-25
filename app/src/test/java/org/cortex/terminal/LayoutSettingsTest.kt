package org.cortex.terminal

import android.content.Context
import android.content.res.Configuration
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayoutSettingsTest {

    private lateinit var prefs: android.content.SharedPreferences

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().clear().commit()
    }

    @Test
    fun defaultsAreTheOriginalBarHeights() {
        assertEquals(40, LayoutSettings.topHeight(prefs, Configuration.ORIENTATION_PORTRAIT))
        assertEquals(80, LayoutSettings.bottomHeight(prefs, Configuration.ORIENTATION_PORTRAIT))
        assertFalse(prefs.contains(LayoutSettings.topKey(Configuration.ORIENTATION_PORTRAIT)))
    }

    @Test
    fun heightsAreClampedToTheSupportedRange() {
        assertEquals(LayoutSettings.MIN_TOP_DP, LayoutSettings.clampTop(0))
        assertEquals(LayoutSettings.MAX_TOP_DP, LayoutSettings.clampTop(10000))
        assertEquals(LayoutSettings.MIN_BOTTOM_DP, LayoutSettings.clampBottom(-20))
        assertEquals(LayoutSettings.MAX_BOTTOM_DP, LayoutSettings.clampBottom(10000))
    }

    @Test
    fun portraitAndLandscapeAreSavedSeparately() {
        LayoutSettings.saveTop(prefs, Configuration.ORIENTATION_PORTRAIT, 64)
        LayoutSettings.saveBottom(prefs, Configuration.ORIENTATION_PORTRAIT, 120)
        LayoutSettings.saveTop(prefs, Configuration.ORIENTATION_LANDSCAPE, 36)
        LayoutSettings.saveBottom(prefs, Configuration.ORIENTATION_LANDSCAPE, 90)

        assertEquals(64, LayoutSettings.topHeight(prefs, Configuration.ORIENTATION_PORTRAIT))
        assertEquals(120, LayoutSettings.bottomHeight(prefs, Configuration.ORIENTATION_PORTRAIT))
        assertEquals(36, LayoutSettings.topHeight(prefs, Configuration.ORIENTATION_LANDSCAPE))
        assertEquals(90, LayoutSettings.bottomHeight(prefs, Configuration.ORIENTATION_LANDSCAPE))
    }

    @Test
    fun savedOutOfRangeValuesAreClampedWhenRead() {
        prefs.edit()
            .putInt(LayoutSettings.topKey(Configuration.ORIENTATION_PORTRAIT), 999)
            .putInt(LayoutSettings.bottomKey(Configuration.ORIENTATION_PORTRAIT), 1)
            .commit()
        assertEquals(LayoutSettings.MAX_TOP_DP, LayoutSettings.topHeight(prefs, Configuration.ORIENTATION_PORTRAIT))
        assertEquals(LayoutSettings.MIN_BOTTOM_DP, LayoutSettings.bottomHeight(prefs, Configuration.ORIENTATION_PORTRAIT))
    }

    @Test
    fun resetRestoresDefaultsForOnlyTheChosenOrientation() {
        LayoutSettings.saveTop(prefs, Configuration.ORIENTATION_PORTRAIT, 70)
        LayoutSettings.saveBottom(prefs, Configuration.ORIENTATION_PORTRAIT, 140)
        LayoutSettings.saveTop(prefs, Configuration.ORIENTATION_LANDSCAPE, 44)
        LayoutSettings.reset(prefs, Configuration.ORIENTATION_PORTRAIT)

        assertEquals(LayoutSettings.DEFAULT_TOP_DP, LayoutSettings.topHeight(prefs, Configuration.ORIENTATION_PORTRAIT))
        assertEquals(LayoutSettings.DEFAULT_BOTTOM_DP, LayoutSettings.bottomHeight(prefs, Configuration.ORIENTATION_PORTRAIT))
        assertEquals(44, LayoutSettings.topHeight(prefs, Configuration.ORIENTATION_LANDSCAPE))
    }

    @Test
    fun savedHeightsOverrideTheKeysRowsDefaultOnlyWhenPresent() {
        assertEquals(160, LayoutSettings.bottomHeight(prefs, Configuration.ORIENTATION_LANDSCAPE, defaultDp = 160))
        LayoutSettings.saveBottom(prefs, Configuration.ORIENTATION_LANDSCAPE, 110)
        assertEquals(110, LayoutSettings.bottomHeight(prefs, Configuration.ORIENTATION_LANDSCAPE, defaultDp = 160))
        assertTrue(prefs.contains(LayoutSettings.bottomKey(Configuration.ORIENTATION_LANDSCAPE)))
    }
}
