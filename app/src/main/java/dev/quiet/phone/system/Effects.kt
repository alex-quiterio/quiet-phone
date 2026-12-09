package dev.quiet.phone.system

import android.app.NotificationChannel
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Plays the sound and vibration of a notification by hand. While Quiet
 * asks Android to keep every notification silent, this gives the ones
 * that stay their own sound back.
 */
class Effects(private val context: Context) {
    /** What the notification's channel asks for, as far as the ringer switch allows. */
    fun play(channel: NotificationChannel?) {
        val ringer = context.getSystemService(AudioManager::class.java)?.ringerMode
        if (channel == null || ringer == null || ringer == AudioManager.RINGER_MODE_SILENT) {
            return
        }
        val sound = channel.sound
        val aloud = ringer == AudioManager.RINGER_MODE_NORMAL
        try {
            if (aloud && sound != null) {
                RingtoneManager.getRingtone(context, sound)?.apply {
                    audioAttributes = channel.audioAttributes ?: NOTIFICATION
                    play()
                }
            }
            // With the ringer on vibrate, a notification that has a sound shakes instead.
            if (channel.shouldVibrate() || (!aloud && sound != null)) {
                vibrate(channel.vibrationPattern ?: DEFAULT_PATTERN)
            }
        } catch (e: RuntimeException) {
            // A sound that cannot be read or a pattern that is not valid: stay silent.
        }
    }

    private fun vibrate(pattern: LongArray) {
        @Suppress("DEPRECATION")
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private companion object {
        val DEFAULT_PATTERN = longArrayOf(0, 250, 250, 250)
        val NOTIFICATION: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
