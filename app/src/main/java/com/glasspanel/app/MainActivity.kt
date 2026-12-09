package com.glasspanel.app

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var excl: EditText

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun btn(label: String, f: () -> Unit): Button = Button(this).apply {
        text = label; isAllCaps = false; setOnClickListener { f() }
    }

    private fun go(i: Intent) { try { startActivity(i) } catch (_: Exception) { Toast.makeText(this, "Could not open that screen.", Toast.LENGTH_SHORT).show() } }

    private fun head(t: String) = TextView(this).apply { text = t; textSize = 17f; setPadding(0, dp(18), 0, dp(4)); setTypeface(typeface, android.graphics.Typeface.BOLD) }
    private fun note(t: String) = TextView(this).apply { text = t; textSize = 13.5f; setPadding(0, 0, 0, dp(6)) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(28)) }
        col.addView(TextView(this).apply { text = "Glass Panel"; textSize = 26f; setTypeface(typeface, android.graphics.Typeface.BOLD) })
        status = TextView(this).apply { textSize = 14f; setPadding(0, dp(8), 0, dp(4)) }
        col.addView(status)

        col.addView(head("Set up"))
        col.addView(note("Do these once, in order. Step 1 is only needed because the app was installed from a file."))
        col.addView(btn("1. Allow restricted settings (App info, three dots)") {
            go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        col.addView(btn("2. Turn on the Glass Panel accessibility service") { go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        col.addView(btn("3. Allow modify system settings (brightness, rotation)") {
            go(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        })
        col.addView(btn("4. Allow Do not disturb access") { go(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) })
        col.addView(btn("5. Allow notifications and nearby devices") {
            val p = ArrayList<String>()
            if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 31) p.add(Manifest.permission.BLUETOOTH_CONNECT)
            if (p.isNotEmpty()) requestPermissions(p.toTypedArray(), 1)
        })
        col.addView(btn("6. Notification access (shows the song on the media card)") { go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
        col.addView(btn("7. Allow Location and Phone (optional)") {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_PHONE_STATE), 2)
        })
        col.addView(btn("Open the panel now") { startActivity(Intent(this, PanelActivity::class.java)) })

        col.addView(head("Banking and payment apps"))
        col.addView(note("The edge handle and the panel switch themselves off whenever a banking, UPI, wallet or trading app is in front, so nothing of Glass Panel is drawn over them. Common apps are covered already. Add more package names below, one per line."))
        val pause = Switch(this).apply {
            text = "Pause the edge handle everywhere"
            isChecked = Guard.isPaused(this@MainActivity)
            setOnCheckedChangeListener { _, v -> Guard.setPaused(this@MainActivity, v); PanelService.instance?.apply() }
        }
        col.addView(pause)
        excl = EditText(this).apply {
            hint = "com.example.bankapp"
            setText(Guard.extra(this@MainActivity)); minLines = 3; gravity = android.view.Gravity.TOP
        }
        col.addView(excl)
        col.addView(btn("Save excluded apps") {
            Guard.setExtra(this, excl.text.toString()); PanelService.instance?.apply()
            Toast.makeText(this, "Saved.", Toast.LENGTH_SHORT).show()
        })
        col.addView(note("If one of your banking apps still refuses to open while any accessibility service is on, tap Pause above, or use the Quick Settings tile instead: add the Glass Panel tile from the Quick Settings editor. The tile needs no accessibility service."))

        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onResume() {
        super.onResume()
        val acc = (Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").contains(packageName)
        val wr = Settings.System.canWrite(this)
        val dnd = (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
        val nl = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)
        fun m(v: Boolean) = if (v) "on" else "not yet"
        status.text = "Accessibility: ${m(acc)}\nModify system settings: ${m(wr)}\nDo not disturb access: ${m(dnd)}\nNotification access: ${m(nl)}"
    }
}
