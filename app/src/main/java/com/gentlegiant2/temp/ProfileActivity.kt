package com.gentlegiant2.temp

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.app.Notification

class ProfileActivity : Activity() {
    private lateinit var pkg: String
    private lateinit var store: Store
    private lateinit var player: Player
    private var sound: String? = null
    private val taps = mutableListOf<Long>()
    private var downAt = 0L
    private var upAt = 0L
    private lateinit var soundLabel: TextView
    private lateinit var tapLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra("pkg") ?: return finish()
        store = Store(this)
        player = Player(this)
        val saved = store.profile(pkg)
        sound = saved?.sound
        saved?.vibration?.let { taps.addAll(it.toList()) }
        if (savedInstanceState != null) {
            sound = savedInstanceState.getString("sound")
            taps.clear()
            savedInstanceState.getLongArray("taps")?.let { taps.addAll(it.toList()) }
        }

        val page = page()
        page.text(appName(this, pkg), 24f)

        page.text("Sound", 20f)
        soundLabel = page.text("")
        page.button("Choose a tone") { chooseTone() }
        page.button("Choose an audio file") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), FILE)
        }
        page.button("Keep the app's own sound") { sound = null; labels() }

        page.text("Vibration", 20f)
        page.text("Tap or hold the pad in the rhythm you want.")
        page.addView(pad(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(200)))
        tapLabel = page.text("")
        page.button("Clear vibration") { taps.clear(); upAt = 0L; labels() }

        page.button("Test") { test() }
        page.button("Save") {
            store.save(pkg, Profile(sound, taps.takeIf { it.isNotEmpty() }?.toLongArray()))
            finish()
        }
        page.button("Delete profile") { store.delete(pkg); finish() }
        labels()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("sound", sound)
        outState.putLongArray("taps", taps.toLongArray())
    }

    override fun onStop() {
        super.onStop()
        if (::player.isInitialized) player.stop()
    }

    /** Records timings as Android wants them: wait, buzz, wait, buzz. */
    private fun pad() = TextView(this).apply {
        text = "TAP HERE"
        textSize = 22f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.rgb(40, 70, 120))
        setOnTouchListener { v, event ->
            val now = SystemClock.elapsedRealtime()
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    // A new rhythm replaces the old one after a pause.
                    if (upAt == 0L || now - upAt > 2500L) taps.clear()
                    taps.add(if (taps.isEmpty()) 0L else now - upAt)
                    downAt = now
                    player.vibrate(longArrayOf(0, 3000))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    player.stop()
                    upAt = now
                    taps.add((now - downAt).coerceAtLeast(30L))
                    labels()
                }
            }
            true
        }
    }

    private fun labels() {
        soundLabel.text = when (val s = sound) {
            null -> "The app's own sound"
            "" -> "Silent"
            else -> title(Uri.parse(s))
        }
        tapLabel.text = if (taps.isEmpty()) "The app's own vibration" else "Your rhythm: ${taps.size / 2} buzz(es)"
    }

    private fun title(uri: Uri): String {
        try {
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst()) return c.getString(i)
            }
            val tone: Ringtone? = RingtoneManager.getRingtone(this, uri)
            tone?.getTitle(this)?.let { return it }
        } catch (e: Exception) {
            // Fall through to a generic label.
        }
        return "Chosen sound"
    }

    private fun test() {
        sound?.takeIf { it.isNotEmpty() }?.let {
            player.sound(Uri.parse(it), Notification.AUDIO_ATTRIBUTES_DEFAULT, false)
        }
        if (taps.isNotEmpty()) player.vibrate(taps.toLongArray())
    }

    private fun chooseTone() {
        startActivityForResult(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, sound?.let { Uri.parse(it) }), TONE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == TONE) {
            @Suppress("DEPRECATION")
            val uri = data.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            sound = uri?.toString() ?: ""
        } else if (requestCode == FILE) {
            val uri = data.data ?: return
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            sound = uri.toString()
        }
        labels()
    }

    private companion object {
        const val TONE = 1
        const val FILE = 2
    }
}
