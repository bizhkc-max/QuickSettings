package com.glasspanel.app

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.WebView

/** The panel as a normal screen. Works with no accessibility service and no overlay permission. */
class PanelActivity : Activity() {
    private var web: WebView? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        TorchState.init(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (Build.VERSION.SDK_INT >= 31) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val a = window.attributes; a.blurBehindRadius = 40; window.attributes = a
        }
        val w = PanelWeb.create(this, Bridge(this) { finish() })
        web = w
        setContentView(w)
    }

    override fun onResume() {
        super.onResume()
        web?.evaluateJavascript("window.refreshState&&refreshState()", null)
    }

    override fun onDestroy() {
        web?.let { it.removeAllViews(); it.destroy() }
        super.onDestroy()
    }
}
