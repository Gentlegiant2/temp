package com.gentlegiant2.temp

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams

/** One app: its rules, and what everything else does. */
class ProfileActivity : Activity() {
    private lateinit var pkg: String
    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra("pkg") ?: return finish()
        store = Store(this)
    }

    override fun onResume() {
        super.onResume()
        show()
    }

    private fun edit(index: Int) = startActivity(
        Intent(this, RuleActivity::class.java).putExtra("pkg", pkg).putExtra("index", index))

    private fun show() {
        val page = screen()
        back(page)

        val header = page.row()
        header.addView(ImageView(this).apply { setImageDrawable(appIcon(context, pkg)) }, px(56), px(56))
        header.addView(label(appName(this, pkg), 30f, weight = 800),
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(14) })
        page.add(header, 8)

        val saved = store.profile(pkg)
        val profile = saved ?: Profile()

        page.heading("Rules")
        page.text("Checked from the top. The first match wins.", 13f, Palette.MUTED, top = 2)
        profile.rules.forEachIndexed { i, rule ->
            val card = page.card { edit(i) }
            val row = card.row()
            val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val lead = when (rule.match) {
                Match.ANY -> ""
                Match.ALL -> "All of: "
                Match.NONE -> "Without: "
            }
            words.text("${i + 1}.  $lead${rule.words.joinToString(", ")}", 17f, weight = 700)
            words.text(describe(this, rule.alert), 13f, Palette.MUTED, top = 2)
            row.addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            if (i > 0) {
                val up = pillView("↑") {
                    val rules = profile.rules.toMutableList()
                    rules.add(i - 1, rules.removeAt(i))
                    store.save(pkg, profile.copy(rules = rules))
                    show()
                }
                up.contentDescription = "Move rule ${i + 1} up"
                row.addView(up, px(52), px(52))
            }
            card.add(row)
        }
        page.pill("+  New rule", Style.PRIMARY, 14) { edit(RuleActivity.NEW) }

        page.heading("Everything else", Palette.MINT)
        val other = page.card { edit(RuleActivity.OTHER) }
        other.text("All other notifications", 17f, weight = 700)
        other.text(describe(this, profile.other), 13f, Palette.MUTED, top = 2)

        if (saved != null) {
            page.pill("Remove this app", Style.DANGER, 28) {
                AlertDialog.Builder(this)
                    .setTitle("Remove ${appName(this, pkg)}?")
                    .setMessage("Its rules and sounds will be forgotten.")
                    .setPositiveButton("Remove") { _, _ -> store.delete(pkg); finish() }
                    .setNegativeButton("Keep", null)
                    .show()
            }
        }
    }
}
