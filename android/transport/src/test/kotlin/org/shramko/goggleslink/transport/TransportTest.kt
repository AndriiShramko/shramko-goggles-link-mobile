/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * JVM tests of the Integra / Goggles 2 AOA transport (#12). No phone, no goggles, no USB: the send sink
 * and the clock are injected, and the guard the session sends through is the real one (android/guard).
 * Each test mirrors a rule of docs/design/integra-aoa.md and the main project's
 * tests/test_bridge_goggles2.py it is ported from.
 */
package org.shramko.goggleslink.transport

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.shramko.goggleslink.guard.ConsentRefused
import org.shramko.goggleslink.guard.ForbiddenPacket
import org.shramko.goggleslink.guard.FrameGuard
import org.shramko.goggleslink.guard.GOGGLES_1
import org.shramko.goggleslink.guard.Goggles3Answered
import org.shramko.goggleslink.guard.Guard
import org.shramko.goggleslink.guard.parsePackets
import org.shramko.goggleslink.guard.templateOf

/** An H.264 Annex-B access unit that starts with an IDR slice (NAL type 5): a keyframe. */
private fun keyframe(size: Int): ByteArray {
    val f = ByteArray(size)
    f[0] = 0; f[1] = 0; f[2] = 0; f[3] = 1
    if (size > 4) f[4] = 0x65 // NAL header: reserved bit 0, nal_ref_idc 3, type 5 (IDR)
    return f
}

private class Sink {
    val sent = ArrayList<ByteArray>()
    fun add(b: ByteArray) { sent.add(b) }
}

private fun session(sink: Sink, consent: Boolean = false, clock: () -> Long = { 1000L },
                     frameGuard: FrameGuard = FrameGuard(clock = { 0.0 })): TransportSession =
    TransportSession(Guard(), frameGuard, { sink.add(it) }, clock, consent)

class TransportTest {
    // --- LogicLink framing (MOBILE_PROTOCOL.md "LogicLink") ---

    @Test
    fun test_logiclink_wrap_unwrap_roundtrip_and_channels() {
        val inner = byteArrayOf(0x55, 0x01, 0x02, 0x03)
        val video = LogicLink.wrap(LogicLink.VIDEO_PORT, inner)
        val command = LogicLink.wrap(LogicLink.COMMAND_PORT, inner)
        assertEquals(0x55, video[0].toInt() and 0xFF)
        assertEquals(0xCC, video[1].toInt() and 0xFF)
        assertEquals(LogicLink.VIDEO_PORT, LogicLink.channel(video))
        assertEquals(LogicLink.COMMAND_PORT, LogicLink.channel(command))
        assertArrayEquals(inner, LogicLink.unwrap(video))
        assertArrayEquals(inner, LogicLink.unwrap(command))
        assertNull(LogicLink.unwrap(byteArrayOf(0x55, 0x01))) // too short to be wrapped
        assertNull(LogicLink.unwrap(byteArrayOf(0x11, 0x22))) // not the 55 cc magic
    }

    // --- The V2 video packet the guard parses (MOBILE_PROTOCOL.md "DUML V2" + "Video metadata") ---

    @Test
    fun test_v2_video_packet_parses_as_the_video_template() {
        val chunk = ByteArray(100) { (it % 251).toByte() }
        val pkt = DumlV2Video.packet(chunk, 7, 12345, DumlV2Video.Position(first = true, last = true))
        assertEquals(0x55, pkt[0].toInt())
        assertEquals(0x18, pkt[1].toInt())
        assertEquals(0x08, pkt[2].toInt())
        val pkts = parsePackets(pkt) // validates the V2 length, CRC-8 and CRC-16
        assertEquals(1, pkts.size)
        val p = pkts[0]
        assertEquals(0x0B to 0x53, p.cmd)
        assertEquals(GOGGLES_1, p.receiver)
        assertEquals(TransportSession.APP, p.sender) // the phone sender, type 2 / ID 0
        assertEquals(32 + 100, p.payload.size) // 32-byte video metadata then the chunk
        assertEquals("video", templateOf(p))
    }

    @Test
    fun test_v2_video_packetizer_splits_a_picture_over_chunks() {
        val picture = keyframe(70_000) // over one 65 404-byte chunk
        val packets = DumlV2Video.packets(picture, 0, 999)
        assertEquals(2, packets.size)
        val first = parsePackets(packets[0])[0]
        val last = parsePackets(packets[1])[0]
        assertEquals(65_404 + 32, first.payload.size)
        assertEquals((70_000 - 65_404) + 32, last.payload.size)
        assertEquals("video", templateOf(first))
        assertEquals("video", templateOf(last))
    }

    // --- The session sends only through the guard (the allowlist, the stage and the identity gate) ---

    @Test
    fun test_video_is_refused_before_the_identity_gate() {
        val sink = Sink()
        val s = session(sink)
        s.identityRequest()
        assertEquals(1, sink.sent.size) // only the identity request went out (stage 1)
        assertEquals(LogicLink.COMMAND_PORT, LogicLink.channel(sink.sent[0]))
        assertEquals("identity", templateOf(parsePackets(LogicLink.unwrap(sink.sent[0])!!)[0]))
        try {
            s.sendPicture(keyframe(1000))
            fail("stage 1 must not send video")
        } catch (e: ForbiddenPacket) {
            // expected: the guard refuses video until the goggles named themselves
        }
        assertEquals(1, sink.sent.size)
    }

    @Test
    fun test_integra_identity_opens_stage2_and_video_goes_out_wrapped() {
        val sink = Sink()
        val guard = Guard()
        val s = TransportSession(guard, FrameGuard(clock = { 0.0 }), { sink.add(it) }, { 1000L }, false)
        s.identityRequest()
        assertEquals(1, guard.stage) // stage 1: identity only
        s.noteIdentityReply("E3T ZV901 DJI Goggles Integra")
        assertEquals(2, guard.stage) // the Integra identity opened stage 2
        s.sendPicture(keyframe(1000))
        assertEquals(2, sink.sent.size)
        assertEquals(LogicLink.VIDEO_PORT, LogicLink.channel(sink.sent[1]))
        assertEquals("video", templateOf(parsePackets(LogicLink.unwrap(sink.sent[1])!!)[0]))
    }

    @Test
    fun test_goggles2_opens_stage2_only_with_consent() {
        val sink = Sink()
        val noConsent = session(sink, consent = false)
        noConsent.identityRequest()
        try {
            noConsent.noteIdentityReply("E3T ZV900 DJI Goggles 2")
            fail("Goggles 2 without consent must be refused")
        } catch (e: ConsentRefused) {
            assertEquals(ConsentRefused.CODE, e.code)
        }
        val withConsent = session(sink, consent = true)
        withConsent.identityRequest()
        withConsent.noteIdentityReply("E3T ZV900 DJI Goggles 2") // must not raise
        withConsent.sendPicture(keyframe(1000))
        assertTrue(sink.sent.any { LogicLink.channel(it) == LogicLink.VIDEO_PORT })
    }

    @Test
    fun test_goggles3_ends_the_session() {
        val sink = Sink()
        val s = session(sink)
        s.identityRequest()
        try {
            s.noteIdentityReply("E3T ZV902 DJI Goggles 3")
            fail("a Goggles 3 answer must end the Virtual Flight session")
        } catch (e: Goggles3Answered) {
            // expected
        }
    }

    // --- The frame cap and the encoder-output gate (the guard's rules, on the phone route) ---

    @Test
    fun test_frame_cap_drops_an_oversized_frame_and_the_next_keyframe_resyncs() {
        val sink = Sink()
        var now = 0.0
        val s = session(sink, frameGuard = FrameGuard(clock = { now }))
        s.identityRequest()
        s.noteIdentityReply("E3T ZV901 DJI Goggles Integra")
        sink.sent.clear()
        s.sendPicture(keyframe(60_000)) // over the 56 000 cap: dropped whole, nothing goes out
        assertEquals(0, sink.sent.size)
        s.sendPicture(keyframe(1000)) // a keyframe after the drop: sent (resync satisfied)
        assertEquals(1, sink.sent.size)
        assertEquals(LogicLink.VIDEO_PORT, LogicLink.channel(sink.sent[0]))
    }

    @Test
    fun test_encoder_check_refuses_a_malformed_frame() {
        assertFalse(EncoderCheck.isWellFormedAccessUnit(ByteArray(0)))
        assertFalse(EncoderCheck.isWellFormedAccessUnit(byteArrayOf(1, 2, 3))) // no start code
        assertFalse(EncoderCheck.isWellFormedAccessUnit(byteArrayOf(0, 0, 1, 0x85.toByte()))) // reserved bit set
        assertTrue(EncoderCheck.isWellFormedAccessUnit(keyframe(1000)))
        val sink = Sink()
        val s = session(sink)
        s.identityRequest()
        s.noteIdentityReply("E3T ZV901 DJI Goggles Integra")
        sink.sent.clear()
        try {
            s.sendPicture(byteArrayOf(1, 2, 3))
            fail("a malformed access unit must be refused")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        assertEquals(0, sink.sent.size)
    }

    // --- The control packets the session sends are the guard's templates on the command channel ---

    @Test
    fun test_heartbeat_and_simulator_mode_are_the_guard_templates() {
        val sink = Sink()
        val s = session(sink)
        s.identityRequest()
        s.noteIdentityReply("E3T ZV901 DJI Goggles Integra")
        s.heartbeat()
        s.simulatorMode()
        val names = sink.sent.map { templateOf(parsePackets(LogicLink.unwrap(it)!!)[0]) }
        assertTrue(names.contains("heartbeat"))
        assertTrue(names.contains("simulator mode"))
        assertTrue(sink.sent.all { LogicLink.channel(it) == LogicLink.COMMAND_PORT })
    }
}