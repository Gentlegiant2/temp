package com.gentlegiant2.temp

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import java.util.Calendar

/**
 * Asks Android to mute notification alerts, then plays them itself.
 * Calls are exempt from the mute, so the system still rings them.
 */
class NotifyService : NotificationListenerService() {
    private lateinit var store: Store
    private lateinit var player: Player
    private val alerted = HashSet<String>()
    private val lastAlert = HashMap<String, Pair<Long, Int>>()
    private val quietUntil = HashMap<String, Long>()
    private val reminders = HashMap<String, Reminder>()
    private var loopingKey: String? = null
    private var muting = false

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        player = Player(this)
        val filter = IntentFilter(REMIND).apply { addDataScheme("reminder") }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(reminderDue, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(reminderDue, filter)
        }
    }

    override fun onDestroy() {
        cancelReminders()
        unregisterReceiver(reminderDue)
        super.onDestroy()
    }

    override fun onListenerConnected() {
        instance = this
        activeNotifications?.forEach { alerted.add(it.key) }
        apply()
    }

    override fun onListenerDisconnected() {
        instance = null
        muting = false
        cancelReminders()
        player.stop()
    }

    /** Mute only while the foreground service runs: without it Android 17 drops our audio. */
    fun apply() {
        muting = store.enabled && goForeground()
        requestListenerHints(if (muting) HINT_HOST_DISABLE_NOTIFICATION_EFFECTS else 0)
        if (!muting) {
            cancelReminders()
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
            .setSmallIcon(R.drawable.ic_bell)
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
        cancelReminder(sbn.key)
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
        if (!isNew && n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0) return
        val summary = sbn.isGroup && n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        if (summary && n.groupAlertBehavior == Notification.GROUP_ALERT_CHILDREN) return
        if (sbn.isGroup && !summary && n.groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY) return
        // A summary repeats its children, which alert for themselves.
        if (summary && n.groupAlertBehavior == Notification.GROUP_ALERT_ALL &&
            activeNotifications?.any { it.key != sbn.key && it.groupKey == sbn.groupKey } == true) return

        val channel = ranking.channel
        val usage = (channel?.audioAttributes ?: Notification.AUDIO_ATTRIBUTES_DEFAULT).usage
        if (usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE) return // Android rings calls itself.
        val alarm = usage == AudioAttributes.USAGE_ALARM
        val insistent = n.flags and Notification.FLAG_INSISTENT != 0

        val message = read(n)
        val (day, minute) = today()
        val (rule, alert) = (store.profile(sbn.packageName) ?: Profile()).pick(message, day, minute)

        val dnd = !ranking.matchesInterruptionFilter()
        val breaking = alert.breakThrough && (dnd || (!alarm && ringerMode() != AudioManager.RINGER_MODE_NORMAL))
        if (dnd && !breaking) return

        val now = SystemClock.elapsedRealtime()
        // One sound for a burst, though a rule may still cut in on the everyday sound.
        val last = lastAlert[sbn.packageName]
        if (!insistent && last != null && now - last.first < 1000L && (rule == -1 || rule == last.second)) return
        if (loopingKey != null && !insistent) return // don't cut off a ringing alarm

        var name = appName(this, sbn.packageName)
        if (rule >= 0) name += " (rule ${rule + 1})"

        val cooling = "${sbn.packageName}|$rule|${message.conversation}"
        quietUntil.values.removeAll { it <= now }
        if (!insistent && alert.cooldownSeconds > 0 && cooling in quietUntil) {
            store.record(name, "quiet, cooling down")
            return
        }
        lastAlert[sbn.packageName] = now to rule

        // A silent phone gets reminded too, in case it is switched back on.
        if (alert.remindMinutes > 0 && !summary && !insistent) {
            val reminder = Reminder(name, alert, channel, alarm)
            reminders[sbn.key] = reminder
            schedule(sbn.key, reminder)
        } else {
            cancelReminder(sbn.key)
        }

        if (!play(name, alert, channel, alarm, breaking, insistent)) return
        if (insistent) loopingKey = sbn.key
        if (alert.cooldownSeconds > 0) quietUntil[cooling] = now + alert.cooldownSeconds * 1000L
    }

    /** Sounds and vibrates as asked. Returns false if the phone being silent stopped it. */
    private fun play(
        name: String, alert: Alert, channel: NotificationChannel?,
        alarm: Boolean, breaking: Boolean, insistent: Boolean,
    ): Boolean {
        val loud = alarm || breaking // the alarm stream ignores silent mode
        val mode = if (loud) AudioManager.RINGER_MODE_NORMAL else ringerMode()
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            store.record(name, "nothing, phone is on silent")
            return false
        }

        // Something that must get through needs a sound even if the app gave none.
        val original = channel?.sound
            ?: if (breaking) RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) else null
        val custom = alert.sound
        val chosen = if (custom == null) original else custom.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
        val wantsSound = chosen != null || (custom == null && breaking)
        val audio = getSystemService(AudioManager::class.java)
        val inCall = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION

        var played = "no sound"
        if (mode == AudioManager.RINGER_MODE_NORMAL && wantsSound && !inCall) {
            val wanted = if (custom != null) "chosen" else "original"
            played = if (chosen != null && player.sound(chosen, loud, insistent)) {
                if (custom != null) "your sound" else "original sound"
            } else if (fallbacks().any { player.sound(it, loud, insistent) }) {
                "stand-in sound (couldn't read the $wanted one)"
            } else {
                "SOUND FAILED"
            }
        }

        val rhythm = alert.vibration
        val vibrateMode = mode == AudioManager.RINGER_MODE_VIBRATE
        val buzzed = when {
            rhythm != null -> { player.vibrate(rhythm, insistent); "your vibration" }
            channel?.shouldVibrate() == true -> { copyVibration(channel, insistent); "original vibration" }
            breaking || (vibrateMode && wantsSound) || played == "SOUND FAILED" -> {
                player.vibrate(DEFAULT_BUZZ, insistent); "default vibration"
            }
            else -> "no vibration"
        }
        store.record(name, (if (breaking) "broke through, " else "") + "$played, $buzzed")
        return true
    }

    private fun ringerMode() = getSystemService(AudioManager::class.java).ringerMode

    /** Day of the week (0 = Monday) and minutes after midnight. */
    private fun today(): Pair<Int, Int> {
        val c = Calendar.getInstance()
        return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 to c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    /** Only the newest message of a conversation, so an old word can't set a rule off again. */
    private fun read(n: Notification): Message {
        val e = n.extras
        fun text(key: String) = e.getCharSequence(key)?.toString()
        @Suppress("DEPRECATION")
        val latest = e.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }
            ?.lastOrNull()
        val title = text(Notification.EXTRA_TITLE)
        val senders = listOfNotNull(
            title, text(Notification.EXTRA_CONVERSATION_TITLE), latest?.senderPerson?.name?.toString())
        val body = if (latest != null) listOfNotNull(latest.text?.toString()) else listOfNotNull(
            text(Notification.EXTRA_TEXT),
            text(Notification.EXTRA_BIG_TEXT),
            text(Notification.EXTRA_SUB_TEXT),
            e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.lastOrNull()?.toString(),
        )
        return Message(senders, body, n.shortcutId ?: title ?: "")
    }

    private class Reminder(
        val name: String, val alert: Alert, val channel: NotificationChannel?, val alarm: Boolean,
    ) {
        var count = 0
    }

    private fun reminderIntent(key: String) = PendingIntent.getBroadcast(
        this, 0,
        Intent(REMIND).setPackage(packageName).setData(Uri.fromParts("reminder", key, null)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun schedule(key: String, reminder: Reminder) {
        val alarms = getSystemService(AlarmManager::class.java)
        val at = SystemClock.elapsedRealtime() + reminder.alert.remindMinutes * 60_000L
        if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, reminderIntent(key))
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, reminderIntent(key))
        }
    }

    private val reminderDue = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val key = intent.data?.schemeSpecificPart ?: return
            try {
                remind(key)
            } catch (e: Exception) {
                Log.e(Store.TAG, "Reminder failed", e)
            }
        }
    }

    private fun remind(key: String) {
        val reminder = reminders[key] ?: return
        val ranking = Ranking()
        val showing = activeNotifications?.any { it.key == key } == true
        if (!muting || !showing || !currentRanking.getRanking(key, ranking)) return cancelReminder(key)
        val alert = reminder.alert
        val (day, minute) = today()
        if (alert.schedule?.active(day, minute) == false) return cancelReminder(key)

        val dnd = !ranking.matchesInterruptionFilter()
        val breaking = alert.breakThrough &&
            (dnd || (!reminder.alarm && ringerMode() != AudioManager.RINGER_MODE_NORMAL))
        if ((!dnd || breaking) && loopingKey == null) {
            play("${reminder.name}, reminder", alert, reminder.channel, reminder.alarm, breaking, false)
        }
        if (++reminder.count < MAX_REMINDERS) schedule(key, reminder) else cancelReminder(key)
    }

    private fun cancelReminder(key: String) {
        if (reminders.remove(key) != null) getSystemService(AlarmManager::class.java).cancel(reminderIntent(key))
    }

    private fun cancelReminders() = reminders.keys.toList().forEach { cancelReminder(it) }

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
        const val MAX_REMINDERS = 20
        private const val REMIND = "com.gentlegiant2.temp.REMIND"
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
