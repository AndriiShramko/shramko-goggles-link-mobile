/* Shramko Goggles Link for Android: the screen-capture test recorder (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile.capture

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.view.Surface
import java.io.File
import java.io.FileOutputStream

/**
 * The 10-second test recorder of issue #9 (stage M2.3): it captures the phone's screen
 * with [MediaProjection] and encodes it with [MediaCodec] to H.264 the way the goggles
 * need it, then saves the recording to [file]. No USB and no goggles are
 * touched — the recording stays on the phone unless the person shares it.
 *
 * The encoder is configured for the main project's docs/ARCHITECTURE.md "Encoder
 * requirements": exactly [ENCODER_WIDTH]x[ENCODER_HEIGHT] (Android itself scales the
 * mirrored screen into a display of that size and pads the rest), no B-frames, a keyframe
 * every second, and SPS and PPS on every keyframe where the phone offers it.
 * Android has no key for one slice per frame and does not promise an AUD, so the app
 * inserts the AUD ([recordedPicture]) before every access unit and counts the slices
 * ([unmetRuleNumbers]) to report which rule a phone's encoder does not meet.
 *
 * Nobody has run this on a real phone yet. The stream logic has JVM unit tests; what a
 * phone's encoder makes of the configuration only a phone can show.
 */
class ScreenRecorder(
    private val file: File,
    private val projection: MediaProjection,
    private val onFinished: (List<Int>) -> Unit,
    private val onError: (String) -> Unit,
) {

    /** Where a test is written until it is known to have worked: a failed one leaves [file] as it was. */
    private val part = unfinished(file)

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
     * surface and drain the encoded access units to [part]; [finish] makes that [file]. The
     * recording stops by itself after [TEST_DURATION_MS]. Called on the main thread, the
     * thread the callback and the timer run on too, so neither can come before the end of
     * this function.
     */
    fun start() {
        var opened: FileOutputStream? = null
        try {
            val out = FileOutputStream(part)
            opened = out
            val encoder = openEncoder()
            codec = encoder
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
                finish(out, failure)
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
            part.delete()
            onError(e.message ?: "recorder failed to start")
        }
    }

    /**
     * An encoder that took [encoderFormat]. A phone that cannot put SPS and PPS on every
     * keyframe refuses the whole configuration, so it is asked once more without them; the
     * recording then breaks rule 4 and the app says so ([unmetRuleNumbers]).
     */
    private fun openEncoder(): MediaCodec = try {
        configuredEncoder(encoderFormat(headersOnKeyframes = true))
    } catch (e: Exception) {
        configuredEncoder(encoderFormat(headersOnKeyframes = false))
    }

    /** One try; an encoder that refused is given back, it cannot be used again. */
    private fun configuredEncoder(format: MediaFormat): MediaCodec {
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (e: Exception) {
            encoder.release()
            throw e
        }
        return encoder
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
    private fun finish(out: FileOutputStream, failure: String?) {
        try {
            out.flush()
            out.close()
        } catch (e: Exception) {
        }
        release()
        // A broken or empty file is a failed recording, never "test recorded".
        val error = failure ?: when {
            part.length() == 0L -> "the encoder gave no picture"
            !part.renameTo(file) -> "the recording could not be saved"
            else -> null
        }
        if (error != null) {
            part.delete()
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
        onFinished(unmet)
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
        /** The name [file] has while its test still records. */
        fun unfinished(file: File) = File(file.path + ".part")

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
         * second, and SPS and PPS on every keyframe when [headersOnKeyframes] asks for it.
         * MediaFormat's low-latency key is not set: it is meant for decoders, and from
         * Android 11 on the older encoder layer refuses it for every encoder. The bitrate is an average ([clampIntegraBitrateBps]):
         * a single picture, a keyframe above all, can still be over the Integra route's
         * 56 000-byte cap. See [INTEGRA_MAX_FRAME_BYTES] before anything of this is sent.
         */
        fun encoderFormat(headersOnKeyframes: Boolean): MediaFormat {
            val format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC, ENCODER_WIDTH, ENCODER_HEIGHT,
            )
            // The pictures come from a Surface. Android's older encoder layer (before Codec 2)
            // refuses a configuration that does not say so.
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            format.setInteger(MediaFormat.KEY_BIT_RATE, clampIntegraBitrateBps(DEFAULT_BITRATE_BPS, FRAME_RATE))
            format.setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE)
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            // MediaFormat has no setBoolean; the flag is set as the integer 1 (true).
            if (headersOnKeyframes) format.setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
            return format
        }
    }
}