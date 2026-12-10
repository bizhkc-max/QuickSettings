package com.glasspanel.app

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.provider.Settings
import android.content.res.Configuration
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
    companion object { @Volatile var instance: PanelService? = null; @Volatile var fgPkg: String? = null }

    private lateinit var wm: WindowManager
    private var edge: View? = null
    private var top: View? = null
    private var panel: PanelFrame? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var web: WebView? = null
    private var fg: String? = null
    private var dragging = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        TorchState.init(this)
        try { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(7) } catch (_: Exception) {}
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
        fgPkg = pkg
        if (Guard.flag(this, "autooff", true) && Guard.isOffApp(this, pkg)) { switchOff(pkg); return }
        apply()
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        removeStrips(); apply()
    }

    /** Called when the foreground app, the pause switch or a gesture setting changes. */
    fun apply() {
        if (!::wm.isInitialized) return
        val blocked = Guard.isPaused(this) || Guard.isFinance(this, fg)
        if (blocked) { hidePanel(); removeStrips(); return }
        if (Guard.flag(this, "edge", true)) { if (edge == null) edge = addStrip(true) } else { edge?.let { rm(it) }; edge = null }
        if (Guard.flag(this, "top", true)) { if (top == null) top = addStrip(false) } else { top?.let { rm(it) }; top = null }
    }

    /** Rebuilds the strips after a gesture setting changed. */
    fun removeAndApply() { removeStrips(); apply() }

    private fun rm(v: View) { try { wm.removeView(v) } catch (_: Exception) {} }
    private fun removeStrips() { edge?.let { rm(it) }; top?.let { rm(it) }; edge = null; top = null }

    /** A thin invisible strip. Dragging on it pulls the panel in; the panel fades in under the finger. */
    private fun addStrip(isEdge: Boolean): View {
        val faint = Guard.flag(this, "faint", true)
        val root = FrameLayout(this)
        if (faint) {
            val bar = View(this).apply {
                background = GradientDrawable().apply { setColor(0x55FFFFFF); cornerRadius = dp(3).toFloat() }
            }
            val lp = if (isEdge) FrameLayout.LayoutParams(dp(4), dp(90), Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(2) }
            else FrameLayout.LayoutParams(dp(70), dp(4), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(2) }
            root.addView(bar, lp)
        }
        var x0 = 0f; var y0 = 0f; var started = false; var prog = 0f
        val span = dp(180).toFloat()
        root.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = ev.rawX; y0 = ev.rawY; started = false; prog = 0f }
                MotionEvent.ACTION_MOVE -> {
                    val d = if (isEdge) x0 - ev.rawX else ev.rawY - y0
                    if (!started && d > dp(8)) { started = true; beginDrag() }
                    if (started) {
                        prog = (d / span).coerceIn(0f, 1f)
                        panel?.let {
                            it.alpha = prog
                            if (isEdge) it.translationX = (1f - prog) * dp(60) else it.translationY = -(1f - prog) * dp(60)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (started) { if (prog >= 0.3f && ev.actionMasked == MotionEvent.ACTION_UP) settle() else hidePanel() }
                    started = false
                }
            }
            true
        }
        val lp = if (isEdge) WindowManager.LayoutParams(dp(36), dp(220), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        else {
            val w = (resources.displayMetrics.widthPixels * 0.36f).toInt()
            WindowManager.LayoutParams(w, dp(36), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL }
        }
        try { wm.addView(root, lp) } catch (e: Exception) { android.util.Log.e("GlassPanel", "strip", e) }
        return root
    }

    /** Adds the panel invisibly at the start of a drag. It ignores touches until released. */
    private fun beginDrag() {
        if (panel != null) return
        if (Guard.isPaused(this) || Guard.isFinance(this, fg)) return
        val frame = PanelFrame()
        frame.alpha = 0f
        val w = PanelWeb.create(this, Bridge(this) { hidePanel() })
        frame.addView(w, FrameLayout.LayoutParams(-1, -1))
        val lp = WindowManager.LayoutParams(
            -1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT
        )
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 31) {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            lp.blurBehindRadius = 40
        }
        try { wm.addView(frame, lp); panel = frame; panelLp = lp; web = w } catch (e: Exception) { android.util.Log.e("GlassPanel", "panel", e); w.destroy() }
    }

    /** Finger lifted past the threshold: make the panel solid and interactive. */
    private fun settle() {
        val f = panel ?: return
        val lp = panelLp ?: return
        f.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(140).start()
        lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv() and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        try { wm.updateViewLayout(f, lp); f.requestFocus() } catch (_: Exception) {}
        web?.evaluateJavascript("window.refreshState&&refreshState()", null)
    }

    fun hidePanel() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        web?.let { it.removeAllViews(); it.destroy() }
        panel = null; web = null; panelLp = null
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

    /** A listed payment or bank app came to the front: switch both Glass Panel services off and leave a way back. */
    private fun switchOff(pkg: String) {
        Guard.diag(this, "auto-off: $pkg opened, accessibility switched off")
        try {
            val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel("gp_off", "Accessibility switched off", NotificationManager.IMPORTANCE_LOW))
            val pi = PendingIntent.getActivity(this, 1, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(7, Notification.Builder(this, "gp_off").setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Glass Panel is off while $label is open")
                .setContentText("When you are done, tap here and turn Glass Panel back on.")
                .setContentIntent(pi).setAutoCancel(true).build())
        } catch (_: Exception) { }
        hidePanel(); removeStrips()
        try { ToggleService.instance?.disableSelf() } catch (_: Exception) {}
        try { disableSelf() } catch (_: Exception) {}
        instance = null
    }

    override fun onInterrupt() { hidePanel() }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        hidePanel(); removeStrips(); instance = null
        return super.onUnbind(intent)
    }
}
