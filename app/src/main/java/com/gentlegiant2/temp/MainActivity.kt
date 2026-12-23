package com.gentlegiant2.temp

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
    }

    override fun onResume() {
        super.onResume()
        show()
        if (hasAccess()) NotifyService.refresh(this)
    }

    private fun hasAccess() = getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(ComponentName(this, NotifyService::class.java))

    private fun show() {
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        val page = page()
        page.text("Notification profiles", 24f)
        page.text("Version $version", 13f)

        if (!hasAccess()) {
            page.text("Step 1: allow notification access.\n\nIf Android says the setting is restricted, open this app's info page, tap the three dots, choose \"Allow restricted settings\", then try again.")
            page.button("Allow notification access") {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            page.button("Open this app's info page") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:$packageName")))
            }
            return
        }

        val off = "Off: Android alerts as usual, and your profiles are not used."
        val state = TextView(this).apply { text = if (store.enabled) "" else off }
        page.addView(Switch(this).apply {
            text = "Handle notification alerts"
            textSize = 18f
            isChecked = store.enabled
            setPadding(0, px(12), 0, px(12))
            setOnCheckedChangeListener { _, on ->
                store.enabled = on
                state.text = if (on) "" else off
                NotifyService.refresh(this@MainActivity)
            }
        })

        page.addView(state)

        val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(audioPermission) != PackageManager.PERMISSION_GRANTED) {
            page.text("Optional: some apps use tones saved as audio files. Allow access so they can be copied.")
            page.button("Allow access to audio files") { requestPermissions(arrayOf(audioPermission), 1) }
        }

        page.text("App profiles", 20f)
        store.packages().forEach { pkg -> page.button(appName(this, pkg)) { edit(pkg) } }
        page.button("+ Add an app") { pickApp() }

        page.text("Recent alerts", 20f)
        page.text(store.log.ifEmpty { "Nothing yet." }, 13f)
        page.button("Refresh") { show() }
    }

    private fun edit(pkg: String) {
        startActivity(Intent(this, ProfileActivity::class.java).putExtra("pkg", pkg))
    }

    private fun pickApp() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName }
            .filter { it != packageName }
            .distinct()
            .map { appName(this, it) to it }
            .sortedBy { it.first.lowercase() }
        AlertDialog.Builder(this)
            .setTitle("Choose an app")
            .setItems(apps.map { it.first }.toTypedArray()) { _, i -> edit(apps[i].second) }
            .show()
    }
}
