/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * JVM tests for the Virtual Flight guard, one per rule, named after the main project's tests they mirror
 * in tests/test_bridge_goggles2.py (Shramko Goggles Link). Each test links its source test in a comment.
 * No device, no USB, no adb: the fake link is the byte arrays built here (docs/tasks/aoa-guard.md).
 */
package org.shramko.goggleslink.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GuardTest {

    // --- helpers mirroring tests/test_bridge_goggles2.py ---------------- -------------------------------

    /** A DUML V1 packet as the repo's duml builds it (bytes 9 and 10 are cmd_set / cmd_id). */
    private fun v1(cmdSet: Int, cmdId: Int, payload: ByteArray = byteArrayOf(0x00), seq: Int = 1): ByteArray =
        makePkt(GOGGLES_0, cmdSet, cmdId, payload, FLAGS_CONTROL, seq)

    /**
     * A video frame of [frameBytes] on the wire, as 978-byte chunks in 1023-byte V1 packets to 28/1 with
     * ack 0; byte 2 of the 32-byte video header is 1 on the last packet. Mirrors test_bridge_goggles2.py
     * video_write.
     */
    private fun videoWrite(frameBytes: Int, key: Boolean = false): ByteArray {
        val out = ArrayList<Byte>()
        var k = 0
        while (k < frameBytes) {
            val chunk = minOf(V1_CHUNK, frameBytes - k)
            val header = ByteArray(VIDEO_HEADER)
            if (k + chunk == frameBytes) header[VIDEO_LAST] = 1
            val body = ByteArray(chunk)
            if (key && k == 0) {
                body[0] = 0; body[1] = 0; body[2] = 0; body[3] = 1; body[4] = 0x65 // an IDR slice first
            }
            out.addAll(makePkt(GOGGLES_1, 0x0B, 0x53, header + body, 0x00, k).toList())
            k += chunk
        }
        return out.toByteArray()
    }

    private fun assertForbidden(guard: Guard, data: ByteArray) {
        try {
            guard.checkOutgoing(data)
            fail("expected ForbiddenPacket")
        } catch (refused: ForbiddenPacket) {
            // The guard refused the packet: this is the point of the test.
        }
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

    /** Mirrors test_bridge_goggles2.py test_service_mode_packet_never_passes_the_guard. */
    @Test
    fun test_service_mode_packet_never_passes_the_guard() {
        for (stage in 1..2) {
            val guard = Guard()
            if (stage == 2) guard.noteIdentityReply("E3T ZV901 SIM", consent = false)
            // The Goggles 3 service-mode (ADB enable) packet never passes.
            assertForbidden(guard, makePkt(0x1B, 0x07, 0x64, byteArrayOf(0x01), 0x40, 0x2711))
            // Other command ids outside the four templates never pass.
            for ((cmdSet, cmdId) in listOf(0x07 to 0x64, 0x00 to 0x01, 0x00 to 0x51, 0x00 to 0x32, 0x00 to 0x4F, 0x07 to 0x65)) {
                assertForbidden(guard, v1(cmdSet, cmdId))
            }
        }
    }

    /** Mirrors test_bridge_goggles2.py test_allowed_packets_pass_and_are_counted. */
    @Test
    fun test_allowed_packets_pass_and_are_counted() {
        val guard = Guard()
        guard.noteIdentityReply("E3T ZV901 SIM", consent = false) // stage 2
        guard.checkOutgoing(buildPacket("heartbeat", 1))
        guard.checkOutgoing(buildPacket("identity", 1))
        guard.checkOutgoing(buildPacket("simulator mode", 1))
        guard.checkOutgoing(videoWrite(100))
        guard.checkOutgoing(buildPacket("heartbeat", 2) + buildPacket("identity", 3)) // two packets in one write
        assertEquals(mapOf((0 to 0) to 2, (0 to 255) to 2, (11 to 26) to 1, (11 to 83) to 1), guard.sent)
        // set and id alone are not enough: route and payload count
        for ((cmdSet, cmdId) in ALLOWED.keys) {
            assertForbidden(guard, v1(cmdSet, cmdId))
        }
    }

    /** Mirrors test_bridge_goggles2.py test_bytes_that_are_not_v1_packets_never_go_out. */
    @Test
    fun test_bytes_that_are_not_v1_packets_never_go_out() {
        val guard = Guard()
        assertEquals(0, guard.checkOutgoing(byteArrayOf()).size) // an empty write is nothing to reject
        val whole = v1(0x00, 0x00)
        for (junk in listOf(byteArrayOf(0x55), ByteArray(20), whole.copyOf(whole.size - 1), whole + byteArrayOf(0x01))) {
            assertForbidden(guard, junk)
        }
    }

    // --- the identity gate ------------------------------------------------------------------------------

    /** Mirrors test_bridge_goggles2.py test_identity_gate_sends_simulator_mode_only_to_zv900_zv901. */
    @Test
    fun test_identity_gate_sends_simulator_mode_only_to_zv900_zv901() {
        // At stage 1 (before any identity) simulator mode is not allowed.
        assertForbidden(Guard(), buildPacket("simulator mode", 1))
        // Integra (ZV901): stage 2 opens without consent, simulator mode may go out.
        val integra = Guard()
        integra.noteIdentityReply("E3T ZV901 SIM", consent = false)
        assertEquals(2, integra.stage)
        integra.checkOutgoing(buildPacket("simulator mode", 1))
        // Goggles 2 (ZV900): stage 2 opens only with the app's consent (contract C1).
        val g2NoConsent = Guard()
        try {
            g2NoConsent.noteIdentityReply("E3T ZV900 AC SIM", consent = false)
            fail("expected ConsentRefused for ZV900 without consent")
        } catch (refused: ConsentRefused) {
            assertEquals(1, g2NoConsent.stage) // nothing beyond the identity request was allowed
        }
        val g2Consent = Guard()
        g2Consent.noteIdentityReply("E3T ZV900 AC SIM", consent = true)
        assertEquals(2, g2Consent.stage)
        g2Consent.checkOutgoing(buildPacket("simulator mode", 1))
        // Goggles 3 (ZV902) and any other model end the session.
        for (identity in listOf("E3T ZV902 AC", "DJI ZV300 N3", "WM260 drone", "")) {
            val guard = Guard()
            try {
                guard.noteIdentityReply(identity, consent = true)
                fail("expected the session to end for identity '$identity'")
            } catch (refused: Refused) {
                assertEquals(1, guard.stage)
            }
        }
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
        val fg = FrameGuard(clock = { 0.0 }, onEvent = { e, f -> events.add(e to f) })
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