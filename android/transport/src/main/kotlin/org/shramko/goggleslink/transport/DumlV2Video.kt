/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The phone route's DUML V2 video packet (#12), written from goggles-bridge docs/research/MOBILE_PROTOCOL.md
 * ("DUML V2" + "Video metadata") and YMirror's protocol/Video.kt (GPL-3.0, the reference): a 27-byte V2
 * header, the same 32-byte video metadata the PC route uses, then up to V2_CHUNK 65 404 encoded bytes, then
 * CRC16. V2 video is command 0b/53, ACK 3, sender type 2 / ID 0 / index 0101; the ZV900 (Goggles 2) /
 * ZV901 (Integra) destination is type 28 / ID 1 / index 0900. The CRC-8 / CRC-16 are the guard's (the main
 * project's duml.py, ported from grom-labs/toolya). Written from the protocol description, not copied code.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets.
 */
package org.shramko.goggleslink.transport

import org.shramko.goggleslink.guard.V2_CHUNK
import org.shramko.goggleslink.guard.V2_CRC8
import org.shramko.goggleslink.guard.V2_HEADER
import org.shramko.goggleslink.guard.VIDEO_HEADER
import org.shramko.goggleslink.guard.crc16
import org.shramko.goggleslink.guard.crc8

/** The DUML V2 video packetizer of the AOA phone route. */
object DumlV2Video {
    // V2 video: command 0b/53, ACK 3, sender type 2 / ID 0 / index 0101, destination (ZV900/ZV901)
    // type 28 / ID 1 / index 0900 (MOBILE_PROTOCOL.md "Video metadata").
    private const val CMD_SET = 0x0B
    private const val CMD_ID = 0x53
    private const val ACK = 3
    private const val SENDER = 0x00020000 // (2 << 16) | (0 << 8)
    private const val SENDER_INDEX = 0x0101
    private const val RECEIVER = 0x001C0100 // (28 << 16) | (1 << 8)
    private const val RECEIVER_INDEX = 0x0900

    /** The fixed part of a V2 video packet: the 27-byte V2 header plus the 32-byte video metadata. */
    const val HEADER = V2_HEADER + VIDEO_HEADER // 59

    /** Where a chunk sits in its picture. */
    data class Position(val first: Boolean, val last: Boolean)

    /**
     * One V2 video packet, ready to LogicLink-wrap: the header, the 32-byte video metadata, the encoded
     * chunk and the CRC16. [sequence] counts packets (the V2 header carries its low 16 bits, the metadata
     * the full 32-bit fragment counter, as YMirror does); [timestampMs] is the millisecond stamp shared by
     * all packets of a picture, truncated to 32 bits and sign-extended to 64 (MOBILE_PROTOCOL.md).
     */
    fun packet(chunk: ByteArray, sequence: Int, timestampMs: Int, at: Position): ByteArray {
        require(chunk.isNotEmpty() && chunk.size <= V2_CHUNK) { "a chunk is 1..$V2_CHUNK encoded bytes" }
        val h = ByteArray(HEADER)
        h[0] = 0x55
        h[1] = 0x18
        h[2] = 0x08
        val total = HEADER + chunk.size + 2
        putLe16(h, 3, total) // total length including the checksums
        putLe16(h, 5, (ACK and 7) shl 5) // (ack & 7) << 5
        putLe16(h, 7, sequence and 0xFFFF) // the V2 header sequence (low 16 bits)
        putLe32(h, 11, SENDER)
        putLe16(h, 15, SENDER_INDEX)
        putLe32(h, 17, RECEIVER)
        putLe16(h, 21, RECEIVER_INDEX)
        h[24] = CMD_SET.toByte()
        putLe16(h, 25, CMD_ID)
        // The 32-byte video metadata (MOBILE_PROTOCOL.md "Video metadata"), at offset V2_HEADER.
        val m = V2_HEADER
        h[m + 1] = (if (at.first && at.last) 0 else 1).toByte() // the picture needs multiple fragments
        h[m + 2] = (if (at.last) 1 else 0).toByte() // last fragment
        putLe32(h, m + 4, sequence) // global fragment counter
        putLe64(h, m + 8, timestampMs.toLong()) // truncated / sign-extended timestamp
        putLe32(h, m + 16, VIDEO_HEADER) // metadata size, 32
        putLe32(h, m + 20, chunk.size) // encoded bytes in this chunk
        h[m + 24] = (if (at.first) 1 else 0).toByte() // first fragment
        h[V2_CRC8] = crc8(h.copyOfRange(0, V2_CRC8)).toByte() // checksum of the header so far
        val inner = h + chunk
        val crc = crc16(inner)
        return inner + byteArrayOf((crc and 0xFF).toByte(), ((crc shr 8) and 0xFF).toByte())
    }

    /** A picture as the V2 video packets that carry it: chunks of at most [V2_CHUNK] encoded bytes. */
    fun packets(picture: ByteArray, firstSequence: Int, timestampMs: Int): List<ByteArray> {
        require(picture.isNotEmpty()) { "an access unit is never empty" }
        val count = maxOf(1, (picture.size + V2_CHUNK - 1) / V2_CHUNK)
        return (0 until count).map { i ->
            val from = i * V2_CHUNK
            val chunk = picture.copyOfRange(from, minOf(from + V2_CHUNK, picture.size))
            packet(chunk, firstSequence + i, timestampMs, Position(first = i == 0, last = i == count - 1))
        }
    }

    private fun putLe16(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun putLe32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v shr 8) and 0xFF).toByte()
        b[off + 2] = ((v shr 16) and 0xFF).toByte()
        b[off + 3] = ((v shr 24) and 0xFF).toByte()
    }

    private fun putLe64(b: ByteArray, off: Int, v: Long) {
        for (i in 0 until 8) b[off + i] = ((v shr (8 * i)) and 0xFF).toByte()
    }
}