package com.gentlegiant2.temp

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ListView
import android.widget.TextView
import kotlin.concurrent.thread

/** Every app with an icon, with a box to search them. */
class PickerActivity : Activity() {
    private var all = emptyList<Pair<String, String>>()
    private var shown = emptyList<Pair<String, String>>()
    private val icons = HashMap<String, Drawable>()
    private var query = ""

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            val row = old as LinearLayout? ?: LinearLayout(this@PickerActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(18), px(10), px(18), px(10))
                addView(ImageView(context), px(44), px(44))
                addView(label("", 17f, weight = 600),
                    LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(14) })
            }
            val (name, pkg) = shown[position]
            (row.getChildAt(0) as ImageView).setImageDrawable(icons.getOrPut(pkg) { appIcon(row.context, pkg) })
            (row.getChildAt(1) as TextView).text = name
            return row
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.INK)
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(18), px(12), px(18), px(10))
        }
        back(top)
        top.text("Pick an app", 30f, weight = 800, top = 4)
        val search = EditText(this).apply {
            hint = "Search"
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(Palette.TEXT)
            setHintTextColor(Palette.MUTED)
            typeface = font(500)
            background = rounded(Palette.CARD, 24)
            setPadding(px(20), px(14), px(20), px(14))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s.toString().trim()
                    filter()
                }
            })
        }
        top.add(search, 12)
        root.add(top)

        val list = ListView(this).apply {
            divider = null
            adapter = this@PickerActivity.adapter
            setOnItemClickListener { _, _, i, _ ->
                startActivity(Intent(context, ProfileActivity::class.java).putExtra("pkg", shown[i].second))
                finish()
            }
        }
        root.addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        thread {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = packageManager.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName }
                .filter { it != packageName }
                .distinct()
                .map { appName(this, it) to it }
                .sortedBy { it.first.lowercase() }
            runOnUiThread { all = apps; filter() }
        }
    }

    private fun filter() {
        shown = all.filter { it.first.contains(query, ignoreCase = true) }
        adapter.notifyDataSetChanged()
    }
}
