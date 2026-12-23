package com.gentlegiant2.temp

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var store: Store
    private var logView: TextView? = null
    private var allLog = false

    private val logChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "log") runOnUiThread { showLog() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        store.watch(logChanged)
    }

    override fun onResume() {
        super.onResume()
        show()
        if (hasAccess()) NotifyService.refresh(this)
    }

    private fun hasAccess() = getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(ComponentName(this, NotifyService::class.java))

    private fun show() {
        val page = screen()
        logView = null

        val header = page.row()
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.text("Your alerts", 34f, weight = 800)
        titles.text("Every app, your way", 14f, Palette.MUTED)
        header.addView(titles, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val mascot = Mascot(this).apply { awake = hasAccess() && store.enabled }
        header.addView(mascot, px(88), px(88))
        page.add(header, 10)

        if (!hasAccess()) {
            val card = page.card(18)
            card.text("One thing first", 20f, weight = 750)
            card.text("Allow notification access so your alerts can play.", color = Palette.MUTED, top = 6)
            card.pill("Allow notification access", Style.PRIMARY, 14) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            card.text("If Android says the setting is restricted, open this app's info page, tap the three dots, choose \"Allow restricted settings\", then try again.", 13f, Palette.MUTED, top = 12)
            card.pill("Open this app's info page") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            return
        }

        val status = page.card(18)
        val statusRow = status.row()
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val state = words.text("", 22f, weight = 800)
        val detail = words.text("", 13f, Palette.MUTED, top = 2)
        fun paint(on: Boolean) {
            state.text = if (on) "On duty" else "Napping"
            state.setTextColor(if (on) Palette.MINT else Palette.TEXT)
            detail.text = if (on) "Handling your notification alerts."
                else "Off: Android alerts as usual, and your rules are not used."
            mascot.awake = on
        }
        paint(store.enabled)
        statusRow.addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val toggle = Toggle(this, store.enabled) { on ->
            store.enabled = on
            paint(on)
            NotifyService.refresh(this)
        }
        toggle.contentDescription = "Handle notification alerts"
        statusRow.addView(toggle)
        status.add(statusRow)

        val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(audioPermission) != PackageManager.PERMISSION_GRANTED) {
            val card = page.card()
            card.text("Some apps keep their tones as audio files. Allow access so those can be copied.", 13f, Palette.MUTED)
            card.pill("Allow access to audio files") { requestPermissions(arrayOf(audioPermission), 1) }
        }

        page.heading("Your apps")
        val apps = store.packages().sortedBy { appName(this, it).lowercase() }
        if (apps.isEmpty()) {
            page.card().text("No apps yet. Add one and give it a sound of its own.", color = Palette.MUTED)
        }
        apps.forEach { pkg -> appCard(page, pkg) }
        page.pill("+  Add an app", Style.PRIMARY, 14) {
            startActivity(Intent(this, PickerActivity::class.java))
        }

        page.heading("Lately")
        val log = page.card()
        logView = log.text("", 13f, Palette.MUTED).apply { setLineSpacing(px(5).toFloat(), 1f) }
        log.setOnClickListener { allLog = !allLog; showLog() }
        showLog()

        val version = packageManager.getPackageInfo(packageName, 0).versionName
        page.text("Version $version", 12f, Palette.LINE, top = 20)
    }

    private fun showLog() {
        val lines = store.log.lines().filter { it.isNotBlank() }
        logView?.text = when {
            lines.isEmpty() -> "All quiet so far."
            allLog || lines.size <= 5 -> lines.joinToString("\n")
            else -> lines.take(5).joinToString("\n") + "\nTap to see more"
        }
    }

    private fun appCard(page: LinearLayout, pkg: String) {
        val card = page.card { startActivity(Intent(this, ProfileActivity::class.java).putExtra("pkg", pkg)) }
        val row = card.row()
        row.addView(ImageView(this).apply { setImageDrawable(appIcon(context, pkg)) }, px(44), px(44))
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.text(appName(this, pkg), 17f, weight = 700)
        val profile = store.profile(pkg) ?: Profile()
        val summary = when (val n = profile.rules.size) {
            0 -> describe(this, profile.other)
            1 -> "1 rule · ${describe(this, profile.other)}"
            else -> "$n rules · ${describe(this, profile.other)}"
        }
        words.text(summary, 13f, Palette.MUTED).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        row.addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(14) })
        row.addView(label("›", 30f, Palette.LILAC, 700))
        card.add(row)
    }
}
