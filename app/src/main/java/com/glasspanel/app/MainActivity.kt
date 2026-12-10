package com.glasspanel.app

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private val ACCENT = 0xFF47EA78.toInt()
    private val AMBER = 0xFFFFC857.toInt()
    private lateinit var list: LinearLayout
    private var reg: Typeface = Typeface.DEFAULT
    private var bold: Typeface = Typeface.DEFAULT_BOLD
    private var excl: EditText? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun font(f: String, fb: Typeface): Typeface = try { Typeface.createFromAsset(assets, "fonts/$f") } catch (_: Exception) { fb }

    private fun bg(color: Int, r: Int, stroke: Int = 0): GradientDrawable = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun tv(t: String, sp: Float, color: Int, b: Boolean = false) = TextView(this).apply {
        text = t; textSize = sp; setTextColor(color); typeface = if (b) bold else reg
    }

    private fun go(i: Intent) {
        try { startActivity(i) } catch (_: Exception) { Toast.makeText(this, "Could not open that screen.", Toast.LENGTH_SHORT).show() }
    }

    // ---------- status checks ----------
    private fun accOn() = (Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").contains(packageName)
    private fun toggleOn() = (Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").contains("ToggleService")
    private fun batteryOk() = (getSystemService(POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(packageName)
    private fun writeOn() = Settings.System.canWrite(this)
    private fun dndOn() = (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
    private fun listenOn() = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)
    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun notifOn() = Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS)
    private fun nearbyOn() = Build.VERSION.SDK_INT < 31 || has(Manifest.permission.BLUETOOTH_CONNECT)
    private fun locPhoneOn() = has(Manifest.permission.ACCESS_FINE_LOCATION) && has(Manifest.permission.READ_PHONE_STATE)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Guard.initOffDefaults(this)
        reg = font("Poppins-Regular.ttf", Typeface.DEFAULT)
        bold = font("Poppins-SemiBold.ttf", Typeface.DEFAULT_BOLD)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(44), dp(18), dp(40)) }
        val sc = ScrollView(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF07120C.toInt(), 0xFF101B2A.toInt(), 0xFF1B1030.toInt()))
            addView(list)
        }
        setContentView(sc)
    }

    override fun onResume() { super.onResume(); build() }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(0x1AFFFFFF, 24, 0x22FFFFFF)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun pill(text: String, color: Int) = tv(text, 11f, 0xFF06180C.toInt(), true).apply {
        background = bg(color, 12); setPadding(dp(10), dp(3), dp(10), dp(3))
    }

    private fun button(label: String, primary: Boolean, f: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; typeface = bold; textSize = 14f
        setTextColor(if (primary) 0xFF06180C.toInt() else Color.WHITE)
        background = if (primary) bg(ACCENT, 22) else bg(0x14FFFFFF, 22, 0x33FFFFFF)
        stateListAnimator = null
        layoutParams = LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) }
        setOnClickListener { f() }
    }

    private fun head(t: String, sub: String? = null) {
        list.addView(tv(t, 17f, Color.WHITE, true).apply { setPadding(dp(4), dp(16), 0, dp(sub?.let { 2 } ?: 8)) })
        if (sub != null) list.addView(tv(sub, 12.5f, 0xAAFFFFFF.toInt()).apply { setPadding(dp(4), 0, dp(4), dp(8)) })
    }

    /** One permission as a card: what it is for, exactly what to tap, and a status pill. */
    private fun perm(title: String, tag: String, on: Boolean, why: String, steps: String, label: String, f: () -> Unit) {
        val c = card()
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(tv(title, 15f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(if (on) pill("On", ACCENT) else pill(tag, AMBER))
        c.addView(top)
        c.addView(tv(why, 12.5f, 0xBBFFFFFF.toInt()).apply { setPadding(0, dp(4), 0, 0) })
        if (!on) {
            c.addView(tv(steps, 12.5f, 0xFFB9F5CB.toInt()).apply {
                setPadding(dp(12), dp(10), dp(12), dp(10)); background = bg(0x2247EA78, 14)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            })
            c.addView(button(label, true, f))
        }
        list.addView(c)
    }

    private fun switchRow(c: LinearLayout, label: String, sub: String, checked: Boolean, f: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(label, 14f, Color.WHITE, true))
        col.addView(tv(sub, 12f, 0xAAFFFFFF.toInt()))
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Switch(this).apply { isChecked = checked; setOnCheckedChangeListener { _, v -> f(v) } })
        c.addView(row)
    }

    private fun build() {
        list.removeAllViews()
        list.addView(tv("Glass Panel", 32f, Color.WHITE, true))
        list.addView(tv("Quick settings, in glass.", 14f, ACCENT).apply { setPadding(dp(2), 0, 0, dp(14)) })

        val hero = card()
        hero.addView(tv("Open the panel", 16f, Color.WHITE, true))
        hero.addView(tv("This works right now, with no permissions. Add the Glass Panel tile to Quick Settings (pull down the shade, tap the pencil, drag the Glass Panel tile in) to open it from anywhere.", 12.5f, 0xBBFFFFFF.toInt()).apply { setPadding(0, dp(4), 0, 0) })
        hero.addView(button("Open panel", true) { startActivity(Intent(this, PanelActivity::class.java)) })
        list.addView(hero)

        head("Pull-down gestures", "Needs the accessibility service. Drag from the thin lines. The panel fades in under your finger.")
        val g = card()
        g.addView(tv(if (PanelService.instance != null) "Gesture service: running" else "Gesture service: NOT running. Turn on Accessibility below, and set battery to Unrestricted.", 12.5f, if (PanelService.instance != null) ACCENT else AMBER, true).apply { setPadding(0, 0, 0, dp(6)) })
        switchRow(g, "Top, middle of the screen", "Drag down from the top centre", Guard.flag(this, "top", true)) { Guard.setFlag(this, "top", it); PanelService.instance?.let { s -> s.removeAndApply() } }
        switchRow(g, "Right edge", "Drag left from the right edge", Guard.flag(this, "edge", true)) { Guard.setFlag(this, "edge", it); PanelService.instance?.let { s -> s.removeAndApply() } }
        switchRow(g, "Show faint handle lines", "A thin line shows where to drag. Turn off to hide it", Guard.flag(this, "faint", true)) { Guard.setFlag(this, "faint", it); PanelService.instance?.let { s -> s.removeAndApply() } }
        list.addView(g)

        head("Permissions", "Do them in order. Each card says exactly where to tap.")
        perm("Accessibility service", "Needed for gestures", accOn(),
            "Draws the panel over other apps for the pull-down gestures, and runs Screenshot and the Power menu. It never reads your screen. Skip it if you only use the tile; the panel still works, and banking apps are not affected at all.",
            "1. Tap the button below.\n2. Open Installed apps (or Downloaded apps).\n3. Tap Glass Panel.\n4. Switch it On and tap Allow.\nIf the switch is greyed out: open App info for Glass Panel, tap the three dots at the top right, tap Allow restricted settings, confirm, then repeat.",
            "Open accessibility settings") { go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        perm("Keep it running", "Recommended", batteryOk(),
            "Samsung and other phones put apps to sleep, which switches off the gesture service. Setting Unrestricted keeps the gestures working.",
            "1. Tap the button below and choose Allow.\nIf it does not appear: Settings, Apps, Glass Panel, Battery, Unrestricted. Also remove Glass Panel from Sleeping apps.",
            "Allow background running") { go(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
        perm("Direct switching", "Recommended", toggleOn(),
            "Android does not let any app switch Wi-Fi, Bluetooth, mobile data, flight mode, NFC or hotspot. With this on, tapping those tiles briefly opens Quick Settings, taps the real tile and closes it, so they switch with one tap. This second service can only see the Android Quick Settings shade, never other apps. Some banking apps dislike any accessibility service; if yours does, turn this off and use the long-press page instead.",
            "1. Tap the button below.\n2. Open Installed apps (or Downloaded apps).\n3. Tap Glass Panel toggles.\n4. Switch it On and tap Allow.",
            "Open accessibility settings") { go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        val dg = card()
        dg.addView(tv(if (ToggleService.instance != null) "Direct switching: running" else "Direct switching: NOT running (turn on \"Glass Panel toggles\" in Accessibility)", 12.5f, if (ToggleService.instance != null) ACCENT else AMBER, true))
        dg.addView(tv("Last switching attempts. Send me this text if a tile does not switch:", 11.5f, 0xAAFFFFFF.toInt()).apply { setPadding(0, dp(6), 0, dp(4)) })
        dg.addView(tv(Guard.getDiag(this).ifBlank { "(nothing yet)" }, 11f, 0xFFB9F5CB.toInt()).apply { setTextIsSelectable(true) })
        list.addView(dg)
        perm("Modify system settings", "Needed for brightness", writeOn(),
            "Lets the brightness slider and Portrait lock change the phone settings.",
            "1. Tap the button below.\n2. Switch on Allow modifying system settings.\n3. Press back.",
            "Allow modify system settings") { go(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) }
        perm("Do not disturb access", "For Do not disturb", dndOn(),
            "Lets the Do not disturb and Sound tiles change the sound mode.",
            "1. Tap the button below.\n2. Tap Glass Panel.\n3. Switch on Allow Do not disturb access.",
            "Allow Do not disturb") { go(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        perm("Notification access", "For the media card", listenOn(),
            "Lets the media card show the song title and artist that is playing. Glass Panel reads media controls only, not your notifications.",
            "1. Tap the button below.\n2. Tap Glass Panel.\n3. Switch it On and tap Allow.",
            "Allow notification access") { go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        perm("Notifications and Nearby devices", "For Bluetooth", notifOn() && nearbyOn(),
            "Nearby devices shows whether Bluetooth is on and finds earbuds.",
            "Tap the button below, then tap Allow on each Android prompt.",
            "Allow") {
            val p = ArrayList<String>()
            if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 31) p.add(Manifest.permission.BLUETOOTH_CONNECT)
            if (p.isNotEmpty()) requestPermissions(p.toTypedArray(), 1)
        }
        perm("Location and Phone", "Optional", locPhoneOn(),
            "Used by the Location, Wi‑Fi and calling tiles. You can skip this.",
            "Tap the button below, then tap While using the app and Allow.",
            "Allow") { requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_PHONE_STATE), 2) }

        head("Payment and bank apps", "These apps often refuse to open while any accessibility service is on.")
        val ao = card()
        switchRow(ao, "Switch accessibility off when they open", "Glass Panel turns itself off and shows a notification. Tap it later to turn it back on.", Guard.flag(this, "autooff", true)) { Guard.setFlag(this, "autooff", it) }
        ao.addView(button("Choose apps (" + Guard.offSet(this).size + " ticked)", false) { startActivity(Intent(this, AppListActivity::class.java)) })
        list.addView(ao)
        head("Banking and payment apps", "The gestures and panel switch off whenever one of these is in front.")
        val bk = card()
        bk.addView(tv("Common banking, UPI, wallet and trading apps are covered. Add more package names below, one per line.", 12.5f, 0xBBFFFFFF.toInt()))
        switchRow(bk, "Pause gestures everywhere", "Use if a bank app still complains", Guard.isPaused(this)) { Guard.setPaused(this, it); PanelService.instance?.apply() }
        excl = EditText(this).apply {
            hint = "com.example.bankapp"; setHintTextColor(0x66FFFFFF); setTextColor(Color.WHITE); typeface = reg; textSize = 13f
            setText(Guard.extra(this@MainActivity)); minLines = 3; gravity = Gravity.TOP
            background = bg(0x14FFFFFF, 14, 0x22FFFFFF); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        bk.addView(excl, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        bk.addView(button("Save excluded apps", false) {
            Guard.setExtra(this, excl?.text.toString()); PanelService.instance?.apply()
            Toast.makeText(this, "Saved.", Toast.LENGTH_SHORT).show()
        })
        list.addView(bk)
    }
}
