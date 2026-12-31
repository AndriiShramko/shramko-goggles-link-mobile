/* Shramko Goggles Link for Android: the app shell (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.shramko.goggleslink.mobile.capture.CaptureService
import com.shramko.goggleslink.mobile.usb.PickResult
import com.shramko.goggleslink.mobile.usb.UsbGogglesFinder
import com.shramko.goggleslink.mobile.usb.maskedProductName
import org.json.JSONObject

/**
 * The Android app shell (issue #7, stage M2), the read-only USB goggles pick (issue #10,
 * stage M3.1) and the test recording of the phone's screen (issue #9, stage M2.3).
 *
 * It shows the shared UI from `ui/` (served from the app's assets through
 * [WebViewAssetLoader]) in a full-screen WebView, and answers the page's "detect"
 * command through a small JS bridge: [UsbGogglesFinder] lists the DJI devices on the
 * bus read-only and [com.shramko.goggleslink.mobile.usb.selectGoggles] picks the one
 * goggles by its name on the bus. "record" asks for Android's screen-capture consent and
 * starts [CaptureService], which records ten seconds into a file on the phone. Nothing is
 * sent to the goggles: the stream (#11) comes later. External links open in the phone's
 * browser.
 *
 * The "Prototype: does not stream yet" banner lives in `ui/` and stays until the
 * app really streams.
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var assetLoader: WebViewAssetLoader
    private lateinit var usbFinder: UsbGogglesFinder

    // Android's dialogs of one test are open: a second press must not open them twice.
    private var asking = false

    // The test recording of issue #9 reports its progress here; each event goes on to the page.
    private val recordListener: (String) -> Unit = { emitEvent(it) }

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

        CaptureService.listener = recordListener
        CaptureService.dropUnfinished(this)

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
                "record" -> requestRecord()
                "recording" -> emitRecording()
                "delete_recording" -> deleteRecording()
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
            emitEvent(JSONObject().put("event", "detect").put("data", data).toString())
        }
    }

    /**
     * The test recording of issue #9. From Android 13 on the "Recording" notice is hidden
     * until the person allows notices, so that is asked first; then comes the
     * screen-capture consent. The page calls this from its own thread.
     */
    private fun requestRecord() = runOnUiThread {
        if (!asking && !CaptureService.running) {
            asking = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTICES)
            } else {
                askForConsent()
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // The answer does not matter here: without the notice the test still records.
        if (requestCode == REQUEST_NOTICES) askForConsent()
    }

    /**
     * Android 14 needs a fresh consent each session, so the system dialog is shown every
     * time the page asks and is never cached; the recording then runs in the foreground
     * ([CaptureService]). Some devices have no such dialog; the page says so.
     */
    private fun askForConsent() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_RECORD)
        } catch (e: ActivityNotFoundException) {
            asking = false
            emitRecord("unsupported")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_RECORD) return
        asking = false
        if (resultCode == Activity.RESULT_OK && data != null) {
            CaptureService.start(this, resultCode, data)
        } else {
            // The consent was denied: the page shows a plain line and asks again next time.
            emitRecord("denied")
        }
    }

    /** Tell the page whether a test records right now and, if not, where the last one is. */
    private fun emitRecording() {
        val running = CaptureService.running
        val file = CaptureService.recordingFile(this)
        val data = JSONObject().put("running", running)
        if (!running && file.isFile) data.put("path", file.path)
        emitEvent(JSONObject().put("event", "recording").put("data", data).toString())
    }

    /** The person pressed "Delete the recording". A test that is recording is left alone. */
    private fun deleteRecording() {
        if (CaptureService.running) return
        emitRecord(if (CaptureService.recordingFile(this).delete()) "deleted" else "not_deleted")
    }

    /** Tell the page what became of a test or of its file. */
    private fun emitRecord(status: String) =
        emitEvent(JSONObject().put("event", "record").put("data", JSONObject().put("status", status)).toString())

    /** Hand one event to the page through the JS bridge (docs/plan.md). */
    private fun emitEvent(event: String) {
        val script = "window.onNativeEvent && window.onNativeEvent(${JSONObject.quote(event)})"
        runOnUiThread { webView.evaluateJavascript(script, null) }
    }

    companion object {
        private const val REQUEST_RECORD = 1003
        private const val REQUEST_NOTICES = 1004
    }

    override fun onDestroy() {
        // Android may have made the next copy of this screen already (a changed font size, a
        // split screen): its place is not ours to clear. Its page asks for the state when it opens.
        if (CaptureService.listener === recordListener) CaptureService.listener = null
        webView.destroy()
        super.onDestroy()
    }
}