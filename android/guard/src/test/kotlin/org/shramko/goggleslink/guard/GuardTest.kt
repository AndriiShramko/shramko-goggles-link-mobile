/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * JVM tests for the Virtual Flight guard, one per rule, named after the main project's tests they mirror
 * in tests/test_bridge_goggles2.py (Shramko Goggles Link). Each test links its source test in a comment.
 * No device, no USB, no adb: the fake link is the byte arrays built here (docs/tasks/aoa-guard.md).
 */
package org.shramko.goggleslink.guard

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GuardTest {

    // --- helpers mirroring tests/test_bridge_goggles2.py ------------------------------------------------

    private fun hex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** A DUML V1 packet as the repo's duml builds it (bytes 9 and 10 are cmd_set / cmd_id). */
    private fun v1(cmdSet: Int, cmdId: Int, payload: ByteArray = byteArrayOf(0x00), seq: Int = 1): ByteArray =
        makePkt(GOGGLES_0, cmdSet, cmdId, payload, FLAGS_CONTROL, seq)

    /** The goggles' answer to the identity request [seq] of [route]. */
    private fun identityReply(text: String, route: Route, seq: Int = 7, status: Int = 0, flags: Int = RESPONSE_BIT, sender: Int = GOGGLES_1): ByteArray =
        makePkt(route.sender, 0x00, 0xFF, byteArrayOf(status.toByte()) + text.toByteArray(), flags, seq, sender)

    /** A guard whose goggles have answered [text] to its identity request. */
    private fun named(text: String, route: Route = Route.PC, consent: Boolean = false): Guard {
        val guard = Guard(route, consent)
        guard.checkOutgoing(buildPacket("identity", 7, route))
        guard.received(identityReply(text, route))
        return guard
    }

    /**
     * A video frame of [frameBytes] on the wire, as 978-byte chunks in 1023-byte V1 packets to 28/1 with
     * ack 0; byte 2 of the 32-byte video header is 1 on the last packet. Mirrors test_bridge_goggles2.py
     * video_write. [last] false: the frame goes on in the next write.
     */
    private fun videoWrite(frameBytes: Int, key: Boolean = false, last: Boolean = true): ByteArray {
        val out = ArrayList<Byte>()
        var k = 0
        while (k < frameBytes) {
            val chunk = minOf(V1_CHUNK, frameBytes - k)
            val header = ByteArray(VIDEO_HEADER)
            if (last && k + chunk == frameBytes) header[VIDEO_LAST] = 1
            val body = ByteArray(chunk)
            if (key && k == 0) {
                body[0] = 0; body[1] = 0; body[2] = 0; body[3] = 1; body[4] = 0x65 // an IDR slice first
            }
            out.addAll(makePkt(GOGGLES_1, 0x0B, 0x53, header + body, 0x00, k).toList())
            k += chunk
        }
        return out.toByteArray()
    }

    /** goggles-bridge's own serializer: `55 18 08`, sequence 70000, five encoded bytes, controlled time 1794000000123 ms. */
    private val v2Video = hex(
        "551808420060007011010000000200010100011c000009aa0b53000000010070110100" +
            "7b94bbb2ffffffff200000000500000001000000000000000000000165530d",
    )

    /** [v2Video] with byte [at] set to [value] and both checksums made to fit again. */
    private fun v2With(at: Int, value: Int): ByteArray {
        val p = v2Video.copyOf()
        p[at] = value.toByte()
        return refit(p)
    }

    private fun refit(p: ByteArray): ByteArray {
        p[V2_CRC8] = crc8(p.copyOf(V2_CRC8)).toByte()
        val crc = crc16(p.copyOf(p.size - 2))
        p[p.size - 2] = crc.toByte()
        p[p.size - 1] = (crc shr 8).toByte()
        return p
    }

    /** [packet] with another header checksum and a packet checksum that fits it: only the first one is wrong. */
    private fun wrongHeaderChecksum(packet: ByteArray): ByteArray {
        val head = packet.copyOf(packet.size - 2)
        head[3] = (head[3] + 1).toByte()
        val crc = crc16(head)
        return head + byteArrayOf(crc.toByte(), (crc shr 8).toByte())
    }

    private fun assertForbidden(guard: Guard, data: ByteArray, why: String = "") {
        try {
            guard.checkOutgoing(data)
            fail("expected ForbiddenPacket $why")
        } catch (refused: ForbiddenPacket) {
            // The guard refused the packet: this is the point of the test.
        }
    }

    private inline fun <reified T : Throwable> assertRaises(what: () -> Unit): T {
        try {
            what()
        } catch (e: Throwable) {
            if (e is T) return e
            throw e
        }
        throw AssertionError("expected ${T::class.java.simpleName}")
    }

    // --- the guard: allowlist ---------------------------------------------------------------------------

    /** Mirrors test_bridge_goggles2.py test_allowlist_is_exactly_the_four_virtual_flight_commands. */
    @Test
    fun test_allowlist_is_exactly_the_four_virtual_flight_commands() {
        assertEquals(setOf(0x00 to 0x00, 0x00 to 0xFF, 0x0B to 0x1A, 0x0B to 0x53), ALLOWED.keys)
        assertFalse((0x07 to 0x64) in ALLOWED)
        assertEquals(ALLOWED.keys, TEMPLATES.values.map { it.cmd }.toSet())
        assertEquals(
            mapOf(1 to listOf("identity"), 2 to listOf("heartbeat", "identity", "simulator mode", "video")),
            STAGE_TEMPLATES,
        )
    }

    /** The bytes of the three control packets: the PC program's own, and the same ones from the phone's address. */
    @Test
    fun test_the_control_packets_are_the_original_bytes() {
        assertArrayEquals(hex("551304032a1c010040000000002000000024e7"), buildPacket("heartbeat", 1, Route.PC))
        assertArrayEquals(hex("550e04662a3c01004000ff002b4b"), buildPacket("identity", 1, Route.PC))
        assertArrayEquals(hex("551104922a1c0100400b1a010100009bc9"), buildPacket("simulator mode", 1, Route.PC))
        assertArrayEquals(hex("55130403021c0100400000000020000000ec7f"), buildPacket("heartbeat", 1, Route.PHONE))
        assertArrayEquals(hex("550e0466023c01004000ff0067d0"), buildPacket("identity", 1, Route.PHONE))
        assertArrayEquals(hex("55110492021c0100400b1a01010000bb97"), buildPacket("simulator mode", 1, Route.PHONE))
    }

    /** Mirrors test_bridge_goggles2.py test_service_mode_packet_never_passes_the_guard. */
    @Test
    fun test_service_mode_packet_never_passes_the_guard() {
        for (route in Route.values()) {
            for (guard in listOf(Guard(route), named("E3T ZV901 SIM", route))) {
                // The Goggles 3 service-mode (ADB enable) packet never passes.
                assertForbidden(guard, makePkt(0x1B, 0x07, 0x64, byteArrayOf(0x01), 0x40, 0x2711))
                assertForbidden(guard, makePkt(0x1B, 0x07, 0x64, byteArrayOf(0x01), 0x40, 0x2711, sender = route.sender))
                // Other command ids outside the four templates never pass.
                for ((cmdSet, cmdId) in listOf(0x07 to 0x64, 0x00 to 0x01, 0x00 to 0x51, 0x00 to 0x32, 0x00 to 0x4F, 0x07 to 0x65)) {
                    assertForbidden(guard, v1(cmdSet, cmdId))
                }
            }
        }
    }

    /** Mirrors test_bridge_goggles2.py test_allowed_packets_pass_and_are_counted. */
    @Test
    fun test_allowed_packets_pass_and_are_counted() {
        val guard = named("E3T ZV901 SIM") // stage 2, one identity request sent
        guard.checkOutgoing(buildPacket("heartbeat", 1, Route.PC))
        guard.checkOutgoing(buildPacket("simulator mode", 1, Route.PC))
        guard.checkOutgoing(videoWrite(100))
        guard.checkOutgoing(buildPacket("heartbeat", 2, Route.PC) + buildPacket("identity", 3, Route.PC)) // two in one write
        assertEquals(mapOf((0 to 0) to 2, (0 to 255) to 2, (11 to 26) to 1, (11 to 83) to 1), guard.sent)
        // set and id alone are not enough: route and payload count
        for ((cmdSet, cmdId) in ALLOWED.keys) {
            assertForbidden(guard, v1(cmdSet, cmdId))
        }
    }

    /**
     * Every field of a template counts, each on its own: sender, receiver, flags, command set, command id, payload
     * (test_bridge_goggles2.py test_whole_packets_only). One changed byte with checksums that fit is another packet.
     */
    @Test
    fun test_every_field_of_a_packet_counts() {
        for (route in Route.values()) {
            val guard = named("E3T ZV901 SIM", route)
            val packets = listOf("heartbeat", "identity", "simulator mode").map { buildPacket(it, 1, route) } +
                (if (route == Route.PC) listOf(videoWrite(1)) else emptyList())
            for (whole in packets) {
                guard.checkOutgoing(whole)
                val body = whole.copyOfRange(4, whole.size - 2)
                // sender, receiver, flags, command set, command id; then the payload of a control packet
                for (at in listOf(0, 1, 4, 5, 6) + (if (whole.size < V1_FRAMING) 7 until body.size else emptyList())) {
                    for (value in 0..255) {
                        val other = body.copyOf().also { it[at] = value.toByte() }
                        if (!other.contentEquals(body)) assertForbidden(guard, frame(other), "byte $at = $value")
                    }
                }
            }
        }
    }

    /** The response bit and the encryption bits are flags like any other: refused in stage 1 too. */
    @Test
    fun test_the_identity_request_with_other_flags_or_from_another_sender_is_refused() {
        for (route in Route.values()) {
            for (flags in listOf(0xC0, 0x41, 0x47, 0x00, 0x60)) {
                assertForbidden(Guard(route), makePkt(GOGGLES_1, 0x00, 0xFF, byteArrayOf(0), flags, 1, route.sender))
            }
        }
        assertForbidden(Guard(Route.PHONE), buildPacket("identity", 1, Route.PC))
        assertForbidden(Guard(Route.PC), buildPacket("identity", 1, Route.PHONE))
    }

    /** Mirrors test_bridge_goggles2.py test_bytes_that_are_not_v1_packets_never_go_out. */
    @Test
    fun test_bytes_that_are_not_v1_packets_never_go_out() {
        val guard = named("E3T ZV901 SIM")
        assertEquals(0, guard.checkOutgoing(byteArrayOf()).size) // an empty write is nothing to reject
        val whole = buildPacket("heartbeat", 1, Route.PC)
        for (junk in listOf(byteArrayOf(0x55), ByteArray(20), whole.copyOf(whole.size - 1), whole + byteArrayOf(0x01))) {
            assertForbidden(guard, junk)
        }
    }

    /** One checksum wrong and the other right, and a version that is not 1 with both right. */
    @Test
    fun test_each_checksum_and_the_version_count() {
        val guard = named("E3T ZV901 SIM")
        fun withCrc16(head: ByteArray): ByteArray {
            val crc = crc16(head)
            return head + byteArrayOf(crc.toByte(), (crc shr 8).toByte())
        }
        val whole = buildPacket("identity", 1, Route.PC)
        val head = whole.copyOf(whole.size - 2)
        guard.checkOutgoing(withCrc16(head))
        assertForbidden(guard, withCrc16(head.copyOf().also { it[3] = (it[3] + 1).toByte() }), "header checksum")
        assertForbidden(guard, whole.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }, "packet checksum")
        for (version in listOf(0, 2, 3, 63)) {
            val other = head.copyOf().also { it[2] = (version shl 2).toByte() }
            other[3] = crc8(other.copyOf(3)).toByte()
            assertForbidden(guard, withCrc16(other), "version $version")
        }
    }

    /** Video carries 1 to 978 encoded bytes after its header, and never travels with a control packet. */
    @Test
    fun test_video_by_size_and_never_mixed_with_control() {
        val guard = named("E3T ZV901 SIM")
        assertForbidden(guard, makePkt(GOGGLES_1, 0x0B, 0x53, ByteArray(VIDEO_HEADER), FLAGS_VIDEO, 1), "no picture byte")
        guard.checkOutgoing(makePkt(GOGGLES_1, 0x0B, 0x53, ByteArray(VIDEO_HEADER + V1_CHUNK), FLAGS_VIDEO, 1))
        for (control in listOf("heartbeat", "identity", "simulator mode").map { buildPacket(it, 1, Route.PC) }) {
            assertForbidden(guard, control + videoWrite(100))
            assertForbidden(guard, videoWrite(100) + control)
        }
    }

    /** Nobody outside can change what may go out: not a payload, not the table, not a stage. */
    @Test
    fun test_the_allowlist_cannot_be_changed_from_outside() {
        TEMPLATES["simulator mode"]!!.payload!![0] = 9
        val changed = makePkt(GOGGLES_0, 0x0B, 0x1A, byteArrayOf(9, 1, 0, 0), FLAGS_CONTROL, 1)
        assertForbidden(named("E3T ZV901 SIM"), changed)
        @Suppress("UNCHECKED_CAST")
        val table = TEMPLATES as MutableMap<String, Template>
        assertRaises<UnsupportedOperationException> { table["identity"] = TEMPLATES["simulator mode"]!! }
        @Suppress("UNCHECKED_CAST")
        val stages = STAGE_TEMPLATES as MutableMap<Int, List<String>>
        assertRaises<UnsupportedOperationException> { stages[1] = listOf("video") }
        assertRaises<UnsupportedOperationException> { (STAGE_TEMPLATES[1] as MutableList<String>)[0] = "video" }
    }

    // --- the phone's video packet, DUML V2 ----------------------------------------------------------------

    /** goggles-bridge's serializer and the guard agree on the phone's video packet; the PC route has none. */
    @Test
    fun test_the_phone_sends_v2_video_and_the_pc_v1() {
        val phone = named("E3T ZV901 SIM", Route.PHONE)
        assertEquals("video", templateOf(phone.checkOutgoing(v2Video).single(), Route.PHONE))
        assertForbidden(phone, videoWrite(100), "V1 video from the PC's address")
        assertForbidden(phone, makePkt(GOGGLES_1, 0x0B, 0x53, ByteArray(33), FLAGS_VIDEO, 1, APP_ADDR), "V1 video from the phone's")
        assertForbidden(named("E3T ZV901 SIM", Route.PC), v2Video)
        assertForbidden(Guard(Route.PHONE), v2Video) // stage 1
        assertForbidden(phone, v2Video + buildPacket("heartbeat", 1, Route.PHONE))
        assertForbidden(phone, v2Video + videoWrite(100))
    }

    /** Of the V2 header only length and sequence may differ: every other byte, one at a time, is refused. */
    @Test
    fun test_only_the_exact_v2_video_header_passes() {
        val phone = named("E3T ZV901 SIM", Route.PHONE)
        for (at in listOf(1, 2, 5, 6) + (11..22) + listOf(24, 25, 26)) {
            for (value in 0..255) {
                if (value != v2Video[at].toInt() and 0xFF) assertForbidden(phone, v2With(at, value), "byte $at = $value")
            }
        }
        for (at in 7..10) phone.checkOutgoing(v2With(at, 0xEE)) // the 32-bit sequence is free
        // and 1 to 65 404 encoded bytes behind it
        for ((encoded, goes) in listOf(0 to false, 1 to true, V2_CHUNK to true, V2_CHUNK + 1 to false)) {
            val packet = v2Video.copyOf(V2_HEADER) + ByteArray(VIDEO_HEADER + encoded + 2)
            packet[3] = packet.size.toByte()
            packet[4] = (packet.size shr 8).toByte()
            if (goes) phone.checkOutgoing(refit(packet)) else assertForbidden(phone, refit(packet), "$encoded encoded bytes")
        }
    }

    /** Heartbeat, identity and simulator mode in V2 framing are not packets of ours, in any stage. */
    @Test
    fun test_control_packets_in_v2_framing_never_pass() {
        for ((name, t) in TEMPLATES) {
            val payload = t.payload ?: continue
            val header = v2Video.copyOf(V2_HEADER)
            header[3] = (V2_HEADER + payload.size + 2).toByte()
            header[24] = t.cmd.first.toByte()
            header[25] = t.cmd.second.toByte()
            header[18] = (t.receiver shr 5).toByte()
            val packet = refit(header + payload + ByteArray(2))
            for (route in Route.values()) {
                assertForbidden(Guard(route), packet, name)
                assertForbidden(named("E3T ZV901 SIM", route), packet, name)
            }
        }
    }

    /** Each V2 checksum counts on its own, and a length without room for a packet is a refusal, not a crash. */
    @Test
    fun test_v2_checksums_and_lengths_count() {
        val phone = named("E3T ZV901 SIM", Route.PHONE)
        assertForbidden(phone, v2Video.copyOf().also { it[it.size - 1] = 0 }, "packet checksum")
        val header = v2Video.copyOf().also { it[V2_CRC8] = 0 }
        val crc = crc16(header.copyOf(header.size - 2))
        header[header.size - 2] = crc.toByte()
        header[header.size - 1] = (crc shr 8).toByte()
        assertForbidden(phone, header, "header checksum")
        for (size in 0..V2_HEADER + 2 + VIDEO_HEADER) {
            val short = v2Video.copyOf(maxOf(size, V2_HEADER))
            short[3] = size.toByte()
            short[V2_CRC8] = crc8(short.copyOf(V2_CRC8)).toByte()
            if (size >= 4) {
                val fits = crc16(short.copyOf(size - 2))
                short[size - 2] = fits.toByte()
                short[size - 1] = (fits shr 8).toByte()
            }
            assertForbidden(phone, short + buildPacket("identity", 1, Route.PHONE), "length $size")
        }
        for (cut in 1 until v2Video.size) assertForbidden(phone, v2Video.copyOf(cut), "cut at $cut")
        // 27 and 28 bytes: the checksum lies inside the header. With the right sequence it reads as the command there,
        // everything fits, and the payload would end before it begins.
        for (size in listOf(V2_HEADER, V2_HEADER + 1)) {
            val short = v2Video.copyOf(size)
            short[3] = size.toByte()
            var found = 0
            for (seq in 0..0xFFFFF) {
                for (i in 0..3) short[7 + i] = (seq shr (8 * i)).toByte()
                short[V2_CRC8] = crc8(short.copyOf(V2_CRC8)).toByte()
                val crc = crc16(short.copyOf(size - 2))
                val fits = if (size == V2_HEADER) crc == 0x0053 else crc and 0xFF == 0x00
                if (!fits) continue
                short[size - 2] = crc.toByte()
                short[size - 1] = (crc shr 8).toByte()
                assertForbidden(phone, short + v2Video, "length $size")
                found++
                if (found == 3) break
            }
            assertEquals("length $size", 3, found)
        }
    }

    // --- the identity gate ------------------------------------------------------------------------------

    /** Mirrors test_bridge_goggles2.py test_identity_gate_sends_simulator_mode_only_to_zv900_zv901. */
    @Test
    fun test_identity_gate_sends_simulator_mode_only_to_zv900_zv901() {
        val simulator = buildPacket("simulator mode", 1, Route.PC)
        // At stage 1 (before any identity) simulator mode is not allowed.
        assertForbidden(Guard(Route.PC), simulator)
        // Integra (ZV901): stage 2 opens without consent, simulator mode may go out.
        val integra = named("E3T ZV901 SIM")
        assertEquals(2, integra.stage)
        integra.checkOutgoing(simulator)
        // Goggles 2 (ZV900): stage 2 opens only with the app's consent (contract C1), which is off by default.
        val noConsent = Guard(Route.PC)
        noConsent.checkOutgoing(buildPacket("identity", 7, Route.PC))
        val refused = assertRaises<ConsentRefused> { noConsent.received(identityReply("E3T ZV900 AC SIM", Route.PC)) }
        assertEquals("goggles2_needs_consent", refused.code)
        assertEquals(1, noConsent.stage) // nothing beyond the identity request was allowed
        val consent = named("E3T ZV900 AC SIM", consent = true)
        assertEquals(2, consent.stage)
        consent.checkOutgoing(simulator)
        // Goggles 3 (ZV902) and any other model end the session.
        assertRaises<Goggles3Answered> { named("E3T ZV902 AC", consent = true) }
        for (identity in listOf(
            "DJI ZV300 N3", "WM260 drone", "", "E3T ZV9011", "E3T ZV901A", "DJI E3T ZV901", " E3T ZV901", "e3t zv901",
            "E3T ZV902 ZV901",
        )) {
            val e = assertRaises<IdentityRefused> { named(identity, consent = true) }
            assertFalse(identity, e is Goggles3Answered)
        }
        assertEquals(2, named("E3T ZV901").stage) // the text may end after the code, or go on after a NUL
        assertEquals(2, named("E3T ZV901\u0000x").stage)
    }

    /** test_bridge_goggles2.py test_match_identity_*: only a valid answer to this very request, to us, counts. */
    @Test
    fun test_only_a_valid_reply_to_our_own_request_opens_stage_2() {
        for (route in Route.values()) {
            val good = identityReply("E3T ZV901 SIM", route)
            val silent = Guard(route)
            silent.received(good) // nothing was asked
            assertEquals(1, silent.stage)
            val other = if (route == Route.PC) Route.PHONE else Route.PC
            val bad = mapOf(
                "another sequence" to identityReply("E3T ZV901 SIM", route, seq = 8),
                "no response bit" to identityReply("E3T ZV901 SIM", route, flags = 0),
                "status 01" to identityReply("E3T ZV901 SIM", route, status = 1),
                "from the other address" to identityReply("E3T ZV901 SIM", route, sender = GOGGLES_0),
                "to somebody else" to identityReply("E3T ZV901 SIM", other),
                "another command" to makePkt(route.sender, 0x00, 0x4F, byteArrayOf(0) + "E3T ZV901".toByteArray(), RESPONSE_BIT, 7, GOGGLES_1),
                "a wrong packet checksum" to good.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() },
                "a wrong header checksum" to wrongHeaderChecksum(good),
                "no packet around it" to "E3T ZV901 SIM".toByteArray(),
                "cut" to good.copyOf(good.size - 1),
            )
            for ((what, bytes) in bad) {
                val guard = Guard(route)
                guard.checkOutgoing(buildPacket("identity", 7, route))
                guard.received(bytes)
                assertEquals(what, 1, guard.stage)
            }
            // in pieces, behind other bytes and behind another message it still counts
            val guard = Guard(route)
            guard.checkOutgoing(buildPacket("identity", 7, route))
            val stream = hex("55cc49571d000000") + makePkt(route.sender, 0x09, 0x43, ByteArray(5), 0, 7, GOGGLES_1) + good
            for (byte in stream) guard.received(byteArrayOf(byte))
            assertEquals(2, guard.stage)
        }
    }

    /** bridge_goggles2.py transport_factory: once refused, nothing more goes out, whatever is said later. */
    @Test
    fun test_a_refusal_is_final() {
        for (text in listOf("E3T ZV902", "WM260", "", "E3T ZV900")) {
            val guard = Guard(Route.PC)
            guard.checkOutgoing(buildPacket("identity", 7, Route.PC))
            val first = assertRaises<Refused> { guard.received(identityReply(text, Route.PC)) }
            assertEquals(first, assertRaises<Refused> { guard.checkOutgoing(buildPacket("identity", 8, Route.PC)) })
            assertEquals(first, assertRaises<Refused> { guard.received(identityReply("E3T ZV901", Route.PC, seq = 8)) })
            assertEquals(1, guard.stage)
        }
        // the same when the goggles were an Integra at first and another model answers the second request
        val guard = named("E3T ZV901")
        guard.checkOutgoing(buildPacket("identity", 9, Route.PC))
        assertRaises<Refused> { guard.received(identityReply("E3T ZV902", Route.PC, seq = 9)) }
        assertRaises<Refused> { guard.checkOutgoing(buildPacket("heartbeat", 1, Route.PC)) }
    }

    // --- the frame guard ---------------------------------------------------------------------------------

    /** Mirrors test_bridge_goggles2.py test_frame_limit_is_56000_and_never_raised. */
    @Test
    fun test_frame_limit_is_56000_and_never_raised() {
        assertEquals(56_000, MAX_FRAME_BYTES)
        assertEquals(56_000 * 8, MAX_VBV_BITS)
        assertEquals(58_610, wireLimit(56_000))
    }

    /** Mirrors test_bridge_goggles2.py test_frame_guard_drops_a_larger_frame_and_stops_after_three. */
    @Test
    fun test_frame_guard_drops_a_larger_frame_and_stops_after_three() {
        val events = ArrayList<Pair<String, Map<String, Int>>>()
        val fg = FrameGuard(named("E3T ZV901"), clock = { 0.0 }, onEvent = { e, f -> events.add(e to f) })
        var writesToTransport = 0
        fun send(data: ByteArray) {
            if (fg.write(data).isNotEmpty()) writesToTransport++
        }
        send(videoWrite(56_000)) // exactly the limit: sent
        send(videoWrite(56_000)) // the next frame starts from zero
        assertEquals(2, writesToTransport)
        send(videoWrite(56_001, key = true)) // one byte over: not sent, the stream goes on
        assertEquals("frame_dropped", events.last().first)
        assertEquals(56_001, events.last().second["frame_bytes"])
        send(videoWrite(100)) // no keyframe yet: dropped too, not counted
        send(videoWrite(56_001, key = true)) // a keyframe, also too large: second drop
        try {
            fg.write(videoWrite(56_001, key = true)) // the third within 10 s: the stream stops
            fail("expected FrameTooLarge after three drops")
        } catch (tooLarge: FrameTooLarge) {
            // ok
        }
        assertEquals("frame_guard", events.last().first)
        try {
            fg.write(videoWrite(100)) // nothing more after the stop
            fail("expected FrameTooLarge after the stop")
        } catch (tooLarge: FrameTooLarge) {
            // ok
        }
        assertEquals(2, writesToTransport)
        assertEquals(mapOf((11 to 83) to 116), fg.sent) // only the two fitting frames' 58 packets each went out
    }

    /** GuardedTransport.write: the packet guard and the cap are one door. Neither passes what the other refuses. */
    @Test
    fun test_the_frame_guard_asks_the_packet_guard_first() {
        val stage1 = FrameGuard(Guard(Route.PC), clock = { 0.0 })
        assertRaises<ForbiddenPacket> { stage1.write(videoWrite(100)) }
        assertRaises<ForbiddenPacket> { stage1.write(buildPacket("simulator mode", 1, Route.PC)) }
        val stage2 = FrameGuard(named("E3T ZV901"), clock = { 0.0 })
        assertRaises<ForbiddenPacket> { stage2.write(makePkt(0x1B, 0x07, 0x64, byteArrayOf(0x01), 0x40, 0x2711)) }
        assertRaises<ForbiddenPacket> { stage2.write(buildPacket("heartbeat", 1, Route.PC) + videoWrite(60_000, key = true)) }
        assertArrayEquals(buildPacket("heartbeat", 1, Route.PC), stage2.write(buildPacket("heartbeat", 1, Route.PC)))
    }

    /** What went out is what was checked: a caller that changes its array afterwards changes nothing. */
    @Test
    fun test_the_bytes_that_go_out_are_a_copy() {
        val mine = buildPacket("heartbeat", 1, Route.PC)
        val out = FrameGuard(named("E3T ZV901"), clock = { 0.0 }).write(mine)
        mine.fill(0)
        assertArrayEquals(buildPacket("heartbeat", 1, Route.PC), out)
    }

    /** test_bridge_goggles2.py: DROP_WINDOW_S 10, counted from the drop that is ten seconds old. */
    @Test
    fun test_three_drops_count_within_ten_seconds() {
        fun third(at: Double): FrameGuard {
            var now = 0.0
            val fg = FrameGuard(named("E3T ZV901"), clock = { now })
            for (t in listOf(0.0, 5.0)) {
                now = t
                assertEquals(0, fg.write(videoWrite(56_001, key = true)).size)
                assertTrue(fg.write(videoWrite(100, key = true)).isNotEmpty()) // a keyframe: the stream is whole again
            }
            now = at
            fg.write(videoWrite(56_001, key = true))
            return fg
        }
        assertRaises<FrameTooLarge> { third(9.9) }
        assertFalse(third(10.0).isStopped)
    }

    /** test_bridge_goggles2.py: RESYNC_LIMIT_S 3, a stream without a keyframe after a drop does not stay frozen. */
    @Test
    fun test_no_keyframe_within_three_seconds_of_a_drop_stops_the_stream() {
        var now = 0.0
        val fg = FrameGuard(named("E3T ZV901"), clock = { now })
        fg.write(videoWrite(56_001, key = true))
        now = 2.9
        assertEquals(0, fg.write(videoWrite(100)).size)
        now = 3.0
        assertRaises<FrameTooLarge> { fg.write(videoWrite(100)) }
        assertTrue(fg.isStopped)
    }

    /** A frame is counted across writes: too large at once it is dropped, grown after a part went out it is a stop. */
    @Test
    fun test_a_frame_is_measured_across_writes() {
        val whole = FrameGuard(named("E3T ZV901"), clock = { 0.0 })
        assertTrue(whole.write(videoWrite(978 * 50, last = false)).isNotEmpty())
        assertTrue(whole.write(videoWrite(56_000 - 978 * 50)).isNotEmpty()) // exactly the limit in two writes
        val grown = FrameGuard(named("E3T ZV901"), clock = { 0.0 })
        assertTrue(grown.write(videoWrite(978 * 50, last = false)).isNotEmpty())
        assertRaises<FrameTooLarge> { grown.write(videoWrite(56_001 - 978 * 50)) }
        assertRaises<FrameTooLarge> { grown.write(buildPacket("heartbeat", 1, Route.PC)) } // the link is over, control too
    }

    // --- accessory identity ------------------------------------------------------------------------------

    /** Point 4 of docs/tasks/aoa-guard.md: only manufacturer DJI and model com.dji.logiclink is accepted. */
    @Test
    fun test_is_dji_accessory_accepts_only_logiclink() {
        assertTrue(isDjiAccessory("DJI", "com.dji.logiclink"))
        assertFalse(isDjiAccessory("DJI", "com.dji.link"))
        assertFalse(isDjiAccessory("DJI", "WM160"))
        assertFalse(isDjiAccessory("Other", "com.dji.logiclink"))
        assertFalse(isDjiAccessory("", ""))
    }
}
