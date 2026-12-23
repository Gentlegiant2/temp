package com.gentlegiant2.temp

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.format.DateFormat
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/** Edits one rule, or what "everything else" does. */
class RuleActivity : Activity() {
    private lateinit var pkg: String
    private lateinit var store: Store
    private lateinit var player: Player
    private var index = OTHER

    private var match = Match.ANY
    private var senderOnly = false
    private var sound: String? = null
    private val taps = mutableListOf<Long>()
    private var cooldown = 0
    private var breakThrough = false
    private var remind = 0
    private var scheduled = false
    private var days = 127
    private var from = 22 * 60
    private var to = 7 * 60

    private var wordsInput: EditText? = null
    private lateinit var soundLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra("pkg") ?: return finish()
        index = intent.getIntExtra("index", OTHER)
        store = Store(this)
        player = Player(this)

        val profile = store.profile(pkg) ?: Profile()
        val saved = savedInstanceState?.getString("rule")?.let { ruleFrom(JSONObject(it)) }
            ?: profile.rules.getOrNull(index)
            ?: Rule(emptyList(), Match.ANY, false, if (index == OTHER) profile.other else Alert())
        load(saved)
        build(saved.words.joinToString(", "))
    }

    private fun load(rule: Rule) {
        match = rule.match
        senderOnly = rule.senderOnly
        val a = rule.alert
        sound = a.sound
        taps.clear()
        a.vibration?.let { taps.addAll(it.toList()) }
        cooldown = a.cooldownSeconds
        breakThrough = a.breakThrough
        remind = a.remindMinutes
        a.schedule?.let { scheduled = true; days = it.days; from = it.from; to = it.to }
    }

    private fun words() = wordsInput?.text?.toString().orEmpty()
        .split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun current() = Rule(words(), match, senderOnly, Alert(
        sound, taps.takeIf { it.isNotEmpty() }?.toLongArray(), cooldown, breakThrough, remind,
        if (scheduled) Schedule(days, from, to) else null,
    ))

    private fun build(words: String) {
        val bar = LinearLayout(this).apply {
            setPadding(px(18), px(8), px(18), px(12))
            addView(pillView("Test") { test() }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(pillView("Save", Style.PRIMARY) { save() },
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 2f).apply { marginStart = px(10) })
        }
        val page = screen(bar)
        back(page)
        page.text(when (index) {
            OTHER -> "Everything else"
            NEW -> "New rule"
            else -> "Rule ${index + 1}"
        }, 30f, weight = 800, top = 4)
        page.text(appName(this, pkg), 14f, Palette.MUTED)

        if (index != OTHER) {
            page.heading("When it says")
            val card = page.card()
            wordsInput = EditText(this).apply {
                setText(words)
                hint = "Mom, urgent, dinner"
                setTextColor(Palette.TEXT)
                setHintTextColor(Palette.MUTED)
                typeface = font(500)
                textSize = 17f
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                background = rounded(Palette.RAISED, 14)
                setPadding(px(14), px(12), px(14), px(12))
            }.also { card.add(it) }
            card.text("Names or words, separated by commas.", 13f, Palette.MUTED, top = 8)
            val matches = Match.values()
            card.chips(listOf("Any of them", "All of them", "None of them"), { matches[it] == match }) {
                match = matches[it]
            }
            card.chips(listOf("Anywhere", "Sender or title only"), { (it == 1) == senderOnly }, 8) {
                senderOnly = it == 1
            }
        }

        page.heading("Sound")
        val soundCard = page.card()
        soundLabel = soundCard.text(soundName(this, sound), 17f, weight = 700)
        val buttons = soundCard.row()
        fun choice(label: String, gap: Int, action: () -> Unit) = buttons.addView(pillView(label, action = action),
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(gap) })
        choice("Tones", 0) { chooseTone() }
        choice("My file", 8) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), FILE)
        }
        choice("App's own", 8) { sound = null; soundLabel.text = soundName(this, sound) }
        soundCard.add(buttons, 12)

        page.heading("Vibration")
        val pad = TapPad(this, taps, { player.vibrate(longArrayOf(0, 3000)) }, { player.stop() })
        page.add(pad, 10, height = px(190))
        page.pill("Use the app's own vibration") { pad.clear() }

        page.heading("Extras", Palette.SUN)

        val cool = page.card()
        cool.text("Cooldown", 17f, weight = 700)
        cool.text("After one alert, stay quiet for a while.", 13f, Palette.MUTED)
        val cooldowns = listOf(0, 30, 60, 300, 900)
        cool.chips(cooldowns.map { if (it == 0) "Off" else duration(it) }, { cooldowns[it] == cooldown }) {
            cooldown = cooldowns[it]
        }

        val through = page.card()
        toggleRow(through, "Break through silent",
            "Plays at alarm volume when your phone is on silent, vibrate or Do Not Disturb.",
            breakThrough) { breakThrough = it }

        val again = page.card()
        again.text("Remind me", 17f, weight = 700)
        again.text("Repeats until you open or clear it, up to ${NotifyService.MAX_REMINDERS} times.", 13f, Palette.MUTED)
        val reminders = listOf(0, 1, 5, 15, 30)
        again.chips(reminders.map { if (it == 0) "Off" else "${it}m" }, { reminders[it] == remind }) {
            remind = reminders[it]
        }

        val time = page.card()
        val detail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        toggleRow(time, "Only at certain times",
            if (index == OTHER) "Outside these, the app sounds as it normally does."
            else "Outside these, this rule is skipped.",
            scheduled) { scheduled = it; detail.visibility = if (it) View.VISIBLE else View.GONE }
        detail.chips(DAY_NAMES.map { it.take(2) }, { days and (1 shl it) != 0 }) { days = days xor (1 shl it) }
        val hours = detail.row()
        fun timePill(prefix: String, get: () -> Int, set: (Int) -> Unit): TextView {
            lateinit var view: TextView
            view = pillView("$prefix ${clock(this, get())}") {
                TimePickerDialog(this, { _, h, m ->
                    set(h * 60 + m)
                    view.text = "$prefix ${clock(this, get())}"
                }, get() / 60, get() % 60, DateFormat.is24HourFormat(this)).show()
            }
            return view
        }
        hours.addView(timePill("From", { from }, { from = it }), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        hours.addView(timePill("To", { to }, { to = it }),
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(8) })
        detail.add(hours, 10)
        detail.visibility = if (scheduled) View.VISIBLE else View.GONE
        time.add(detail)

        if (index >= 0) page.pill("Delete this rule", Style.DANGER, 20) { delete() }
    }

    private fun toggleRow(card: LinearLayout, title: String, detail: String, on: Boolean, changed: (Boolean) -> Unit) {
        val row = card.row()
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.text(title, 17f, weight = 700)
        words.text(detail, 13f, Palette.MUTED)
        row.addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = px(12) })
        row.addView(Toggle(this, on, changed).apply { contentDescription = title })
        card.add(row)
    }

    private fun save() {
        val rule = current()
        if (index != OTHER && rule.words.isEmpty()) {
            Toast.makeText(this, "Add a name or word first", Toast.LENGTH_SHORT).show()
            return
        }
        if (scheduled && days == 0) {
            Toast.makeText(this, "Pick at least one day", Toast.LENGTH_SHORT).show()
            return
        }
        val profile = store.profile(pkg) ?: Profile()
        val rules = profile.rules.toMutableList()
        when {
            index == OTHER -> store.save(pkg, profile.copy(other = rule.alert))
            index in rules.indices -> store.save(pkg, profile.copy(rules = rules.also { it[index] = rule }))
            else -> store.save(pkg, profile.copy(rules = rules + rule))
        }
        finish()
    }

    private fun delete() {
        val profile = store.profile(pkg) ?: return finish()
        store.save(pkg, profile.copy(rules = profile.rules.filterIndexed { i, _ -> i != index }))
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // The schedule is kept even while switched off.
        outState.putString("rule", current().toJson().toString())
    }

    override fun onStop() {
        super.onStop()
        if (::player.isInitialized) player.stop()
    }

    private fun test() {
        val chosen = sound
        if (!chosen.isNullOrEmpty()) player.sound(Uri.parse(chosen), false, false)
        if (taps.isNotEmpty()) player.vibrate(taps.toLongArray())
        if (chosen == null && taps.isEmpty()) {
            Toast.makeText(this, "Pick a sound or tap a rhythm to test", Toast.LENGTH_SHORT).show()
        }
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
        soundLabel.text = soundName(this, sound)
    }

    companion object {
        const val OTHER = -1
        const val NEW = -2
        private const val TONE = 1
        private const val FILE = 2
    }
}
