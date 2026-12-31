/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * Ported from the main project's orchestrator/duml.py, the model-code lookup of
 * orchestrator/device_profiles.py and the reply rule of orchestrator/hand_over.py (Shramko Goggles Link,
 * https://github.com/AndriiShramko/shramko-goggles-link). duml.py was in turn ported from
 * grom-labs/toolya core/src/lib.rs + contract.rs (AGPL-3.0). The full credit
 * chain is in the repository NOTICE. This is a pure Kotlin/JVM port: no Android types, no I/O.
 *
 * DJI DUML protocol for Goggles 3. Frame layout:
 *
 *   0x55 | len | ver/flags | crc8(hdr) | HOST dst seq ack cmd_set cmd_id payload | crc16(LE)
 *
 * Device: VID 0x2CA3 / PID 0x0020, bulk EP_OUT 0x04 / EP_IN 0x85. WMS target 0x1B, cmd_set 0x07;
 * the ADB enable is cmd_id 0x64. The developer-only 0x60-0x6F scan (dev_scan_candidates) and
 * everything N3 are deliberately NOT ported (docs/tasks/g3-duml-kotlin.md point 4). A node not
 * known as zv902 gets only the identity request 00/ff (device-safety rule 2); the send gate that
 * enforces this is DumlGate.
 *
 * The DUML CRC8 (reflected poly 0x8C, init 0x77) and CRC16 (reflected poly 0x8408, init 0x3692)
 * are computed bit-for-bit the way the Python tables compute them. The known service-mode packet
 * 550e04662a1b112740076401349d is checked when this object loads, as duml.py checks it at import;
 * if it differs the library refuses to build any packet (the load throws, so no packet is built).
 */
package org.shramko.goggleslink.duml

/**
 * The Goggles 3 DUML packet builder: framing, checksums and the fixed packets the phone sends.
 * Pure functions over byte arrays - no I/O, no Android types. Byte-for-byte equal to the main
 * project's orchestrator/duml.py for the same inputs (the test vectors pin this).
 */
object Duml {
    const val HOST = 0x2A
    const val WMS = 0x1B
    const val CMDSET_WMS = 0x07
    const val VID = 0x2CA3
    const val PID = 0x0020

    /** The handshake reply the enable packet is expected to draw out. */
    const val EXPECT = "</dji>"

    /** Receiver type 28, index 1 (0x3C), as goggles-bridge addresses ZV900/ZV901. */
    const val IDENTITY_DST = 0x3C

    /** The sequence of the identity request, and so of the reply to it (goggles_usb.py IDENTITY_SEQ). */
    const val IDENTITY_SEQ = 0x2700

    /** (cmd_set, cmd_id) of the identity request - the only packet a non-zv902 node may get. */
    val IDENTITY_KIND: Pair<Int, Int> = 0x00 to 0xFF

    /** The known service-mode (ADB enable) packet; the load-time self-check pins this exact value. */
    const val KNOWN_ENABLE_PACKET = "550e04662a1b112740076401349d"

    init {
        // duml.py asserts this at import. A mismatch means the framing/CRC port is wrong, so the
        // library refuses to build any packet: the exception surfaces on first use of Duml and the
        // object never finishes initializing.
        selfCheck(adbEnablePkt(0x2711))
    }

    /** Throws unless [packet] is the known enable packet; on its own so that a test can give it a wrong one. */
    internal fun selfCheck(packet: ByteArray) {
        val actual = toHex(packet)
        require(actual == KNOWN_ENABLE_PACKET) {
            "DUML self-check failed: enable packet $actual != $KNOWN_ENABLE_PACKET"
        }
    }

    /** Lowercase hex of a byte array, the way Python's `bytes.hex()` prints it. */
    fun toHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    private fun bytesOf(vararg xs: Int): ByteArray = ByteArray(xs.size) { xs[it].toByte() }

    /** Reflected CRC-8 (poly 0x8C, init 0x77), bit-for-bit equal to duml.crc8. */
    fun crc8(data: ByteArray): Int {
        var c = 0x77
        for (b in data) {
            var idx = (c xor (b.toInt() and 0xFF)) and 0xFF
            repeat(8) { idx = if (idx and 1 != 0) (idx shr 1) xor 0x8C else idx shr 1 }
            c = idx and 0xFF
        }
        return c and 0xFF
    }

    /** Reflected CRC-16 (poly 0x8408, init 0x3692), bit-for-bit equal to duml.crc16. */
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

    /** Wrap a DUML body into a full frame: 0x55 | len | ver/flags | crc8(hdr) | body | crc16(LE). */
    fun frame(body: ByteArray): ByteArray {
        val n = body.size + 6
        val hdr = bytesOf(0x55, n and 0xFF, ((n shr 8) and 3) or 4)
        val f = hdr + bytesOf(crc8(hdr)) + body
        val crc = crc16(f)
        return f + bytesOf(crc and 0xFF, (crc shr 8) and 0xFF)
    }

    /** One DUML packet: the 7-byte header (sender dst seq ack cmd_set cmd_id) plus a payload. */
    fun makePkt(
        dst: Int,
        cmdSet: Int,
        cmdId: Int,
        payload: ByteArray,
        ack: Int,
        seq: Int,
        sender: Int = HOST,
    ): ByteArray {
        val body = bytesOf(sender, dst, seq and 0xFF, (seq shr 8) and 0xFF, ack, cmdSet, cmdId) + payload
        return frame(body)
    }

    /** The one packet that switches on the goggles' service mode (ADB): WMS 0x07/0x64. */
    fun adbEnablePkt(seq: Int = 0x2711): ByteArray =
        makePkt(WMS, CMDSET_WMS, 0x64, bytesOf(0x01), 0x40, seq)

    /** The identity request 00/ff - the only packet a node not yet known as zv902 may receive. */
    fun identityPkt(seq: Int = IDENTITY_SEQ): ByteArray =
        makePkt(IDENTITY_DST, IDENTITY_KIND.first, IDENTITY_KIND.second, bytesOf(0x00), 0x40, seq)

    /** (cmd_set, cmd_id) of a framed DUML packet, or null for something too short to parse. */
    fun pktKind(pkt: ByteArray): Pair<Int, Int>? =
        if (pkt.size >= 11) (pkt[9].toInt() and 0xFF) to (pkt[10].toInt() and 0xFF) else null

    /**
     * The model code (e.g. "zv901") named in an identity / version reply (an "E3T ZV90x" string),
     * or null. Tries the reassembled frame payloads first, then the raw bytes, as duml.py does. It looks at no
     * checksum and no sender: for a text on a screen only. What opens the gate is [identityReply].
     */
    fun parseIdentity(blob: ByteArray): String? {
        for (src in listOf(reassemble(blob), blob)) {
            val code = codeOf(printable(src))
            if (code != null) return code
        }
        return null
    }

    /**
     * The text of the goggles' reply to our identity request in the bytes [read], or null. A reply counts only as a
     * whole packet with valid checksums, the response bit, command 00/ff, from 28/1 to us, with our sequence and
     * status 00 (bridge_goggles2.py match_identity, the rule of hand_over.py says_goggles3).
     */
    fun identityReply(read: ByteArray): String? {
        fun at(i: Int) = read[i].toInt() and 0xFF
        var k = 0
        while (k + 13 <= read.size) {
            val word = at(k + 1) or (at(k + 2) shl 8)
            val size = word and 0x3FF
            val whole = at(k) == 0x55 && word shr 10 == 1 && size >= 13 && k + size <= read.size &&
                crc8(read.copyOfRange(k, k + 3)) == at(k + 3) &&
                crc16(read.copyOfRange(k, k + size - 2)) == (at(k + size - 2) or (at(k + size - 1) shl 8))
            if (!whole) {
                k++
                continue
            }
            if (at(k + 4) == IDENTITY_DST && at(k + 5) == HOST && (at(k + 6) or (at(k + 7) shl 8)) == IDENTITY_SEQ &&
                at(k + 8) and 0x80 != 0 && (at(k + 9) to at(k + 10)) == IDENTITY_KIND && size > 13 && at(k + 11) == 0
            ) {
                return String(read, k + 12, size - 14, Charsets.ISO_8859_1)
            }
            k += size
        }
        return null
    }

    /** True for an identity text that starts exactly with "E3T ZV902" and names no other model (is_goggles3). */
    fun namesGoggles3(text: String): Boolean {
        val shown = text.substringBefore('\u0000').take(80)
        return (shown == "E3T ZV902" || shown.startsWith("E3T ZV902 ")) && codeOf(shown) == "zv902"
    }

    /** True when the bytes read during the handshake hold the answer it waits for. */
    fun answersHandshake(read: ByteArray): Boolean = EXPECT in String(read, Charsets.ISO_8859_1)

    /** The model code in the `id` attribute of the handshake's answer, or null (duml.py parse_version). */
    fun handshakeModel(read: ByteArray): String? {
        for (src in listOf(reassemble(read), read)) {
            val text = printable(src)
            val id = attribute(text, "id=\"")
            if (id != null || attribute(text, "formal=\"") != null || attribute(text, "version=\"") != null) return codeOf(id)
        }
        return null
    }

    private fun attribute(text: String, key: String): String? {
        val from = text.indexOf(key)
        val to = if (from < 0) -1 else text.indexOf('"', from + key.length)
        return if (to < 0) null else text.substring(from + key.length, to).trim().ifEmpty { null }
    }

    /** Concatenate DUML frame payloads, dropping the 0x55 header and the crc16, as duml.reassemble. */
    fun reassemble(blob: ByteArray): ByteArray {
        val out = ArrayList<Byte>()
        var i = 0
        while (i + 4 <= blob.size) {
            if ((blob[i].toInt() and 0xFF) != 0x55) {
                i++
                continue
            }
            val length = (blob[i + 1].toInt() and 0xFF) or ((blob[i + 2].toInt() and 0x03) shl 8)
            if (length < 6 || i + length > blob.size) {
                i++
                continue
            }
            for (j in (i + 4) until (i + length - 2)) out.add(blob[j])
            i += length
        }
        return out.toByteArray()
    }

    /**
     * The packets the phone sends once a device is known as zv902: the 4 init + 24 handshake
     * packets, the one enable packet, the expected reply and the two ports. No candidate scan.
     */
    fun enablePlan(): EnablePlan {
        val init = listOf(
            bytesOf(0x2A, 0x1F, 0x10, 0x27, 0x40, 0x00, 0x01),
            bytesOf(0x2A, 0x5C, 0x11, 0x27, 0x40, 0x00, 0x51, 0x04),
            bytesOf(0x2A, 0x9C, 0x12, 0x27, 0x42, 0x00, 0x32, 0x00),
            bytesOf(0x2A, 0x9C, 0x13, 0x27, 0x42, 0x00, 0x32, 0x31, 0x31, 0x00, 0x00, 0x00),
        )
        val handshake = ArrayList<ByteArray>(28)
        for (b in init) handshake.add(frame(b))
        for (i in 0 until 24) {
            handshake.add(
                frame(
                    bytesOf(
                        0x2A, 0xBC, (0x14 + i) and 0xFF, 0x27, 0x40, 0x00, 0x4F, 0x01, 0x00, i,
                        0x00, 0x00, 0xE8, 0x03, 0x00, 0x00,
                    ),
                ),
            )
        }
        return EnablePlan(
            handshake = handshake,
            initCount = 4,
            enable = adbEnablePkt(0x2711),
            expect = EXPECT,
            ports = listOf(DumlPort(4, 0x04, 0x05), DumlPort(1, 0x01, 0x01)),
        )
    }

    private fun printable(b: ByteArray): String {
        val sb = StringBuilder(b.size)
        for (c in b) {
            val v = c.toInt() and 0xFF
            sb.append(if (v in 0x20 until 0x7F) v.toChar() else ' ')
        }
        return sb.toString()
    }

    // The model registry of the main project's device_profiles.py; only the codes matter here.
    private val PROFILE_CODES = listOf("zv902", "zv901", "zv900", "zv300")

    /** The one model code a device id or identity text names, or null (device_profiles.py code_of). */
    fun codeOf(deviceId: String?): String? {
        if (deviceId.isNullOrEmpty()) return null
        val low = deviceId.lowercase()
        val hits = PROFILE_CODES.filter { it in low }
        // Conflicting identity strings never resolve in favour of any model.
        return if (hits.size == 1) hits[0] else null
    }

    /** One DUML endpoint: the control interface and its bulk OUT/IN addresses (low nibble). */
    data class DumlPort(val iface: Int, val epOut: Int, val epIn: Int)

    /** What [Duml.enablePlan] builds: the handshake, the enable packet, the expected reply, ports. */
    data class EnablePlan(
        val handshake: List<ByteArray>,
        val initCount: Int,
        val enable: ByteArray,
        val expect: String,
        val ports: List<DumlPort>,
    )
}
