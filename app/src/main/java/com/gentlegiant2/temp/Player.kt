package com.gentlegiant2.temp

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import kotlin.math.pow

/**
 * Plays one alert at a time: a sound, a vibration, or both.
 *
 * While the app mutes notification alerts, Android also blocks anything of ours that is marked
 * as a notification. So sounds are marked as ringtone (or alarm) and vibrations as alarm.
 * The service applies silent mode and Do Not Disturb itself.
 */
class Player(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val handler = Handler(Looper.getMainLooper())
    private var media: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null

    /** Returns false if the sound could not be opened. */
    fun sound(uri: Uri, alarm: Boolean, loop: Boolean): Boolean {
        stopSound()
        val player = MediaPlayer()
        val attributes = AudioAttributes.Builder()
            .setUsage(if (alarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        return try {
            player.setAudioAttributes(attributes)
            player.setDataSource(context, uri)
            player.isLooping = loop
            player.prepare()
            if (!alarm) notificationLevel().let { player.setVolume(it, it) }
            focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes).build().also { audio.requestAudioFocus(it) }
            player.setOnCompletionListener { stopSound() }
            player.start()
            media = player
            // A looping alarm ends when its notification goes away, or after five minutes.
            if (loop) handler.postDelayed({ stop() }, 5 * 60_000L)
            true
        } catch (e: Exception) {
            Log.w(Store.TAG, "Could not play $uri: ${e.message} ${e.cause?.message ?: ""}")
            player.release()
            false
        }
    }

    /** Ringtone audio follows the ring slider, so turn it down to match the notification slider. */
    private fun notificationLevel(): Float {
        val notification = audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
        val ring = audio.getStreamVolume(AudioManager.STREAM_RING)
        if (notification == 0 || ring == 0) return 0f
        val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val db = audio.getStreamVolumeDb(AudioManager.STREAM_NOTIFICATION, notification, speaker) -
            audio.getStreamVolumeDb(AudioManager.STREAM_RING, ring, speaker)
        return 10f.pow(db / 20f).coerceIn(0f, 1f)
    }

    fun vibrate(timings: LongArray, loop: Boolean = false) {
        if (timings.none { it > 0 }) return
        vibrate(VibrationEffect.createWaveform(timings, if (loop) 0 else -1))
    }

    fun vibrate(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    fun stopSound() {
        handler.removeCallbacksAndMessages(null)
        media?.release()
        media = null
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
    }

    fun stop() {
        stopSound()
        vibrator.cancel()
    }
}
