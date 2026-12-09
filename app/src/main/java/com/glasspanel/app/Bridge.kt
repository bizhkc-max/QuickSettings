package com.glasspanel.app

import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.webkit.JavascriptInterface
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** The only door between the panel page and the phone. Every tile id ends up here. */
class Bridge(private val ctx: Context, private val onClose: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val audio get() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun toast(m: String) = ui.post { Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show() }

    private fun start(i: Intent): Boolean {
        return try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i); true
        } catch (_: Exception) { false }
    }

    private fun settings(vararg actions: String): Boolean {
        for (a in actions) if (start(Intent(a))) return true
        return start(Intent(Settings.ACTION_SETTINGS))
    }

    private fun app(vararg pkgs: String): Boolean {
        for (p in pkgs) {
            val i = ctx.packageManager.getLaunchIntentForPackage(p)
            if (i != null && start(i)) return true
        }
        return false
    }

    private fun selector(cat: String): Boolean = try {
        start(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, cat))
    } catch (_: Exception) { false }

    private fun panel(a29: String, fallback: String): Boolean =
        if (Build.VERSION.SDK_INT >= 29) settings(a29, fallback) else settings(fallback)

    private fun canWrite() = Settings.System.canWrite(ctx)
    private fun needWrite(): Boolean {
        toast("Allow \"Modify system settings\" for Glass Panel, then try again.")
        return start(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName)))
    }

    private fun service() = PanelService.instance

    // ---------- state shown on the tiles ----------
    @JavascriptInterface
    fun getState(): String {
        val on = JSONArray()
        fun add(id: String, v: Boolean) { if (v) on.put(id) }
        try { add("torch", TorchState.on) } catch (_: Exception) {}
        try { add("sound", audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) } catch (_: Exception) {}
        try {
            val w = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            add("wifi", w.isWifiEnabled)
        } catch (_: Exception) {}
        try {
            val b = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            add("bluetooth", b != null && b.isEnabled)
        } catch (_: Exception) {}
        try { add("flight", Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1) } catch (_: Exception) {}
        try {
            val l = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            add("location", if (Build.VERSION.SDK_INT >= 28) l.isLocationEnabled else true)
        } catch (_: Exception) {}
        try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            add("data", caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true)
            add("vpn", caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)
        } catch (_: Exception) {}
        try {
            val n = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            add("dnd", n.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                n.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
        } catch (_: Exception) {}
        try { add("portrait", Settings.System.getInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0) } catch (_: Exception) {}
        try { add("dark", (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES) } catch (_: Exception) {}
        try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            val ps = pm.isPowerSaveMode
            add("powersave", ps); add("protect", ps)
        } catch (_: Exception) {}
        try { add("nfc", NfcAdapter.getDefaultAdapter(ctx)?.isEnabled == true) } catch (_: Exception) {}
        try { add("sync", ContentResolverSync.on()) } catch (_: Exception) {}
        try { add("invert", Settings.Secure.getInt(ctx.contentResolver, "accessibility_display_inversion_enabled", 0) == 1) } catch (_: Exception) {}
        try { add("extradim", Settings.Secure.getInt(ctx.contentResolver, "reduce_bright_colors_activated", 0) == 1) } catch (_: Exception) {}
        try { add("contrast", Settings.Secure.getInt(ctx.contentResolver, "high_text_contrast_enabled", 0) == 1) } catch (_: Exception) {}

        var vol = 50
        try {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            vol = audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
        } catch (_: Exception) {}
        var br = 50
        try { br = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) * 100 / 255 } catch (_: Exception) {}

        return JSONObject().put("on", on).put("volume", vol).put("brightness", br).toString()
    }

    @JavascriptInterface
    fun getMedia(): String {
        val o = JSONObject().put("title", "").put("artist", "").put("playing", false).put("access", false)
        try {
            val m = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val list = m.getActiveSessions(ComponentName(ctx, MediaListener::class.java))
            o.put("access", true)
            val c = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
            if (c != null) {
                o.put("title", c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "")
                o.put("artist", c.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "")
                o.put("playing", c.playbackState?.state == PlaybackState.STATE_PLAYING)
            }
        } catch (_: Exception) { }
        return o.toString()
    }

    // ---------- sliders ----------
    @JavascriptInterface
    fun setValue(id: String, v: Int) {
        val p = v.coerceIn(0, 100)
        ui.post {
            try {
                when (id) {
                    "volume" -> {
                        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, p * max / 100, 0)
                    }
                    "brightness" -> {
                        if (!canWrite()) { needWrite(); return@post }
                        Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                        Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (p * 255 / 100).coerceAtLeast(1))
                    }
                }
            } catch (_: Exception) { }
        }
    }

    // ---------- tap ----------
    @JavascriptInterface
    fun act(id: String, on: Boolean): Boolean {
        ui.post { doAct(id, on) }
        return true
    }

    private fun closeThen(delay: Long, f: () -> Unit) {
        onClose()
        ui.postDelayed(f, delay)
    }

    private fun doAct(id: String, on: Boolean) {
        when (id) {
            "torch" -> if (!TorchState.set(ctx, on)) toast("This phone has no torch available.")
            "sound" -> toggleRinger()
            "dnd" -> toggleDnd(on)
            "bluetooth" -> toggleBluetooth(on)
            "wifi" -> toggleWifi(on)
            "portrait" -> {
                if (!canWrite()) { needWrite(); return }
                Settings.System.putInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 0 else 1)
            }
            "power" -> {
                val s = service()
                if (s == null) toast("Turn on the Glass Panel accessibility service to use this.")
                else closeThen(250) { s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG) }
            }
            "shot" -> {
                val s = service()
                if (s == null) toast("Turn on the Glass Panel accessibility service to take screenshots.")
                else closeThen(500) { s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }
            }
            "media_play" -> media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "media" -> start(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            "media_next" -> media(KeyEvent.KEYCODE_MEDIA_NEXT)
            "media_prev" -> media(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            else -> if (!viaShade(id) && !launch(id)) toast("Could not open that on this phone.")
        }
    }

    /** Switches the tile for real through the optional Quick Settings helper service. */
    private fun viaShade(id: String): Boolean {
        val labels = ToggleService.labelsFor(id)
        val t = ToggleService.instance
        if (labels == null || t == null) { Guard.diag(ctx, "$id: Direct switching is ${if (t == null) "OFF" else "missing a label"}"); return false }
        onClose()
        ui.postDelayed({ if (!t.toggle(id, labels) { page(id) }) page(id) }, 200)
        return true
    }

    @JavascriptInterface
    fun openPage(id: String): Boolean {
        ui.post { onClose(); if (!page(id)) toast("Could not open that page on this phone.") }
        return true
    }

    private fun toggleRinger() {
        try {
            val a = audio
            a.ringerMode = if (a.ringerMode == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
        } catch (_: Exception) {
            toast("Allow Do not disturb access to change the sound mode.")
            start(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
    }

    @Suppress("DEPRECATION")
    private fun toggleWifi(on: Boolean) {
        val ok = try {
            (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).setWifiEnabled(on)
        } catch (e: Exception) { false }
        Guard.diag(ctx, "wifi direct set($on) -> $ok")
        if (!ok && !viaShade("wifi")) {
            toast("Opening the Wi\u2011Fi page. Turn on Direct switching in Glass Panel for one-tap switching.")
            onClose(); page("wifi")
        }
    }

    @Suppress("DEPRECATION")
    private fun toggleBluetooth(on: Boolean) {
        val ok = try {
            val a = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            if (a == null) false else if (on) a.enable() else a.disable()
        } catch (e: Exception) { false }
        Guard.diag(ctx, "bluetooth direct set($on) -> $ok")
        if (!ok && !viaShade("bluetooth")) {
            toast("Android does not let apps switch Bluetooth. Turn on \"Direct switching\" in Glass Panel, or use this page.")
            start(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
    }

    private fun toggleDnd(on: Boolean) {
        val n = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!n.isNotificationPolicyAccessGranted) {
            toast("Allow Do not disturb access for Glass Panel, then try again.")
            start(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return
        }
        n.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
    }

    private fun media(code: Int) {
        try {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        } catch (_: Exception) { }
    }

    /** Tiles that cannot be flipped by a normal app open the app or exact Settings page instead. */
    private fun launch(id: String): Boolean {
        onClose()
        return when (id) {
            "calc" -> selector(Intent.CATEGORY_APP_CALCULATOR)
            "gallery" -> selector(Intent.CATEGORY_APP_GALLERY)
            "alarm" -> start(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            "search", "songsearch" -> app("com.google.android.googlequicksearchbox") || start(Intent(Intent.ACTION_WEB_SEARCH))
            "lens" -> app("com.google.ar.lens", "com.google.android.googlequicksearchbox")
            "qr" -> start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) || app("com.google.ar.lens")
            "chat" -> app("com.openai.chatgpt")
            "interp" -> app("com.google.android.apps.translate")
            "note" -> app("com.google.android.keep", "com.samsung.android.app.notes")
            "secure" -> app("com.samsung.knox.securefolder")
            "storage" -> settings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            "steps" -> app("com.google.android.apps.fitness", "com.sec.android.app.shealth")
            "settings" -> start(Intent(Settings.ACTION_SETTINGS))
            "winlink" -> app("com.microsoft.appmanager") || settings(Settings.ACTION_SETTINGS)
            "dex" -> app("com.sec.android.desktopmode.uiservice") || settings(Settings.ACTION_DISPLAY_SETTINGS)
            "remote" -> app("com.samsung.android.oneconnect") || settings(Settings.ACTION_BLUETOOTH_SETTINGS)
            "amp" -> app("com.google.android.apps.accessibility.soundamplifier") || settings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "transcribe" -> app("com.google.audio.hearing.visualization.accessibility.scribe") || settings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "recorder" -> {
                val s = service()
                if (s != null) { s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); true }
                else settings(Settings.ACTION_SETTINGS)
            }
            else -> page(id)
        }
    }

    /** Exact system page for each tile. Used for taps on tiles Android won't let apps flip, and for long-press. */
    private fun page(id: String): Boolean {
        return when (id) {
            "wifi", "data" -> panel("android.settings.panel.action.INTERNET_CONNECTIVITY", Settings.ACTION_WIFI_SETTINGS)
            "flight" -> settings(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            "bluetooth", "remote", "musicshare" -> settings(Settings.ACTION_BLUETOOTH_SETTINGS)
            "location" -> settings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "nfc" -> panel("android.settings.panel.action.NFC", Settings.ACTION_NFC_SETTINGS)
            "hotspot" -> start(Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.TetherSettings"))) ||
                settings(Settings.ACTION_WIRELESS_SETTINGS)
            "powersave", "protect", "powershare" -> settings(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            "sync" -> settings(Settings.ACTION_SYNC_SETTINGS)
            "smartview" -> settings(Settings.ACTION_CAST_SETTINGS)
            "vpn" -> settings(Settings.ACTION_VPN_SETTINGS)
            "mic", "camera", "privacy" -> settings(Settings.ACTION_PRIVACY_SETTINGS)
            "dark", "brightness", "aod", "eyecomfort", "portrait" -> settings(Settings.ACTION_DISPLAY_SETTINGS)
            "extradim", "invert", "contrast", "caption", "soundnotif", "onehand", "selectspeak", "multi", "enhance" ->
                settings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "sound", "volume", "dolby" -> settings(Settings.ACTION_SOUND_SETTINGS)
            "dnd", "modes" -> settings("android.settings.ZEN_MODE_SETTINGS", Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            "wificall", "calldev" -> settings(Settings.ACTION_WIRELESS_SETTINGS)
            "nearby", "quickshare" -> settings("com.google.android.gms.settings.NEARBY_SHARE", Settings.ACTION_BLUETOOTH_SETTINGS)
            "storage" -> settings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            "work" -> settings("android.settings.MANAGED_PROFILE_SETTINGS", Settings.ACTION_SETTINGS)
            "recorder", "torch" -> settings(Settings.ACTION_SETTINGS)
            else -> launchApp(id)
        }
    }

    private fun launchApp(id: String): Boolean = when (id) {
        "calc", "gallery", "alarm", "search", "songsearch", "lens", "qr", "chat", "interp", "note", "secure",
        "steps", "settings", "winlink", "dex", "amp", "transcribe" -> launch(id)
        else -> start(Intent(Settings.ACTION_SETTINGS))
    }

    @JavascriptInterface
    fun close() { ui.post { onClose() } }

    @JavascriptInterface
    fun openSetup() {
        ui.post { onClose(); start(Intent(ctx, MainActivity::class.java)) }
    }
}

private object ContentResolverSync {
    fun on(): Boolean = android.content.ContentResolver.getMasterSyncAutomatically()
}
