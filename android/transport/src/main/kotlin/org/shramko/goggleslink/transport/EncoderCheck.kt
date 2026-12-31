/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The encoder-output gate of the phone route (#12). YMirror checks no NAL types; the main project's
 * tools/check_h264.py is the full rule-by-rule check on a recorded stream (a phone step, deferred to the
 * lab — it needs a real encoder output on two phones). This is a much smaller look at the first bytes of a
 * picture before it is packetized: a start code, then a NAL header with a type H.264 defines. It does not
 * read further, so it does not say that the picture is whole or that a decoder takes it. Written from the
 * H.264 spec (Table 7-1), not copied code.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets.
 */
package org.shramko.goggleslink.transport

/** What the transport looks at in a picture before it packetizes it: its first NAL header, nothing more. */
object EncoderCheck {
    /** The Annex-B start-code length at the start of [frame] (4, 3 or 0 when there is none). */
    fun startCodeLength(frame: ByteArray): Int {
        if (frame.size >= 4 && frame[0] == 0.toByte() && frame[1] == 0.toByte() &&
            frame[2] == 0.toByte() && frame[3] == 1.toByte()) return 4
        if (frame.size >= 3 && frame[0] == 0.toByte() && frame[1] == 0.toByte() && frame[2] == 1.toByte()) return 3
        return 0
    }

    /** NAL types H.264 defines: 1..16 and 19..21. 17, 18, 22 and 23 are reserved, 0 and 24..31 unspecified. */
    private val DEFINED = (1..16) + (19..21)

    /**
     * True when [frame] starts with an Annex-B start code and a NAL header without the forbidden bit, of a type
     * the spec defines. A frame that fails this is refused, never packetized (#12).
     */
    fun startsWithNal(frame: ByteArray): Boolean {
        val sc = startCodeLength(frame)
        if (sc == 0 || sc >= frame.size) return false
        val nalHeader = frame[sc].toInt() and 0xFF
        if (nalHeader and 0x80 != 0) return false // forbidden_zero_bit
        return nalHeader and 0x1F in DEFINED
    }
}
