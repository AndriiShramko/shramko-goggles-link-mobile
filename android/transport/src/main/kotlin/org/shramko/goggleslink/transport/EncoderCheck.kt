/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The encoder-output gate of the phone route (#12). YMirror checks no NAL types; the main project's
 * tools/check_h264.py is the full rule-by-rule check on a recorded stream (a phone step, deferred to the
 * lab — it needs a real encoder output on two phones). This is the host-side gate the transport runs
 * before it packetizes a frame: the frame must be a non-empty H.264 Annex-B access unit whose first NAL
 * header is well formed. Written from the H.264 spec and the main project's check_h264.py rules, not
 * copied code.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets.
 */
package org.shramko.goggleslink.transport

/** The host-side H.264 access-unit gate the transport runs before it packetizes a frame. */
object EncoderCheck {
    /** The Annex-B start-code length at the start of [frame] (4, 3 or 0 when there is none). */
    fun startCodeLength(frame: ByteArray): Int {
        if (frame.size >= 4 && frame[0] == 0.toByte() && frame[1] == 0.toByte() &&
            frame[2] == 0.toByte() && frame[3] == 1.toByte()) return 4
        if (frame.size >= 3 && frame[0] == 0.toByte() && frame[1] == 0.toByte() && frame[2] == 1.toByte()) return 3
        return 0
    }

    /**
     * True when [frame] is a well-formed H.264 Annex-B access unit: it starts with a start code and the
     * first NAL header carries no reserved bit and a type the spec defines (1..23; 0 is unspecified and
     * 24..31 are reserved). A frame that fails this is refused, never packetized (#12).
     */
    fun isWellFormedAccessUnit(frame: ByteArray): Boolean {
        val sc = startCodeLength(frame)
        if (sc == 0 || sc >= frame.size) return false
        val nalHeader = frame[sc].toInt() and 0xFF
        if (nalHeader and 0x80 != 0) return false // the reserved bit must be zero
        val nalType = nalHeader and 0x1F
        return nalType in 1..23
    }
}