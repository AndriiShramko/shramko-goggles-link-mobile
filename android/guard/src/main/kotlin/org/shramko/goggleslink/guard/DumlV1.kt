/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * DUML V1 packet parsing for the Virtual Flight guard, ported from the main project's
 * orchestrator/bridge_goggles2.py (Shramko Goggles Link, AGPL-3.0-or-later): parse_packets,
 * packet_spans, starts_keyframe, wire_limit and the wire constants, with the CRC-8 / CRC-16 the main
 * project's orchestrator/duml.py computes (duml.py was itself ported from grom-labs/toolya, AGPL-3.0).
 * The phone route (#12) wraps its packets per goggles-bridge docs/research/MOBILE_PROTOCOL.md: the control
 * packets stay DUML V1 (the layout this file was ported for), but the video packets are DUML V2 with the
 * same 32-byte video metadata and 65 404-byte chunks. parsePackets and packetSpans below read both layouts
 * and check the same parsed fields (command set, command ID, receiver, length, checksums) at the offsets
 * MOBILE_PROTOCOL.md documents; the LogicLink wrapper the phone route adds is transport framing the USB
 * layer strips before the guard sees the inner packet (docs/design/integra-aoa.md).
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets (docs/tasks/aoa-guard.md).
 */
package org.shramko.goggleslink.guard

// --- DUML V1 wire constants (bridge_goggles2.py: V1_PACKET, V1_FRAMING, V1_CHUNK, V1_HEADER,
// --- VIDEO_HEADER, VIDEO_LAST). A video packet is 1023 bytes: 45 bytes of framing (13 DUML header +
// --- 32 video metadata) then 978 encoded bytes.
const val V1_HEADER = 13
const val VIDEO_HEADER = 32
const val VIDEO_LAST = 2
const val V1_CHUNK = 978
const val V1_PACKET = 1023
const val V1_FRAMING = 45

// --- DUML V2 wire constants (MOBILE_PROTOCOL.md "DUML V2"): the phone route's video packets. The V2 header
// --- is 27 bytes (55 18 08 | total length LE16 | (ack&7)<<5 | seq LE32 | sender LE32 | sender idx | receiver
// --- LE32 | receiver idx | CRC8 of bytes 0..22 | cmd_set | cmd_id LE16), then the same 32-byte video metadata
// --- and the encoded chunk, then CRC16. A V2 video chunk is at most 65 404 encoded bytes, so one capped frame
// --- (MAX_FRAME_BYTES 56 000) is a single V2 packet. The control packets stay V1 (YMirror's Control.kt).
const val V2_HEADER = 27
const val V2_CRC8 = 23
const val V2_CHUNK = 65_404

// --- Addresses and flags (bridge_goggles2.py HOST_ADDR, GOGGLES_0, GOGGLES_1, FLAGS_CONTROL,
// --- FLAGS_VIDEO). The guard does NOT pin the sender byte: MOBILE_PROTOCOL.md documents the phone
// --- route's sender as type 2 / ID 0 while the PC route's is type 10 / ID 1 (HOST_ADDR = 0x2A), so
// --- pinning either would reject the other route. The guard checks the parsed fields the task lists
// --- (command set, command ID, receiver, length, checksum), not the PC template's raw bytes.
const val HOST_ADDR = 0x2A // 10 or (1 shl 5): the PC, type 10 / ID 1
const val GOGGLES_0 = 0x1C // 28: the goggles, type 28 / ID 0
const val GOGGLES_1 = 0x3C // 28 or (1 shl 5): the goggles, type 28 / ID 1
const val FLAGS_CONTROL = 0x40
const val FLAGS_VIDEO = 0x00

// --- The frame guard's hard limits (bridge_goggles2.py MAX_FRAME_BYTES, MAX_VBV_BITS): never raised.
const val MAX_FRAME_BYTES = 56_000
const val MAX_VBV_BITS = MAX_FRAME_BYTES * 8

/**
 * One parsed DUML V1 packet: the fields the guard checks, read at the offsets MOBILE_PROTOCOL.md
 * documents (sender at 4, receiver at 5, sequence at 6..7, flags at 8, command set at 9, command ID at
 * 10, payload from 11 to the last two CRC-16 bytes).
 */
class Packet(
    val sender: Int,
    val receiver: Int,
    val seq: Int,
    val flags: Int,
    val cmd: Pair<Int, Int>,
    val payload: ByteArray,
)

/** Reflected CRC-8 (poly 0x8C, init 0x77), bit-for-bit equal to the main project's duml.crc8. */
fun crc8(data: ByteArray): Int {
    var c = 0x77
    for (b in data) {
        var idx = (c xor (b.toInt() and 0xFF)) and 0xFF
        repeat(8) { idx = if (idx and 1 != 0) (idx shr 1) xor 0x8C else idx shr 1 }
        c = idx and 0xFF
    }
    return c and 0xFF
}

/** Reflected CRC-16 (poly 0x8408, init 0x3692), bit-for-bit equal to the main project's duml.crc16. */
fun crc16(data: ByteArray): Int {
    var c = 0x3692
    for (b in data) {
        var idx = (c xor (b.toInt() and 0xFF)) and 0xFF
        repeat(8) { idx = if (idx and 1 != 0) (idx shr 1) xor 0x8408 else idx shr 1 }
        idx = idx and 0xFFFF
        c = (idx xor (c shr 8)) and 0xFFFF
    }
    return c and 0xFFFF
}

/**
 * Every DUML packet of one USB write, in order. Checks the 0x55 start, the length, the version (V1 control
 * or V2 video), the header CRC-8 and the packet CRC-16; anything else raises [ForbiddenPacket], so bytes
 * that are not whole, valid packets never go out either (bridge_goggles2.py parse_packets, extended for the
 * phone route's V2 video layout per MOBILE_PROTOCOL.md).
 */
fun parsePackets(data: ByteArray): List<Packet> {
    var k = 0
    val out = ArrayList<Packet>()
    while (k < data.size) {
        if (data.size - k < V1_HEADER || data[k].toInt() and 0xFF != 0x55) {
            throw ForbiddenPacket("not a DUML packet at byte $k of the write")
        }
        if (isV2At(data, k)) {
            val size = le16(data, k + 3)
            if (size < V2_HEADER || k + size > data.size) {
                throw ForbiddenPacket("bad DUML V2 length at byte $k of the write")
            }
            if (crc8(data.copyOfRange(k, k + V2_CRC8)) != (data[k + V2_CRC8].toInt() and 0xFF) ||
                crc16(data.copyOfRange(k, k + size - 2)) != le16(data, k + size - 2)) {
                throw ForbiddenPacket("bad DUML V2 checksum at byte $k of the write")
            }
            out.add(
                Packet(
                    v2Addr(le32(data, k + 11)),
                    v2Addr(le32(data, k + 17)),
                    le32(data, k + 7),
                    le16(data, k + 5),
                    (data[k + 24].toInt() and 0xFF) to le16(data, k + 25),
                    data.copyOfRange(k + V2_HEADER, k + size - 2),
                ),
            )
            k += size
        } else {
            val word = (data[k + 1].toInt() and 0xFF) or ((data[k + 2].toInt() and 0xFF) shl 8)
            val size = word and 0x3FF
            val version = word shr 10
            if (size < V1_HEADER || k + size > data.size) {
                throw ForbiddenPacket("bad DUML V1 length at byte $k of the write")
            }
            if (version != 1) {
                throw ForbiddenPacket(
                    "DUML version $version at byte $k of the write: this path sends V1 control and V2 video only",
                )
            }
            val headerCrc = data[k + 3].toInt() and 0xFF
            val packetCrc = (data[k + size - 2].toInt() and 0xFF) or ((data[k + size - 1].toInt() and 0xFF) shl 8)
            if (crc8(data.copyOfRange(k, k + 3)) != headerCrc || crc16(data.copyOfRange(k, k + size - 2)) != packetCrc) {
                throw ForbiddenPacket("bad DUML V1 checksum at byte $k of the write")
            }
            val seq = (data[k + 6].toInt() and 0xFF) or ((data[k + 7].toInt() and 0xFF) shl 8)
            out.add(
                Packet(
                    data[k + 4].toInt() and 0xFF,
                    data[k + 5].toInt() and 0xFF,
                    seq,
                    data[k + 8].toInt() and 0xFF,
                    (data[k + 9].toInt() and 0xFF) to (data[k + 10].toInt() and 0xFF),
                    data.copyOfRange(k + 11, k + size - 2),
                ),
            )
            k += size
        }
    }
    return out
}

/** True when a DUML V2 packet (55 18 08) starts at [k] (MOBILE_PROTOCOL.md "DUML V2"). */
private fun isV2At(data: ByteArray, k: Int): Boolean =
    data.size - k >= V2_HEADER && (data[k + 1].toInt() and 0xFF) == 0x18 && (data[k + 2].toInt() and 0xFF) == 0x08

/** V2 packs sender/receiver as (type << 16) | (id << 8); the guard checks the V1-style single byte (type in
 *  bits 0..4, ID in bits 5..7), so both are normalised here to the byte the templates compare against. */
private fun v2Addr(v: Int): Int = ((v ushr 16) and 0x1F) or (((v ushr 8) and 0x7) shl 5)

private fun le16(data: ByteArray, off: Int): Int = (data[off].toInt() and 0xFF) or ((data[off + 1].toInt() and 0xFF) shl 8)

private fun le32(data: ByteArray, off: Int): Int =
    (data[off].toInt() and 0xFF) or ((data[off + 1].toInt() and 0xFF) shl 8) or
        ((data[off + 2].toInt() and 0xFF) shl 16) or ((data[off + 3].toInt() and 0xFF) shl 24)

/** (start, end) of every DUML packet (V1 or V2) of a write already checked by the guard, in order. */
fun packetSpans(data: ByteArray): List<IntArray> {
    var k = 0
    val spans = ArrayList<IntArray>()
    while (k < data.size) {
        val size =
            if (isV2At(data, k)) le16(data, k + 3)
            else ((data[k + 1].toInt() and 0xFF) or ((data[k + 2].toInt() and 0xFF) shl 8)) and 0x3FF
        spans.add(intArrayOf(k, k + size))
        k += size
    }
    return spans
}

/**
 * True when the first video packet of a frame carries an SPS (NAL type 7) or an IDR slice (NAL type 5): a
 * picture the decoder can start from. The NAL headers follow Annex-B start codes in the encoded bytes
 * (bridge_goggles2.py starts_keyframe). [payload] is the whole video payload: a 32-byte header, then the
 * encoded bytes.
 */
fun startsKeyframe(payload: ByteArray): Boolean {
    val body = payload.copyOfRange(VIDEO_HEADER, payload.size)
    var k = indexOfStartCode(body, 0)
    while (k != -1 && k + 3 < body.size) {
        val nal = body[k + 3].toInt() and 0xFF
        if (nal and 0x1F == 5 || nal and 0x1F == 7) return true
        k = indexOfStartCode(body, k + 3)
    }
    return false
}

private fun indexOfStartCode(body: ByteArray, from: Int): Int {
    var i = from
    while (i + 2 < body.size) {
        if (body[i].toInt() and 0xFF == 0 && body[i + 1].toInt() and 0xFF == 0 && body[i + 2].toInt() and 0xFF == 1) {
            return i
        }
        i++
    }
    return -1
}

/** Bytes one video frame of [frameBytes] takes on the wire once packetized (978 encoded bytes a packet). */
fun wireLimit(frameBytes: Int): Int {
    val full = frameBytes / V1_CHUNK
    val rest = frameBytes % V1_CHUNK
    return full * V1_PACKET + if (rest != 0) rest + V1_FRAMING else 0
}

/** Wrap a DUML V1 body into a full packet: 0x55 | len | ver/flags | crc8(hdr) | body | crc16(LE). */
fun frame(body: ByteArray): ByteArray {
    val n = body.size + 6
    val hdr = byteArrayOf(0x55, (n and 0xFF).toByte(), (((n shr 8) and 3) or 4).toByte())
    val withCrc8 = hdr + byteArrayOf(crc8(hdr).toByte()) + body
    val crc = crc16(withCrc8)
    return withCrc8 + byteArrayOf((crc and 0xFF).toByte(), ((crc shr 8) and 0xFF).toByte())
}

/** One DUML V1 packet: the 7-byte header (sender dst seq ack cmd_set cmd_id) plus a payload. */
fun makePkt(
    dst: Int,
    cmdSet: Int,
    cmdId: Int,
    payload: ByteArray,
    ack: Int,
    seq: Int,
    sender: Int = HOST_ADDR,
): ByteArray {
    val body =
        byteArrayOf(
            sender.toByte(),
            dst.toByte(),
            (seq and 0xFF).toByte(),
            ((seq shr 8) and 0xFF).toByte(),
            ack.toByte(),
            cmdSet.toByte(),
            cmdId.toByte(),
        ) + payload
    return frame(body)
}