package com.glasspanel.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.view.Display
import android.view.WindowManager
import android.widget.ImageView
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Optional second service. Android does not let apps switch Wi-Fi, Bluetooth, mobile data, flight mode and similar,
 * so this opens the system Quick Settings, taps the matching tile for you, and closes it again.
 * It is limited to the System UI package by its config, so it cannot see any other app, banking apps included.
 */
class ToggleService : AccessibilityService() {
    companion object {
        @Volatile var instance: ToggleService? = null
        private val LABELS = mapOf(
            "wifi" to listOf("Wi-Fi", "Wi‑Fi", "WiFi", "Internet"),
            "bluetooth" to listOf("Bluetooth"),
            "data" to listOf("Mobile data", "Cellular data"),
            "flight" to listOf("Flight mode", "Airplane mode"),
            "nfc" to listOf("NFC"),
            "hotspot" to listOf("Mobile Hotspot", "Hotspot"),
            "location" to listOf("Location"),
            "dark" to listOf("Dark mode"),
            "powersave" to listOf("Power saving", "Battery Saver"),
            "protect" to listOf("Power saving", "Battery Saver"),
            "sync" to listOf("Sync", "Auto sync"),
            "extradim" to listOf("Extra dim"),
            "eyecomfort" to listOf("Eye comfort shield", "Night Light"),
            "aod" to listOf("Always On Display"),
            "invert" to listOf("Colour inversion", "Color inversion"),
            "contrast" to listOf("High contrast"),
            "onehand" to listOf("One Hand"),
            "smartview" to listOf("Smart View", "Cast"),
            "wificall" to listOf("Wi-Fi Calling"),
            "dex" to listOf("DeX"),
            "winlink" to listOf("Link to Windows"),
            "powershare" to listOf("Wireless power sharing"),
            "recorder" to listOf("Screen recorder"),
            "modes" to listOf("Modes"),
            "quickshare" to listOf("Quick Share"),
            "nearby" to listOf("Nearby Share", "Quick Share"),
            "dolby" to listOf("Dolby Atmos"),
            "privacy" to listOf("Privacy display"),
            "multi" to listOf("Multi control"),
            "mic" to listOf("Microphone access", "Mic access"),
            "camera" to listOf("Camera access")
        )
        fun labelsFor(id: String): List<String>? = LABELS[id]
    }

