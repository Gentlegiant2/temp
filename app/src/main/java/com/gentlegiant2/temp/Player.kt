package com.gentlegiant2.temp

import android.content.Context
import android.media.AudioAttributes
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

/** Plays one alert at a time: a sound, a vibration, or both. */
class Player(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val handler = Handler(Looper.getMainLooper())
    private var media: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null

    /** Returns false if the sound could not be opened. */
    fun sound(uri: Uri, attributes: AudioAttributes, loop: Boolean): Boolean {
        stopSound()
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(attributes)
            player.setDataSource(context, uri)
            player.isLooping = loop
            player.prepare()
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

    fun vibrate(timings: LongArray, loop: Boolean = false) {
        if (timings.none { it > 0 }) return
        vibrate(VibrationEffect.createWaveform(timings, if (loop) 0 else -1), loop)
    }

    fun vibrate(effect: VibrationEffect, alarm: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 33) {
            val usage = if (alarm) VibrationAttributes.USAGE_ALARM else VibrationAttributes.USAGE_NOTIFICATION
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(usage))
        } else {
            val usage = if (alarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(usage).build())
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
