package org.cortex.terminal.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import org.cortex.terminal.LocaleHelper
import org.cortex.terminal.MainActivity
import org.cortex.terminal.R

/**
 * Terminal feedback that is deliberately separate from the PulseAudio/FIFO playback bridge:
 * BEL tones and OSC desktop notifications go to Android's notification stream, with their own
 * enable switches, sound choices and rate limits. Nothing here depends on the Linux audio stack.
 */
object TerminalFeedback {
    private const val TAG = "TerminalFeedback"
    private const val CHANNEL_ID = "cortex_terminal_events"
    private const val NOTIFICATION_ID = 0x43455254
    private const val NOTIFICATION_TAG_PREFIX = "cortex-osc:"

    private val toneLock = Any()
    private var toneGenerator: ToneGenerator? = null
    private var toneVolume = -1

    private val bellLimiter = ToneRateLimiter(minIntervalMs = 80L, windowMs = 5_000L, maxInWindow = 8)
    private val notificationLimiter = ToneRateLimiter(minIntervalMs = 120L, windowMs = 5_000L, maxInWindow = 6)

    /** Terminal BEL (0x07): configured bell sound, rate limited, never routed through PulseAudio. */
    fun onBell(context: Context) {
        val app = context.applicationContext ?: context
        if (!TerminalPrefs.bellEnabled(app)) return
        if (!bellLimiter.allow()) return
        playTone(app, TerminalPrefs.bellSound(app), TerminalPrefs.notificationVolume(app))
    }

    /**
     * Desktop notification from OSC 99 / OSC 9 / OSC 777: posts an Android notification (its own
     * tag so updates and closes address the same one) and plays the separate notification sound.
     * The OSC sound name "silent" suppresses the sound for this notification.
     */
    fun showNotification(
        context: Context,
        id: String,
        title: String,
        body: String,
        sound: String = "system",
        urgency: Int = 1
    ) {
        val app = context.applicationContext ?: context
        if (!TerminalPrefs.notificationsEnabled(app)) return
        postNotification(app, id, title, body, urgency)
        if (sound == TerminalPrefs.SOUND_SILENT) return
        if (!notificationLimiter.allow()) return
        playTone(app, TerminalPrefs.notificationSound(app), TerminalPrefs.notificationVolume(app))
    }

    /** Closes a notification previously shown for OSC notification [id]. */
    fun closeNotification(context: Context, id: String) {
        val app = context.applicationContext ?: context
        try {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIFICATION_TAG_PREFIX + id.ifEmpty { "0" }, NOTIFICATION_ID)
        } catch (_: Exception) {
        }
    }

    /** Settings test button: plays the configured notification sound without consuming rate limit. */
    fun testNotificationSound(context: Context) {
        val app = context.applicationContext ?: context
        playTone(app, TerminalPrefs.notificationSound(app), TerminalPrefs.notificationVolume(app))
    }

    /** Settings test button for the terminal bell sound. */
    fun testBellSound(context: Context) {
        val app = context.applicationContext ?: context
        playTone(app, TerminalPrefs.bellSound(app), TerminalPrefs.notificationVolume(app))
    }

    private fun postNotification(context: Context, id: String, title: String, body: String, urgency: Int) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !nm.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val lc = LocaleHelper.wrap(context)
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    lc.getString(R.string.terminal_notif_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = lc.getString(R.string.terminal_notif_channel_description)
                    // Sound is played by TerminalFeedback with the user's chosen sound and volume;
                    // the channel itself must not double-play the system default.
                    setSound(null, null)
                    enableVibration(false)
                }
                nm.createNotificationChannel(channel)
            }
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            builder.setContentTitle(title.ifBlank { "Cortex" })
                .setContentText(body)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
            if (body.isNotBlank()) builder.setStyle(Notification.BigTextStyle().bigText(body))
            if (urgency >= 2) {
                builder.setPriority(Notification.PRIORITY_HIGH)
                    .setCategory(Notification.CATEGORY_MESSAGE)
            } else {
                builder.setPriority(Notification.PRIORITY_DEFAULT)
            }
            nm.notify(NOTIFICATION_TAG_PREFIX + id.ifEmpty { "0" }, NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "notifications not allowed: ${e.message}")
        } catch (e: Exception) {
            Log.w(TAG, "notification failed: ${e.message}")
        }
    }

    private fun playTone(context: Context, sound: String, volumePercent: Int) {
        val tone = when (sound) {
            TerminalPrefs.SOUND_CHIME -> ToneGenerator.TONE_PROP_ACK
            TerminalPrefs.SOUND_CLICK -> ToneGenerator.TONE_PROP_BEEP2
            TerminalPrefs.SOUND_SYSTEM -> ToneGenerator.TONE_PROP_BEEP
            else -> return
        }
        val volume = volumePercent.coerceIn(0, 100)
        if (volume <= 0) return
        val duration = when (tone) {
            ToneGenerator.TONE_PROP_ACK -> 500
            ToneGenerator.TONE_PROP_BEEP2 -> 300
            else -> 250
        }
        synchronized(toneLock) {
            try {
                if (toneGenerator == null || toneVolume != volume) {
                    try { toneGenerator?.release() } catch (_: Exception) {}
                    toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, volume)
                    toneVolume = volume
                }
                toneGenerator?.startTone(tone, duration)
            } catch (e: Exception) {
                Log.w(TAG, "tone failed: ${e.message}")
                try { toneGenerator?.release() } catch (_: Exception) {}
                toneGenerator = null
                toneVolume = -1
            }
        }
    }

    /** Releases the cached ToneGenerator (service teardown/tests). */
    fun release() {
        synchronized(toneLock) {
            try { toneGenerator?.release() } catch (_: Exception) {}
            toneGenerator = null
            toneVolume = -1
        }
    }
}
