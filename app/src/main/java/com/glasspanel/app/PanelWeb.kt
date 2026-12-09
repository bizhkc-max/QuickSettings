package com.glasspanel.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.webkit.WebView
import android.webkit.WebViewClient

object PanelWeb {
    @SuppressLint("SetJavaScriptEnabled")
    fun create(ctx: Context, bridge: Bridge): WebView {
        val w = WebView(ctx)
        w.setBackgroundColor(Color.TRANSPARENT)
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.allowFileAccess = true
        w.settings.allowContentAccess = false
        w.isLongClickable = false
        w.setOnLongClickListener { true }
        w.isHapticFeedbackEnabled = false
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, url: String?): Boolean = true
        }
        w.addJavascriptInterface(bridge, "AndroidBridge")
        w.loadUrl("file:///android_asset/panel.html")
        return w
    }
}
