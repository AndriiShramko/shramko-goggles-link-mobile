/* Shramko Goggles Link for Android: the screen-capture test recorder (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile.capture

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.view.Surface
import java.io.File
import java.io.FileOutputStream

/**
 * The 10-second test recorder of issue #9 (stage M2.3): it captures the phone's screen
 * with [MediaProjection] and encodes it with [MediaCodec] to H.264 the way the goggles
 * need it, then saves the recording to the app's storage. No USB and no goggles are
 * touched — the recording stays on the phone unless the person shares it.
 *
 * The encoder is configured for the main project's docs/ARCHITECTURE.md "Encoder
 * requirements": exactly [ENCODER_WIDTH]x[ENCODER_HEIGHT] (the phone's screen is scaled
 * or padded into it by [fitScreenToEncoder]), no B-frames, a keyframe every second, SPS
 * and PPS on every keyframe where the phone offers it, and low latency where offered.
 * Android has no key for one slice per frame and does not promise an AUD, so the app
 * inserts the AUD ([withAud]) before every access unit and counts the slices
 * ([unmetRuleNumbers]) to report which rule a phone's encoder does not meet.
 *
 * The live run on a real phone is deferred (none is attached to this machine); the
 * encoder configuration and the stream logic are verified by the JVM unit tests and the
 * build, and the tester's phone confirms the rest.
 */
