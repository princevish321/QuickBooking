package com.quickbooking.app.ui.webview

import android.webkit.JavascriptInterface

class QbBridge(
    private val eventSink: (String, String) -> Unit
) {
    @JavascriptInterface
    fun post(type: String?, payload: String?) {
        val safeType = type?.trim().orEmpty()
        if (safeType.isEmpty()) return
        eventSink(safeType, payload?.trim().orEmpty())
    }

    @JavascriptInterface
    fun onEvent(type: String?, payload: String?) {
        post(type, payload)
    }
}