    private val h = Handler(Looper.getMainLooper())
    private var coverView: ImageView? = null

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }

    private fun log(m: String) { Guard.diag(this, m) }

    /**
     * Switches a tile for real. Plan A: open Quick Settings and tap the tile (expanding or paging if needed).
     * Plan B: open the tile's own Settings page and tap its switch. A picture of the screen covers all of it.
     * Returns false when it cannot even start, so the caller can open the page instead.
     */
    fun toggle(id: String, labels: List<String>, openPage: () -> Unit): Boolean {
        if (Guard.isFinance(this, PanelService.fgPkg)) { log("$id: skipped, a banking app is in front"); return false }
        cover {
            if (!performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)) {
                log("$id: Quick Settings could not be opened, trying the page")
                planB(id, labels, openPage)
            } else planA(id, labels, openPage, 0)
        }
        return true
    }

    private fun planA(id: String, labels: List<String>, openPage: () -> Unit, n: Int) {
        h.postDelayed({
            val root = rootInActiveWindow
            val pkg = root?.packageName?.toString()
            if (root != null && pkg == "com.android.systemui") {
                if (clickLabel(root, labels)) {
                    log("$id: tapped in Quick Settings (try ${n + 1})")
                    h.postDelayed({ close(); uncover(550) }, 450)
                    return@postDelayed
                }
            }
            when (n) {
                1 -> swipe(0.5f, 0.22f, 0.5f, 0.75f)      // expand the shade fully
                3 -> swipe(0.85f, 0.45f, 0.15f, 0.45f)    // next page of tiles
            }
            if (n < 5) planA(id, labels, openPage, n + 1)
            else {
                log("$id: not found in Quick Settings (window: $pkg), trying the page")
                close()
                h.postDelayed({ planB(id, labels, openPage) }, 500)
            }
        }, if (n == 0) 800L else 450L)
    }

    private fun planB(id: String, labels: List<String>, openPage: () -> Unit) {
        try { openPage() } catch (e: Exception) { log("$id: page failed ${e.javaClass.simpleName}"); uncover(0); return }
        fun step(n: Int) {
            h.postDelayed({
                val root = rootInActiveWindow
                val pkg = root?.packageName?.toString()
                if (root != null && pkg == "com.android.settings") {
                    if (clickLabel(root, labels) || clickFirstSwitch(root)) {
                        log("$id: tapped on the Settings page (try ${n + 1})")
                        h.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK); uncover(500) }, 500)
                        return@postDelayed
                    }
                }
                if (n < 5) step(n + 1)
                else {
                    log("$id: nothing to tap on the page (window: $pkg)")
                    uncover(0)
                    Toast.makeText(this, "Could not switch that automatically. The page is open for you.", Toast.LENGTH_LONG).show()
                }
            }, if (n == 0) 1000L else 500L)
        }
        step(0)
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float) {
        try {
            val m = resources.displayMetrics
            val path = Path().apply { moveTo(m.widthPixels * x1, m.heightPixels * y1); lineTo(m.widthPixels * x2, m.heightPixels * y2) }
            dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 260)).build(), null, null)
        } catch (_: Exception) { }
    }

    private fun clickLabel(root: AccessibilityNodeInfo, labels: List<String>): Boolean {
        for (l in labels) {
            val nodes = root.findAccessibilityNodeInfosByText(l) ?: continue
            for (n in nodes) {
                var x: AccessibilityNodeInfo? = n
                while (x != null && !x.isClickable) x = x.parent
                if (x != null && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
        }
        return false
    }

    private fun clickFirstSwitch(root: AccessibilityNodeInfo): Boolean {
        fun walk(n: AccessibilityNodeInfo?): Boolean {
            if (n == null) return false
            val cls = n.className?.toString() ?: ""
            if (cls.contains("Switch") || cls.contains("Toggle")) {
                var x: AccessibilityNodeInfo? = n
                while (x != null && !x.isClickable) x = x.parent
                if (x != null && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            for (i in 0 until n.childCount) if (walk(n.getChild(i))) return true
            return false
        }
        return walk(root)
    }

    private fun close() {
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        else performGlobalAction(GLOBAL_ACTION_BACK)
    }

    // A picture of the current screen is shown on top while this happens, so the shade and pages are not visible.
    // The picture is never saved or sent anywhere.
    private fun cover(then: () -> Unit) {
        if (Build.VERSION.SDK_INT < 30) { then(); return }
        var done = false
        fun go() { if (!done) { done = true; then() } }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(r: ScreenshotResult) {
                    try {
                        val hw = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)
                        val bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                        r.hardwareBuffer.close()
                        if (bmp != null) showCover(bmp)
                    } catch (_: Exception) { }
                    go()
                }
                override fun onFailure(errorCode: Int) { log("cover: screenshot failed ($errorCode)"); go() }
            })
        } catch (e: Exception) { log("cover: ${e.javaClass.simpleName}"); go() }
        h.postDelayed({ go() }, 1200)
    }

    private fun showCover(b: Bitmap) {
        try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val v = ImageView(this).apply { setImageBitmap(b); scaleType = ImageView.ScaleType.FIT_XY }
            val lp = WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE)
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            wm.addView(v, lp); coverView = v
            h.postDelayed({ uncover(0) }, 9000)
        } catch (_: Exception) { }
    }

    private fun uncover(delay: Long) {
        h.postDelayed({
            coverView?.let { try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } catch (_: Exception) {} }
            coverView = null
        }, delay)
    }
}