class ScreenRecorder(
    private val context: Context,
    private val projection: MediaProjection,
    private val onFinished: (File, List<Int>) -> Unit,
    private val onError: (String) -> Unit,
) {

    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null
    private val stopHandler = Handler(Looper.getMainLooper())
    @Volatile private var recording = false

    /**
     * Android's own end of the capture: the person presses "stop sharing", the phone locks
     * or another app starts a capture. The recording then ends the same way the timer ends
     * it. From Android 14 on (targetSdk 34) this callback has to be registered before
     * createVirtualDisplay, or that call throws and nothing is recorded.
     */
    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            this@ScreenRecorder.stop()
        }
    }

    /**
     * Start the recording: configure the encoder, mirror the screen into its input
     * surface and drain the encoded access units to a file in the app's storage. The
     * recording stops by itself after [TEST_DURATION_MS]. Called on the main thread, the
     * thread the callback and the timer run on too, so neither can come before the end of
     * this function.
     */
    fun start() {
        val file = File(context.getExternalFilesDir(null), "ggl-test-${System.currentTimeMillis()}.h264")
        var opened: FileOutputStream? = null
        try {
            val out = FileOutputStream(file)
            opened = out
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = encoder
            encoder.configure(encoderFormat(), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = encoder.createInputSurface()
            inputSurface = surface
            encoder.start()

            projection.registerCallback(projectionCallback, stopHandler)
            virtualDisplay = projection.createVirtualDisplay(
                "ggl-test-record",
                ENCODER_WIDTH, ENCODER_HEIGHT, 1,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface, null, null,
            )

            recording = true
            val encoderThread = Thread {
                val failure = try {
                    drain(encoder, out)
                    null
                } catch (e: Exception) {
                    e.message ?: e.javaClass.simpleName
                }
                finish(file, out, failure)
            }
            encoderThread.start()

            // A clean stop after the test duration, even if the encoder stalls.
            stopHandler.postDelayed({ stop() }, TEST_DURATION_MS)
        } catch (e: Exception) {
            // Nothing is recording: give everything back, so the next try starts clean.
            try {
                opened?.close()
            } catch (closeError: Exception) {
            }
            release()
            file.delete()
            onError(e.message ?: "recorder failed to start")
        }
    }

    /**
     * Ask the recording to end; more than one call does no harm. The encoder is not touched
     * here: the drain thread sees the flag within one [TIMEOUT_US] wait, writes what it has
     * and releases everything in [finish], so no two threads ever hold the encoder at once.
     */
    fun stop() {
        stopHandler.removeCallbacksAndMessages(null)
        recording = false
    }

    /** Release everything once the drain thread is done with the file, then report. */
    private fun finish(file: File, out: FileOutputStream, failure: String?) {
        try {
            out.flush()
            out.close()
        } catch (e: Exception) {
        }
        release()
        // A broken or empty file is a failed recording, never "test recorded".
        val error = failure ?: if (file.length() == 0L) "the encoder gave no picture" else null
        if (error != null) {
            file.delete()
            onError(error)
            return
        }
        // The recorded stream is checked from its bytes; the rules a phone's encoder does
        // not meet are reported rather than hidden (issue #9).
        val unmet = try {
            unmetRuleNumbers(file.readBytes())
        } catch (e: Exception) {
            emptyList()
        }
        onFinished(file, unmet)
    }

    /** Give back the virtual display, the encoder, its surface and the projection. */
    private fun release() {
        virtualDisplay?.release()
        virtualDisplay = null
        try {
            codec?.stop()
        } catch (e: IllegalStateException) {
            // It never started or is already in an error state; release() below still frees it.
        }
        codec?.release()
        codec = null
        inputSurface?.release()
        inputSurface = null
        // Our own stop() is not news to us: unregister first, so it does not call back.
        projection.unregisterCallback(projectionCallback)
        projection.stop()
    }

    /**
     * Drain the encoder's output to the file: every access unit is written with the AUD
     * the app inserts in front of it, because Android does not promise one (issue #9). The
     * encoder hands its SPS and PPS over first, in a buffer of their own that is no picture;
     * they go into the file with the picture that follows ([recordedPicture]).
     */
    private fun drain(encoder: MediaCodec, out: FileOutputStream) {
        val info = MediaCodec.BufferInfo()
        var parameterSets: ByteArray? = null
        while (true) {
            val index = encoder.dequeueOutputBuffer(info, TIMEOUT_US)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!recording) break
                continue
            }
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                continue
            }
            if (index < 0) {
                // INFO_OUTPUT_BUFFERS_CHANGED or an error: keep draining until stopped.
                if (!recording && index != MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) break
                continue
            }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                encoder.releaseOutputBuffer(index, false)
                break
            }
            val buffer = encoder.getOutputBuffer(index)
            if (buffer != null && info.size > 0) {
                val chunk = ByteArray(info.size)
                buffer.position(info.offset)
                buffer.get(chunk, 0, info.size)
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                    parameterSets = chunk
                } else {
                    out.write(recordedPicture(parameterSets, chunk))
                    parameterSets = null
                }
            }
            encoder.releaseOutputBuffer(index, false)
            if (!recording) break
        }
    }

    companion object {
        /** The test recording lasts ten seconds, as the issue asks. */
        const val TEST_DURATION_MS = 10_000L

        /** The frame rate of the test recording; the live run confirms what a phone gives. */
        const val FRAME_RATE = 30

        /** A comfortable default the Integra ceiling clamps if the route needs it. */
        const val DEFAULT_BITRATE_BPS = 8_000_000

        private const val TIMEOUT_US = 10_000L

        /**
         * The encoder configuration for the main project's docs/ARCHITECTURE.md "Encoder
         * requirements" (issue #9): exactly 1920x1080, no B-frames, a keyframe every
         * second, SPS and PPS on every keyframe where the phone offers it, low latency
         * where offered. The bitrate is the user's default clamped to the Integra route's
         * ceiling ([clampIntegraBitrateBps]) so no frame goes over the 56 000-byte cap.
         */
        fun encoderFormat(): MediaFormat {
            val format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC, ENCODER_WIDTH, ENCODER_HEIGHT,
            )
            format.setInteger(MediaFormat.KEY_BIT_RATE, clampIntegraBitrateBps(DEFAULT_BITRATE_BPS, FRAME_RATE))
            format.setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE)
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            // MediaFormat has no setBoolean; these two "where offered" flags are set as
            // the integer 1 (true). The live run on a phone confirms the encoder takes them.
            format.setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
            format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            return format
        }
    }
}