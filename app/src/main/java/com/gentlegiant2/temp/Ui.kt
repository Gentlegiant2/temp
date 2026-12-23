package com.gentlegiant2.temp

import android.app.Activity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

fun Activity.px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

/** A padded, scrolling column that stays clear of the status and navigation bars. */
fun Activity.page(): LinearLayout {
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(20), px(16), px(20), px(24))
    }
    val scroll = ScrollView(this).apply {
        addView(column)
        setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }
    setContentView(scroll)
    return column
}

fun ViewGroup.text(value: CharSequence, size: Float = 16f) = TextView(context).also {
    it.text = value
    it.textSize = size
    it.setPadding(0, 12, 0, 12)
    addView(it)
}

fun ViewGroup.button(label: String, action: () -> Unit) = Button(context).also {
    it.text = label
    it.isAllCaps = false
    it.setOnClickListener { action() }
    addView(it)
}
