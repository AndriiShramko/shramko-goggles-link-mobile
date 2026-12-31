/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The LogicLink framing the phone route adds to every packet (#12), written from goggles-bridge
 * docs/research/MOBILE_PROTOCOL.md ("LogicLink"): an 8-byte prefix — magic 0xcc55 little-endian (55 cc),
 * a channel, the inner packet length little-endian, then two zero bytes — before the inner DUML packet.
 * The video channel is 0x574a, the command channel 0x5749; the prefix has no checksum. YMirror's
 * Duml.wrap / Unwrapper (GPL-3.0) is the reference; this is written from the protocol description, not
 * copied code, so no GPL header is carried (docs/design/integra-aoa.md).
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets.
 */
package org.shramko.goggleslink.transport

/** The LogicLink wrapper of the AOA phone route: channel routing in front of an inner DUML packet. */
object LogicLink {
    /** The command channel: heartbeat, identity, simulator mode (the V1 control packets). */
    const val COMMAND_PORT = 0x5749

    /** "Video Stream A": the V2 video packets. */
    const val VIDEO_PORT = 0x574A

    private const val HEADER = 8

    /** Wrap an inner DUML packet for [port] into the bytes the AOA accessory endpoint carries. */
    fun wrap(port: Int, payload: ByteArray): ByteArray {
        val out = ByteArray(HEADER + payload.size)
        out[0] = 0x55
        out[1] = 0xCC.toByte()
        out[2] = (port and 0xFF).toByte()
        out[3] = ((port shr 8) and 0xFF).toByte()
        out[4] = (payload.size and 0xFF).toByte()
        out[5] = ((payload.size shr 8) and 0xFF).toByte()
        out[6] = 0
        out[7] = 0
        System.arraycopy(payload, 0, out, HEADER, payload.size)
        return out
    }

    /** The channel of a LogicLink-wrapped write, or -1 when [data] is not wrapped. */
    fun channel(data: ByteArray): Int {
        if (data.size < HEADER || data[0] != 0x55.toByte() || data[1] != 0xCC.toByte()) return -1
        return (data[2].toInt() and 0xFF) or ((data[3].toInt() and 0xFF) shl 8)
    }

    /**
     * The inner DUML packet of a LogicLink-wrapped write, or null when [data] is not a whole wrapped
     * packet. The guard checks the inner packet; the wrapper is transport framing the USB layer strips.
     */
    fun unwrap(data: ByteArray): ByteArray? {
        if (data.size < HEADER || data[0] != 0x55.toByte() || data[1] != 0xCC.toByte()) return null
        val len = (data[4].toInt() and 0xFF) or ((data[5].toInt() and 0xFF) shl 8)
        if (data.size < HEADER + len) return null
        return data.copyOfRange(HEADER, HEADER + len)
    }
}