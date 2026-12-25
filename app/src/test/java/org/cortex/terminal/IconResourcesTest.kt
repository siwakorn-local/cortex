package org.cortex.terminal

import android.content.Context
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.VectorDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The launcher icon is a complete adaptive icon (vector foreground/background/monochrome). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconResourcesTest {

    @Test
    fun adaptiveLauncherIconUsesVectorLayers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val icon = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
        assertTrue("expected AdaptiveIconDrawable, got $icon", icon is AdaptiveIconDrawable)
        icon as AdaptiveIconDrawable
        assertNotNull(icon.foreground)
        assertNotNull(icon.background)
        assertNotNull(icon.monochrome)

        assertTrue(ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground) is VectorDrawable)
        assertTrue(ContextCompat.getDrawable(context, R.drawable.ic_launcher_background) is VectorDrawable)
        assertTrue(ContextCompat.getDrawable(context, R.drawable.ic_launcher_monochrome) is VectorDrawable)

        val round = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)
        assertTrue("expected AdaptiveIconDrawable for round icon, got $round", round is AdaptiveIconDrawable)
    }
}
