/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The Eyepiece sender of the Goggles 3 phone route (stage M3.2, docs/tasks/eyepiece-sender.md). It is the
 * phone side of the one TCP connection the route ends in: it announces the stream before any video (the
 * receiver needs the picture size and codec first), makes sure every access unit carries an AUD, and stops
 * with EP_CTRL quit. The send sink is injected, so the JVM tests run on any computer with no phone and no
 * goggles; the developer action "Send a test to a PC" and the fake-receiver run need an Android phone with
 * USB debugging and are deferred (the PR body says so). No DUML, no service-mode, no ADB-client code here
 * — that is stage M3.4 with its own goggles-safety review.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets.
 */
package org.shramko.goggleslink.eyepiece

/**
 * The phone-side Eyepiece sender. [send] receives the bytes of each message in the order they go out; the
 * developer action writes them to 127.0.0.1:42420 (reached through `adb reverse tcp:42420 tcp:42420`), and
 * the JVM tests collect them.
 */
class EpSender(private val send: (ByteArray) -> Unit) {
    private var streamSent = false

    /** The AUD the sender prepends to an access unit that does not already start with one. */
    private val aud = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x09, 0xF0.toByte())

    /**
     * Announce the picture size and codec. This must be the first message: the fake receiver checks
     * "STREAM sent first", and the real receiver needs the size and codec before any video. The goggles'
     * panel has no scaler, so the size is the panel's (1920x1080) and the codec H.264.
     */
    fun sendStream(width: Int, height: Int, fps: Int, codec: Int = EpProtocol.EP_CODEC_H264) {
        send(EpProtocol.streamMsg(width, height, fps, codec))
        streamSent = true
    }

    /**
     * One picture. Refused before [sendStream] — a stream that starts with video is never sent. The access
     * unit goes out with an AUD: [startsWithAud] when it already carries one, otherwise the AUD
     * `00 00 00 01 09 f0` is prepended, so a picture is never sent without one (the fake receiver checks
     * "every picture starts with an AUD"). [keyframe] sets the EP_FLAG_KEY bit and is true only for an IDR,
     * as the "keyframe flag == IDR" check requires.
     */
    fun sendVideo(accessUnit: ByteArray, ptsUs: Long, keyframe: Boolean) {
        require(streamSent) {
            "EP_STREAM must be sent before any video: the receiver needs the picture size and codec first"
        }
        require(accessUnit.isNotEmpty()) { "an access unit is never empty" }
        val au = if (startsWithAud(accessUnit)) accessUnit else aud + accessUnit
        send(EpProtocol.videoMsg(au, ptsUs, keyframe))
    }

    /** A ping (u64 t_pc_us); the receiver answers with EP_PONG echoing it. */
    fun sendPing(tPcUs: Long) {
        send(EpProtocol.pingMsg(tPcUs))
    }

    /** Stop the stream cleanly: EP_CTRL with EP_OP_QUIT (docs/tasks/eyepiece-sender.md "EP_CTRL quit on stop"). */
    fun stop() {
        send(EpProtocol.ctrlMsg(EpProtocol.EP_OP_QUIT))
    }

    /** True when [au] already starts with an AUD NAL — a start code then a NAL header whose type is 9. */
    private fun startsWithAud(au: ByteArray): Boolean {
        if (au.size >= 5 && au[0] == 0.toByte() && au[1] == 0.toByte() && au[2] == 0.toByte() && au[3] == 1.toByte()) {
            return (au[4].toInt() and 0x1F) == 9
        }
        if (au.size >= 4 && au[0] == 0.toByte() && au[1] == 0.toByte() && au[2] == 1.toByte()) {
            return (au[3].toInt() and 0x1F) == 9
        }
        return false
    }
}