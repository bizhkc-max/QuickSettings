package com.glasspanel.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.*

/** Pick the apps that make Glass Panel switch its accessibility services off while they are open. */
class AppListActivity : Activity() {
    private class Row(val pkg: String, val label: String, val icon: android.graphics.drawable.Drawable)
    private val rows = ArrayList<Row>()
    private lateinit var list: LinearLayout
    private var reg: Typeface = Typeface.DEFAULT
    private var bold: Typeface = Typeface.DEFAULT_BOLD

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun font(f: String, fb: Typeface): Typeface = try { Typeface.createFromAsset(assets, "fonts/$f") } catch (_: Exception) { fb }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Guard.initOffDefaults(this)
        reg = font("Poppins-Regular.ttf", Typeface.DEFAULT); bold = font("Poppins-SemiBold.ttf", Typeface.DEFAULT_BOLD)
        window.statusBarColor = Color.TRANSPARENT
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(44), dp(18), dp(8))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF07120C.toInt(), 0xFF101B2A.toInt(), 0xFF1B1030.toInt()))
        }
        root.addView(TextView(this).apply { text = "Switch accessibility off for"; textSize = 20f; setTextColor(Color.WHITE); typeface = bold })
        root.addView(TextView(this).apply {
            text = "When you open a ticked app, Glass Panel switches its accessibility services off and shows a notification. Tap it afterwards to turn them back on."
            textSize = 12.5f; setTextColor(0xBBFFFFFF.toInt()); typeface = reg; setPadding(0, dp(4), 0, dp(10))
        })
        val search = EditText(this).apply {
            hint = "Search apps"; setHintTextColor(0x66FFFFFF); setTextColor(Color.WHITE); typeface = reg; textSize = 14f; setSingleLine()
            background = GradientDrawable().apply { setColor(0x1AFFFFFF); cornerRadius = dp(18).toFloat(); setStroke(dp(1), 0x33FFFFFF) }
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        root.addView(search, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        val pm = packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val seen = HashSet<String>()
        for (ri in pm.queryIntentActivities(q, 0)) {
            val p = ri.activityInfo.packageName
            if (p == packageName || !seen.add(p)) continue
            rows.add(Row(p, ri.loadLabel(pm).toString(), ri.loadIcon(pm)))
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { show(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        show("")
    }

    private fun show(filter: String) {
        list.removeAllViews()
        val on = Guard.offSet(this)
        val f = filter.trim().lowercase()
        val shown = rows.filter { f.isEmpty() || it.label.lowercase().contains(f) || it.pkg.lowercase().contains(f) }
            .sortedWith(compareBy({ !on.contains(it.pkg) }, { it.label.lowercase() }))
        for (r in shown) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(7), 0, dp(7)) }
            row.addView(ImageView(this).apply { setImageDrawable(r.icon) }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(12) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(this).apply { text = r.label; textSize = 14f; setTextColor(Color.WHITE); typeface = bold; setSingleLine() })
            col.addView(TextView(this).apply { text = r.pkg; textSize = 10.5f; setTextColor(0x88FFFFFF.toInt()); typeface = reg; setSingleLine() })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Switch(this).apply {
                isChecked = on.contains(r.pkg)
                setOnCheckedChangeListener { _, v -> Guard.setOff(this@AppListActivity, r.pkg, v) }
            })
            list.addView(row)
        }
        if (shown.isEmpty()) list.addView(TextView(this).apply { text = "No apps match."; setTextColor(0xAAFFFFFF.toInt()); typeface = reg; setPadding(0, dp(16), 0, 0) })
    }
}
