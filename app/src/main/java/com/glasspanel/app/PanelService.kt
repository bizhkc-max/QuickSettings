package com.glasspanel.app

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.FrameLayout

class PanelService : AccessibilityService() {
    companion object { @Volatile var instance: PanelService? = null }

    private lateinit var wm: WindowManager
    private var handle: View? = null
    private var panel: PanelFrame? = null
    private var web: WebView? = null
    private var fg: String? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        TorchState.init(this)
        apply()
    }

    private fun imePackages(): Set<String> = try {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.map { it.packageName }.toSet()
    } catch (_: Exception) { emptySet() }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        // Ignore our own windows, the system shade and keyboards so they cannot hide the true foreground app.
        if (pkg == packageName || pkg == "com.android.systemui" || pkg in imePackages()) return
        fg = pkg
        apply()
    }

    /** Called when the foreground app or the pause switch changes. */
    fun apply() {
        val blocked = Guard.isPaused(this) || Guard.isFinance(this, fg)
        if (blocked) { hidePanel(); removeHandle() } else addHandle()
    }

    private fun addHandle() {
        if (handle != null) return
        val v = View(this)
        val pill = GradientDrawable().apply {
            setColor(0x66FFFFFF); cornerRadius = dp(3).toFloat()
        }
        val inner = FrameLayout(this)
        val bar = View(this).apply { background = pill }
        inner.addView(bar, FrameLayout.LayoutParams(dp(4), dp(90), Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(2) })
        var x0 = 0f; var y0 = 0f; var done = false
        inner.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = ev.rawX; y0 = ev.rawY; done = false }
                MotionEvent.ACTION_MOVE -> if (!done && ((x0 - ev.rawX) > dp(40) || (ev.rawY - y0) > dp(40))) { done = true; showPanel() }
            }
            true
        }
        val lp = WindowManager.LayoutParams(
            dp(28), dp(170), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        try { wm.addView(inner, lp); handle = inner } catch (_: Exception) {}
        v.visibility = View.GONE
    }

    private fun removeHandle() {
        handle?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        handle = null
    }

    fun showPanel() {
        if (panel != null) return
        if (Guard.isPaused(this) || Guard.isFinance(this, fg)) return
        val frame = PanelFrame()
        val bridge = Bridge(this) { hidePanel() }
        val w = PanelWeb.create(this, bridge)
        frame.addView(w, FrameLayout.LayoutParams(-1, -1))
        val lp = WindowManager.LayoutParams(
            -1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT
        )
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 31) {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            lp.blurBehindRadius = 40
        }
        try { wm.addView(frame, lp); panel = frame; web = w; frame.requestFocus() } catch (_: Exception) { w.destroy() }
    }

    fun hidePanel() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        web?.let { it.removeAllViews(); it.destroy() }
        panel = null; web = null
    }

    private inner class PanelFrame : FrameLayout(this@PanelService) {
        init { isFocusableInTouchMode = true }
        override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
            if (ev.keyCode == KeyEvent.KEYCODE_BACK) {
                if (ev.action == KeyEvent.ACTION_UP) hidePanel()
                return true
            }
            return super.dispatchKeyEvent(ev)
        }
    }

    override fun onInterrupt() { hidePanel() }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        hidePanel(); removeHandle(); instance = null
        return super.onUnbind(intent)
    }
}
