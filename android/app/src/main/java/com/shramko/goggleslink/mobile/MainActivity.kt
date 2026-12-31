/* Shramko Goggles Link for Android: the app shell (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader

/**
 * The Android app shell (issue #7, stage M2).
 *
 * It does one thing: show the shared UI from `ui/` (served from the app's assets
 * through [WebViewAssetLoader], so the page's `fetch()` of the i18n and ecosystem
 * JSON files works) in a full-screen WebView. It has no USB permission, no screen
 * capture and no signing keys; everything device-side is added by later tasks
 * (#9, #10, #11) behind a small bridge. External links open in the phone's browser.
 *
 * The "Prototype: does not stream yet" banner lives in `ui/` and stays until the
 * app really streams.
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var assetLoader: WebViewAssetLoader

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this)
        setContentView(webView)

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true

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

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}