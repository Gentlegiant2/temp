package com.gentlegiant2.temp

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.TextView
import java.util.Date
import java.util.TimeZone

/** The look: ink background, soft cards, a few neon accents. */
object Palette {
    val INK = 0xFF100E1A.toInt()
    val CARD = 0xFF1C1930.toInt()
    val RAISED = 0xFF2A2545.toInt()
    val LINE = 0xFF38325A.toInt()
    val TEXT = 0xFFF5F2FF.toInt()
    val MUTED = 0xFFA29BC4.toInt()
    val LILAC = 0xFFB7A2FF.toInt()
    val MINT = 0xFF74F0C0.toInt()
    val PEACH = 0xFFFF9F80.toInt()
    val SUN = 0xFFFFD76A.toInt()
}

fun Context.px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

private val fonts = HashMap<String, Typeface>()

fun Context.font(weight: Int, display: Boolean = false): Typeface = fonts.getOrPut("$weight$display") {
    Typeface.Builder(assets, "bricolage.ttf")
        .setFontVariationSettings("'wght' $weight, 'opsz' ${if (display) 72 else 14}")
        .build() ?: Typeface.DEFAULT
}

fun Context.label(
    value: CharSequence, size: Float = 15f, color: Int = Palette.TEXT, weight: Int = 450,
) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(color)
    typeface = font(weight, size >= 22f)
}

fun Context.rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = px(radius).toFloat()
    stroke?.let { setStroke(px(1), it) }
}

fun Context.pressable(base: Drawable): Drawable =
    RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), base, rounded(-1, 22))

/** A scrolling column, with an optional bar pinned below it, clear of the system bars. */
fun Activity.screen(bar: View? = null): LinearLayout {
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(18), px(12), px(18), px(28))
    }
    val scroll = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        addView(column)
    }
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Palette.INK)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        bar?.let { addView(it) }
        setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }
    setContentView(root)
    return column
}

fun ViewGroup.add(view: View, top: Int = 0, width: Int = LayoutParams.MATCH_PARENT, height: Int = LayoutParams.WRAP_CONTENT) {
    addView(view, LayoutParams(width, height).apply { topMargin = context.px(top) })
}

fun ViewGroup.text(
    value: CharSequence, size: Float = 15f, color: Int = Palette.TEXT, weight: Int = 450, top: Int = 0,
) = context.label(value, size, color, weight).also { add(it, top) }

/** A small spaced-out heading above a group of cards. */
fun ViewGroup.heading(value: String, color: Int = Palette.LILAC) =
    text(value.uppercase(), 13f, color, 750, 26).apply {
        letterSpacing = 0.12f
        isAccessibilityHeading = true
    }

fun ViewGroup.card(top: Int = 10, action: (() -> Unit)? = null) = LinearLayout(context).also {
    it.orientation = LinearLayout.VERTICAL
    it.setPadding(context.px(18), context.px(16), context.px(18), context.px(16))
    val base = context.rounded(Palette.CARD, 22)
    if (action == null) it.background = base else {
        it.background = context.pressable(base)
        it.isClickable = true
        it.isFocusable = true
        it.setOnClickListener { action() }
    }
    add(it, top)
}

fun ViewGroup.row() = LinearLayout(context).also {
    it.orientation = LinearLayout.HORIZONTAL
    it.gravity = Gravity.CENTER_VERTICAL
}

enum class Style { PRIMARY, SOFT, DANGER }

fun Context.pillView(label: String, style: Style = Style.SOFT, action: () -> Unit) =
    label(label, 16f, when (style) {
        Style.PRIMARY -> Palette.INK
        Style.SOFT -> Palette.TEXT
        Style.DANGER -> Palette.PEACH
    }, 700).apply {
        gravity = Gravity.CENTER
        minHeight = px(52)
        setPadding(px(16), px(12), px(16), px(12))
        background = pressable(rounded(when (style) {
            Style.PRIMARY -> Palette.LILAC
            Style.SOFT -> Palette.RAISED
            Style.DANGER -> 0
        }, 26))
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

fun ViewGroup.pill(label: String, style: Style = Style.SOFT, top: Int = 10, action: () -> Unit) =
    context.pillView(label, style, action).also { add(it, top) }

/** A row of equal-width choices. [isOn] decides which are lit; it is asked again after every tap. */
fun ViewGroup.chips(labels: List<String>, isOn: (Int) -> Boolean, top: Int = 12, tap: (Int) -> Unit) {
    val row = row()
    val views = labels.map { context.label(it, 13f, Palette.TEXT, 650) }
    fun paint() = views.forEachIndexed { i, v ->
        val on = isOn(i)
        v.isSelected = on
        v.setTextColor(if (on) Palette.INK else Palette.TEXT)
        v.background = context.pressable(context.rounded(if (on) Palette.LILAC else Palette.RAISED, 14))
    }
    views.forEachIndexed { i, v ->
        v.gravity = Gravity.CENTER
        v.minHeight = context.px(42)
        v.setOnClickListener { tap(i); paint() }
        row.addView(v, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
            if (i > 0) marginStart = context.px(6)
        })
    }
    paint()
    add(row, top)
}

fun Activity.back(parent: ViewGroup) {
    val view = label("‹  Back", 15f, Palette.MUTED, 650).apply {
        setPadding(0, px(8), px(24), px(8))
        isClickable = true
        isFocusable = true
        setOnClickListener { finish() }
    }
    parent.add(view, width = LayoutParams.WRAP_CONTENT)
}

fun appIcon(context: Context, pkg: String): Drawable = try {
    context.packageManager.getApplicationIcon(pkg)
} catch (e: Exception) {
    context.getDrawable(android.R.drawable.sym_def_app_icon)!!
}

fun soundName(context: Context, sound: String?): String {
    if (sound == null) return "The app's own sound"
    if (sound.isEmpty()) return "Silent"
    val uri = Uri.parse(sound)
    try {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) return c.getString(i)
        }
        RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.let { return it }
    } catch (e: Exception) {
        // Fall through to a generic label.
    }
    return "Chosen sound"
}

fun clock(context: Context, minutes: Int): String {
    val format = DateFormat.getTimeFormat(context).apply { timeZone = TimeZone.getTimeZone("UTC") }
    return format.format(Date(minutes * 60_000L))
}

val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

fun dayNames(days: Int): String = when (days) {
    0 -> "never"
    127 -> "every day"
    31 -> "weekdays"
    96 -> "weekends"
    else -> DAY_NAMES.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ")
}

/** One line saying what an alert does. */
fun describe(context: Context, a: Alert): String {
    val parts = mutableListOf<String>()
    a.sound?.let { parts.add(if (it.isEmpty()) "silent" else soundName(context, it)) }
    if (a.vibration != null) parts.add("your rhythm")
    if (a.cooldownSeconds > 0) parts.add("cooldown ${duration(a.cooldownSeconds)}")
    if (a.breakThrough) parts.add("breaks through")
    if (a.remindMinutes > 0) parts.add("reminds every ${a.remindMinutes}m")
    a.schedule?.let {
        val hours = if (it.from == it.to) "" else " ${clock(context, it.from)}–${clock(context, it.to)}"
        parts.add(dayNames(it.days) + hours)
    }
    return if (parts.isEmpty()) "Sounds like the app does" else parts.joinToString(" · ")
}

fun duration(seconds: Int) = if (seconds < 60) "${seconds}s" else "${seconds / 60}m"
