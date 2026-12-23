package com.gentlegiant2.temp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Asks Android to mute notification alerts, then plays them itself.
 * Calls are exempt from the mute, so the system still rings them.
 */
class NotifyService : NotificationListenerService() {
    private lateinit var store: Store
    private lateinit var player: Player
    private val alerted = HashSet<String>()
    private val lastAlert = HashMap<String, Long>()
    private var loopingKey: String? = null
    private var muting = false

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        player = Player(this)
    }

    override fun onListenerConnected() {
        instance = this
        activeNotifications?.forEach { alerted.add(it.key) }
        apply()
    }

    override fun onListenerDisconnected() {
        instance = null
        muting = false
        player.stop()
    }

    /** Mute only while the foreground service runs: without it Android 17 drops our audio. */
    fun apply() {
        muting = store.enabled && goForeground()
        requestListenerHints(if (muting) HINT_HOST_DISABLE_NOTIFICATION_EFFECTS else 0)
        if (!muting) {
            player.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        Log.i(Store.TAG, "enabled=${store.enabled} muting=$muting")
    }

    private fun goForeground(): Boolean = try {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("running", "Running", NotificationManager.IMPORTANCE_MIN))
        val notification = Notification.Builder(this, "running")
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Handling notification alerts")
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
        true
    } catch (e: Exception) {
        store.record("temp", "could not stay running, so Android's own alerts are left on (${e.javaClass.simpleName})")
        false
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        alerted.remove(sbn.key)
        if (sbn.key == loopingKey) {
            loopingKey = null
            player.stop()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        if (!muting || sbn.packageName == packageName) return
        try {
            handle(sbn, rankingMap)
        } catch (e: Exception) {
            Log.e(Store.TAG, "Alert failed", e)
        }
    }

    private fun handle(sbn: StatusBarNotification, rankingMap: RankingMap) {
        val ranking = Ranking()
        if (!rankingMap.getRanking(sbn.key, ranking)) return
        val n = sbn.notification
        val isNew = alerted.add(sbn.key)

        // The same reasons Android has for staying quiet.
        if (ranking.importance < NotificationManager.IMPORTANCE_DEFAULT) return
        if (!ranking.matchesInterruptionFilter()) return
        if (!isNew && n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0) return
        val summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        if (sbn.isGroup && summary && n.groupAlertBehavior == Notification.GROUP_ALERT_CHILDREN) return
        if (sbn.isGroup && !summary && n.groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY) return

        val channel = ranking.channel
        val attributes = channel?.audioAttributes ?: Notification.AUDIO_ATTRIBUTES_DEFAULT
        val usage = attributes.usage
        if (usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE) return // Android rings calls itself.
        val alarm = usage == AudioAttributes.USAGE_ALARM
        val insistent = n.flags and Notification.FLAG_INSISTENT != 0

        val now = SystemClock.elapsedRealtime()
        if (!insistent && now - (lastAlert[sbn.packageName] ?: -1000L) < 1000L) return
        if (loopingKey != null && !insistent) return // don't cut off a ringing alarm
        lastAlert[sbn.packageName] = now

        val audio = getSystemService(AudioManager::class.java)
        val mode = if (alarm) AudioManager.RINGER_MODE_NORMAL else audio.ringerMode
        val name = appName(this, sbn.packageName)
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            store.record(name, "nothing, phone is on silent")
            return
        }

        val profile = store.profile(sbn.packageName)
        val original = channel?.sound
        val wantsSound = profile?.sound?.let { it.isNotEmpty() } ?: (original != null)
        val inCall = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION

        var played = "no sound"
        if (mode == AudioManager.RINGER_MODE_NORMAL && wantsSound && !inCall) {
            val chosen = profile?.sound?.let { Uri.parse(it) } ?: original!!
            val wanted = if (profile?.sound != null) "chosen" else "original"
            played = if (player.sound(chosen, attributes, insistent)) {
                if (profile?.sound != null) "your sound" else "original sound"
            } else if (fallbacks().any { player.sound(it, attributes, insistent) }) {
                "stand-in sound (couldn't read the $wanted one)"
            } else {
                "SOUND FAILED"
            }
        }

        val custom = profile?.vibration
        val vibrateMode = mode == AudioManager.RINGER_MODE_VIBRATE
        val buzzed = when {
            custom != null -> { player.vibrate(custom, insistent); "your vibration" }
            channel?.shouldVibrate() == true -> { copyVibration(channel, insistent); "original vibration" }
            (vibrateMode && wantsSound) || played == "SOUND FAILED" -> {
                player.vibrate(DEFAULT_BUZZ, insistent); "default vibration"
            }
            else -> "no vibration"
        }
        if (insistent) loopingKey = sbn.key
        store.record(name, "$played, $buzzed")
    }

    /** The phone's default tone, then any built-in one, so an alert is never lost. */
    private fun fallbacks(): Sequence<Uri> = sequence {
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { yield(it) }
        val manager = RingtoneManager(this@NotifyService)
        manager.setType(RingtoneManager.TYPE_NOTIFICATION)
        val count = manager.cursor.count
        for (i in 0 until minOf(count, 3)) yield(manager.getRingtoneUri(i))
    }

    private fun copyVibration(channel: NotificationChannel, loop: Boolean) {
        val effect = if (Build.VERSION.SDK_INT >= 35 && !loop) channel.vibrationEffect else null
        val pattern = channel.vibrationPattern
        when {
            effect != null -> player.vibrate(effect)
            pattern != null && pattern.any { it > 0 } -> player.vibrate(pattern, loop)
            else -> player.vibrate(DEFAULT_BUZZ, loop)
        }
    }

    companion object {
        var instance: NotifyService? = null
            private set
        private val DEFAULT_BUZZ = longArrayOf(0, 250, 250, 250)

        /** Applies the on/off switch, reconnecting the listener if Android dropped it. */
        fun refresh(context: Context) {
            instance?.apply() ?: requestRebind(ComponentName(context, NotifyService::class.java))
        }
    }
}

fun appName(context: Context, pkg: String): String = try {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) {
    pkg
}
