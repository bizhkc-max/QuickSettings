package com.glasspanel.app

import android.accessibilityservice.AccessibilityService
import android.os.Build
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
        if (!performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)) return false
        attempt(labels, 0)
        return true
    }

    private fun attempt(labels: List<String>, n: Int) {
        h.postDelayed({
            val root = rootInActiveWindow
            if (root != null && root.packageName == "com.android.systemui" && clickLabel(root, labels)) {
                h.postDelayed({ close() }, 500)
            } else if (n < 4) {
                attempt(labels, n + 1)
            } else {
                close()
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
