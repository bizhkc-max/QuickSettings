package com.glasspanel.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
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

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }

    /** Returns false when it cannot even start, so the caller can open the Settings page instead. */
    fun toggle(labels: List<String>): Boolean {
        if (Guard.isFinance(this, PanelService.fgPkg)) return false
        cover {
            if (!performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)) { uncover(0) } else attempt(labels, 0)
        }
        return true
    }

    // A picture of the current screen is shown on top while Quick Settings opens, taps and closes,
    // so the shade is not visible and the switch feels instant. The picture is never saved or sent anywhere.
    private var coverView: ImageView? = null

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
                override fun onFailure(errorCode: Int) { go() }
            })
        } catch (_: Exception) { go() }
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
            h.postDelayed({ uncover(0) }, 6000)
        } catch (_: Exception) { }
    }

    private fun uncover(delay: Long) {
        h.postDelayed({
            coverView?.let { try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } catch (_: Exception) {} }
            coverView = null
        }, delay)
    }

    private fun attempt(labels: List<String>, n: Int) {
        h.postDelayed({
            val root = rootInActiveWindow
            if (root != null && root.packageName == "com.android.systemui" && clickLabel(root, labels)) {
                h.postDelayed({ close(); uncover(550) }, 450)
            } else if (n < 4) {
                attempt(labels, n + 1)
            } else {
                close(); uncover(550)
                Toast.makeText(this, "Could not find that tile in Quick Settings. Long-press the tile to open its page.", Toast.LENGTH_LONG).show()
            }
        }, if (n == 0) 800L else 450L)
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

    private fun close() {
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        else performGlobalAction(GLOBAL_ACTION_BACK)
    }
}
