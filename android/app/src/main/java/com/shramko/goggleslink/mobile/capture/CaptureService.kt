/* Shramko Goggles Link for Android: the screen-capture foreground service (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import com.shramko.goggleslink.mobile.R
import java.io.File
import org.json.JSONObject

/**
 * The foreground service the test recording of issue #9 runs in.
 *
 * Android 14 requires a foreground service of type `mediaProjection` before an app may
 * use a [android.media.projection.MediaProjection], and a fresh consent each session:
 * the activity asks for the consent every time the person presses "Record a 10-second
 * test" (it is never cached), then starts this service with the consent's result. The
 * service records for ten seconds through [ScreenRecorder] and reports its progress and
 * the rules a phone's encoder does not meet to [listener], the open activity, which
 * forwards them to the page through the JS bridge.
 *
 * The recording stays on the phone: no USB, no goggles, no network (issue #9).
 */
class CaptureService : Service() {

    private var recorder: ScreenRecorder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, getString(R.string.capture_channel), NotificationManager.IMPORTANCE_LOW),
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Also here: Android may bring the service up in a new process, where start() never ran.
        running = true
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)

        // Android 14+ needs the mediaProjection foreground-service type; older Android
        // accepts the plain foreground service (issue #9).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = data?.let { manager.getMediaProjection(resultCode, it) }
        if (projection == null) {
            // The consent was denied or expired: a fresh one is asked for next time.
            report("denied", null, null)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        report("started", null, null)
        // stopSelf(startId), not stopSelf(): once "finished" is reported a new test may start,
        // and the end of the first must not stop the second.
        recorder = ScreenRecorder(
            file = recordingFile(this),
            projection = projection,
            onFinished = { unmet ->
                report("finished", null, unmet)
                stopSelf(startId)
            },
            onError = { message ->
                report("error", message, null)
                stopSelf(startId)
            },
        )
        recorder?.start()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        recorder?.stop()
        recorder = null
        super.onDestroy()
    }

    /** Tell the activity (and through it the page) what the recording did, as one event. */
    private fun report(status: String, detail: String?, unmet: List<Int>?) {
        if (status != "started") running = false
        val data = JSONObject().put("status", status)
        if (detail != null) data.put("detail", detail)
        if (unmet != null) data.put("unmet", org.json.JSONArray(unmet))
        val event = JSONObject().put("event", "record").put("data", data)
        listener?.invoke(event.toString())
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle(getString(R.string.capture_notification_title))
            .setContentText(getString(R.string.capture_notification_text))
            .setSmallIcon(android.R.drawable.ic_menu_save)
            .setOngoing(true)
            .build()
    }

    companion object {
        /**
         * Who hears what a recording does: the open activity, which runs in this process. A
         * plain callback and not a broadcast, which other apps can send too before Android 13.
         */
        @Volatile var listener: ((String) -> Unit)? = null

        /**
         * True from the start of a test to its report. One test at a time: a second one would
         * make Android end the first early, and the page would call that a finished test.
         */
        @Volatile var running = false
            private set

        /** Start a test with the consent's result; does nothing while another one records. */
        fun start(context: Context, resultCode: Int, data: Intent) {
            if (running) return
            context.startForegroundService(
                Intent(context, CaptureService::class.java)
                    .putExtra(EXTRA_RESULT_CODE, resultCode)
                    .putExtra(EXTRA_RESULT_DATA, data),
            )
            running = true
        }

        /** The one recording this app keeps: a new test replaces it once it has worked. */
        fun recordingFile(context: Context) = File(context.getExternalFilesDir(null), "ggl-test.h264")

        /** Delete what a test left behind when Android ended the app in the middle of it. */
        fun dropUnfinished(context: Context) {
            if (!running) ScreenRecorder.unfinished(recordingFile(context)).delete()
        }

        private const val EXTRA_RESULT_CODE = "resultCode"
        private const val EXTRA_RESULT_DATA = "resultData"
        private const val CHANNEL_ID = "ggl-capture"
        private const val NOTIFICATION_ID = 1002
    }
}
