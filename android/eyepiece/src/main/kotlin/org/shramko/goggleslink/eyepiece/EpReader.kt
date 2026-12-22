/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The Eyepiece reader of the Goggles 3 phone route (stage M3.2, docs/tasks/eyepiece-sender.md): the
 * incremental parser for the direction the receiver answers on. It reads EP_INFO, EP_FRAME and EP_PONG and
 * ignores unknown types safely, matching ep_protocol.py's Reader and parse_info / parse_frame / parse_pong
 * byte for byte. Pure Kotlin/JVM, no Android types, so the JVM tests run on any computer with no phone and
 * no goggles. Written from the protocol description, not copied code.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets.
 */
package org.shramko.goggleslink.eyepiece

/** One parsed Eyepiece message: its type, its flags and its payload (ep_protocol.py Reader.feed). */
class EpMessage(val msgType: Int, val flags: Int, val payload: ByteArray)

/** The decoded ep_info_t (ep_protocol.py parse_info, '<IHHBBH'). */
data class EpInfo(
    val version: Int,
    val fbW: Int,
    val fbH: Int,
    val decoder: Int,
    val headtrack: Int,
    val features: Int,
)

/** The decoded ep_frame_t (ep_protocol.py parse_frame, '<QQQIIII'). */
data class EpFrame(
    val pts: Long,
    val tRecv: Long,
    val tShown: Long,
    val decodeUs: Int,
    val convertUs: Int,
    val queueDepth: Int,
    val dropped: Int,
)

/** The decoded EP_PONG (ep_protocol.py parse_pong, '<QQ'): the echoed t_pc_us and the device time t_dev_us. */
data class EpPong(val tPcUs: Long, val tDevUs: Long)

/**
 * The incremental Eyepiece reader (ep_protocol.py Reader): feed it the bytes as they arrive and it returns
 * the whole messages now complete. It resyncs on a byte that is not the 'E' 'P' magic and refuses a length
 * over [EpProtocol.EP_MAX_PAYLOAD], so a garbled or oversized message never desynchronises the stream.
 */
class EpReader {
    private var buf = ByteArray(0)

    /** Append [data]; return the (msgType, flags, payload) of every whole message now buffered, in order. */
    fun feed(data: ByteArray): List<EpMessage> {
        buf = buf + data
        val out = ArrayList<EpMessage>()
        var pos = 0
        while (buf.size - pos >= EpProtocol.HDR_SIZE) {
            if (buf[pos].toInt() and 0xFF != 0x45 || buf[pos + 1].toInt() and 0xFF != 0x50) {
                pos++ // resync: this byte is not the magic, drop it and retry (ep_protocol.py Reader.feed)
                continue
            }
            val msgType = buf[pos + 2].toInt() and 0xFF
            val flags = buf[pos + 3].toInt() and 0xFF
            val length = le32(buf, pos + 4)
            if (length > EpProtocol.EP_MAX_PAYLOAD) {
                throw IllegalArgumentException("EP payload too large: $length")
            }
            if (buf.size - pos < EpProtocol.HDR_SIZE + length) break // not whole yet, wait for more bytes
            out.add(
                EpMessage(
                    msgType,
                    flags,
                    buf.copyOfRange(pos + EpProtocol.HDR_SIZE, pos + EpProtocol.HDR_SIZE + length),
                ),
            )
            pos += EpProtocol.HDR_SIZE + length
        }
        buf = buf.copyOfRange(pos, buf.size)
        return out
    }
}

/** Read the ep_info_t of an EP_INFO payload (ep_protocol.py parse_info). */
fun parseInfo(payload: ByteArray): EpInfo {
    require(payload.size >= 12) { "ep_info_t is 12 bytes, got ${payload.size}" }
    return EpInfo(
        le32(payload, 0),
        le16(payload, 4),
        le16(payload, 6),
        payload[8].toInt() and 0xFF,
        payload[9].toInt() and 0xFF,
        le16(payload, 10),
    )
}

/** Read the ep_frame_t of an EP_FRAME payload (ep_protocol.py parse_frame). */
fun parseFrame(payload: ByteArray): EpFrame {
    require(payload.size >= 40) { "ep_frame_t is 40 bytes, got ${payload.size}" }
    return EpFrame(
        le64(payload, 0),
        le64(payload, 8),
        le64(payload, 16),
        le32(payload, 24),
        le32(payload, 28),
        le32(payload, 32),
        le32(payload, 36),
    )
}

/** Read the EP_PONG payload (ep_protocol.py parse_pong): the echoed t_pc_us and the device time t_dev_us. */
fun parsePong(payload: ByteArray): EpPong {
    require(payload.size >= 16) { "EP_PONG is 16 bytes, got ${payload.size}" }
    return EpPong(le64(payload, 0), le64(payload, 8))
}

private fun le16(b: ByteArray, off: Int): Int =
    (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

private fun le32(b: ByteArray, off: Int): Int =
    (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) or
        ((b[off + 2].toInt() and 0xFF) shl 16) or ((b[off + 3].toInt() and 0xFF) shl 24)

private fun le64(b: ByteArray, off: Int): Long {
    var v = 0L
    for (i in 0 until 8) v = v or ((b[off + i].toLong() and 0xFF) shl (8 * i))
    return v
}