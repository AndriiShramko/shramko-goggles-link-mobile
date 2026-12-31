/* Shramko Goggles Link for Android: the app shell (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.shramko.goggleslink.mobile.usb.PickResult
import com.shramko.goggleslink.mobile.usb.UsbGogglesFinder
import com.shramko.goggleslink.mobile.usb.maskedProductName
import org.json.JSONObject

/**
 * The Android app shell (issue #7, stage M2) plus the read-only USB goggles pick
 * (issue #10, stage M3.1).
 *
 * It shows the shared UI from `ui/` (served from the app's assets through
 * [WebViewAssetLoader]) in a full-screen WebView, and answers the page's "detect"
 * command through a small JS bridge: [UsbGogglesFinder] lists the DJI devices on the
 * bus read-only and [com.shramko.goggleslink.mobile.usb.selectGoggles] picks the one
 * goggles by its name on the bus. The bridge is the first of the commands
 * `docs/plan.md` describes; screen capture and the stream (#9, #11) come later.
 * External links open in the phone's browser. There is still no screen capture and
 * no signing keys.
 *
 * The "Prototype: does not stream yet" banner lives in `ui/` and stays until the
 * app really streams.
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var assetLoader: WebViewAssetLoader
    private lateinit var usbFinder: UsbGogglesFinder

    // The permission dialog is asked at most once per run, so a denied pick does not
    // pop it again every time the page asks.
    private var permissionRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        usbFinder = UsbGogglesFinder(this)

        webView = WebView(this)
        setContentView(webView)

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true

        webView.addJavascriptInterface(GogglesBridge(), "gogglesBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url
                // Anything on the reserved appassets domain is the UI itself; let the
                // WebView handle it. Everything else is a link the person pressed and
                // belongs in the phone's browser, not inside the app.
                if (url.host == WebViewAssetLoader.DEFAULT_DOMAIN) {
                    return false
                }
                startActivity(Intent(Intent.ACTION_VIEW, url))
                return true
            }
        }

        webView.loadUrl("https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/index.html")
    }

    /**
     * The JS bridge of `docs/plan.md`: the page posts `{"cmd": "detect"}` through
     * [post] and receives `{"event": "detect", "data": {...}}` back through
     * `window.onNativeEvent`. The data carries the picked model (serial masked) or
     * the refusal reason; the page shows it on the Connect screen's status card.
     */
    inner class GogglesBridge {

        @JavascriptInterface
        fun post(command: String) {
            val obj = try {
                JSONObject(command)
            } catch (e: Exception) {
                return
            }
            when (obj.optString("cmd")) {
                "detect" -> detect()
            }
        }

        private fun detect() {
            // Read-only: list the bus and pick by name. No interface is claimed and
            // nothing is sent to a device (issue #10).
            val result = usbFinder.find()
            val data = JSONObject()
            when (result) {
                is PickResult.Picked -> {
                    data.put("status", "picked")
                    data.put("model", maskedProductName(result.device.productName))
                }
                is PickResult.Refused -> {
                    data.put("status", "refused")
                    data.put("reason", result.reason.name)
                }
            }
            val event = JSONObject().put("event", "detect").put("data", data)
            val script = "window.onNativeEvent && window.onNativeEvent(${JSONObject.quote(event.toString())})"
            runOnUiThread {
                webView.evaluateJavascript(script, null)
                // The read-only pick needed no permission; ask for it once now, so the
                // user has granted access before a later step (#11) opens the goggles.
                if (result is PickResult.Picked && !permissionRequested) {
                    val device = usbFinder.deviceFor(result.device)
                    if (device != null && !usbFinder.hasPermission(device)) {
                        usbFinder.requestPermission(device)
                        permissionRequested = true
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}