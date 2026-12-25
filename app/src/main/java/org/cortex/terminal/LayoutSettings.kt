package org.cortex.terminal

import android.content.SharedPreferences
import android.content.res.Configuration

/**
 * The resizable bar heights of the terminal screen. The top bar (session tabs / sidebar button)
 * and the bottom bar (extra keys / search) are measured in dp and kept separately for portrait
 * and landscape so rotating the device does not carry a landscape height into portrait.
 */
object LayoutSettings {
    const val DEFAULT_TOP_DP = 40
    const val DEFAULT_BOTTOM_DP = 80
    const val MIN_TOP_DP = 28
    const val MAX_TOP_DP = 120
    const val MIN_BOTTOM_DP = 40
    const val MAX_BOTTOM_DP = 240

    private const val KEY_TOP = "layout_top_bar_height_dp"
    private const val KEY_BOTTOM = "layout_bottom_bar_height_dp"

    fun orientationName(orientation: Int): String =
        if (orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"

    fun topKey(orientation: Int): String = "${KEY_TOP}_${orientationName(orientation)}"
    fun bottomKey(orientation: Int): String = "${KEY_BOTTOM}_${orientationName(orientation)}"

    fun clampTop(dp: Int): Int = dp.coerceIn(MIN_TOP_DP, MAX_TOP_DP)
    fun clampBottom(dp: Int): Int = dp.coerceIn(MIN_BOTTOM_DP, MAX_BOTTOM_DP)

    /** The saved top-bar height for [orientation], falling back to [defaultDp] when none was saved. */
    fun topHeight(
        prefs: SharedPreferences,
        orientation: Int,
        defaultDp: Int = DEFAULT_TOP_DP
    ): Int {
        val key = topKey(orientation)
        return clampTop(if (prefs.contains(key)) prefs.getInt(key, defaultDp) else defaultDp)
    }

    /** The saved bottom-bar height for [orientation], falling back to [defaultDp] when none was saved. */
    fun bottomHeight(
        prefs: SharedPreferences,
        orientation: Int,
        defaultDp: Int = DEFAULT_BOTTOM_DP
    ): Int {
        val key = bottomKey(orientation)
        return clampBottom(if (prefs.contains(key)) prefs.getInt(key, defaultDp) else defaultDp)
    }

    fun saveTop(prefs: SharedPreferences, orientation: Int, dp: Int) {
        prefs.edit().putInt(topKey(orientation), clampTop(dp)).apply()
    }

    fun saveBottom(prefs: SharedPreferences, orientation: Int, dp: Int) {
        prefs.edit().putInt(bottomKey(orientation), clampBottom(dp)).apply()
    }

    /** Forgets the saved top-bar height for [orientation], restoring its default. */
    fun resetTop(prefs: SharedPreferences, orientation: Int) {
        prefs.edit().remove(topKey(orientation)).apply()
    }

    /** Forgets the saved bottom-bar height for [orientation], restoring its default. */
    fun resetBottom(prefs: SharedPreferences, orientation: Int) {
        prefs.edit().remove(bottomKey(orientation)).apply()
    }

    fun reset(prefs: SharedPreferences, orientation: Int) {
        prefs.edit()
            .remove(topKey(orientation))
            .remove(bottomKey(orientation))
            .apply()
    }
}
