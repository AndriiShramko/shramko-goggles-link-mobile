/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * JVM tests of the Integra / Goggles 2 AOA transport (#12). No phone, no goggles, no USB: the goggles are a fake
 * that answers from a script, the clocks are injected, and the guard the session sends through is the real one
 * (android/guard). Each test mirrors a rule of docs/design/integra-aoa.md and the main project's
 * tests/test_bridge_goggles2.py it is ported from.
 */
package org.shramko.goggleslink.transport

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.shramko.goggleslink.guard.APP_ADDR
import org.shramko.goggleslink.guard.ConsentRefused
import org.shramko.goggleslink.guard.DeviceRefused
import org.shramko.goggleslink.guard.ForbiddenPacket
import org.shramko.goggleslink.guard.FrameTooLarge
import org.shramko.goggleslink.guard.GOGGLES_1
import org.shramko.goggleslink.guard.Goggles3Answered
import org.shramko.goggleslink.guard.IdentityRefused
import org.shramko.goggleslink.guard.Refused
import org.shramko.goggleslink.guard.Route
import org.shramko.goggleslink.guard.SessionLost
import org.shramko.goggleslink.guard.SessionRefused
import org.shramko.goggleslink.guard.makePkt
import org.shramko.goggleslink.guard.parsePackets
import org.shramko.goggleslink.guard.templateOf
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

private fun hex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

/** An H.264 Annex-B access unit that starts with an IDR slice (NAL type 5): a keyframe. */
private fun keyframe(size: Int): ByteArray {
    val f = ByteArray(size)
    f[0] = 0; f[1] = 0; f[2] = 0; f[3] = 1
    if (size > 4) f[4] = 0x65 // NAL header: forbidden bit 0, nal_ref_idc 3, type 5 (IDR)
    return f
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

/** The goggles of one connection: what went out to them, and what they answer to it. */
private class FakeGoggles(
    /** The text of the identity answer, or null: no answer to that request. */
    var says: String? = "E3T ZV901 SIM",
    /** The payload of the answer to simulator mode, or null: silence, as outside the Virtual Flight screen. */
    var simulator: ByteArray? = byteArrayOf(0),
    var heartbeats: Boolean = true,
) {
    val sent = ArrayList<ByteArray>()
    private var waiting = ByteArray(0)

    fun names(): List<String> = sent.map { templateOf(parsePackets(LogicLink.unwrap(it)!!).single(), Route.PHONE)!! }

    fun take(wire: ByteArray) {
        sent.add(wire)
        val p = parsePackets(LogicLink.unwrap(wire)!!).single()
        val payload = when (templateOf(p, Route.PHONE)) {
            "heartbeat" -> if (heartbeats) byteArrayOf(0) else null
            "identity" -> says?.let { byteArrayOf(0) + it.toByteArray() }
            "simulator mode" -> simulator
            else -> null
        } ?: return
        waiting += LogicLink.wrap(
            LogicLink.COMMAND_PORT,
            makePkt(p.sender, p.cmd.first, p.cmd.second, payload, 0x80, p.seq, p.receiver),
        )
    }

    fun read(): ByteArray = waiting.also { waiting = ByteArray(0) }
}

/** A run on a clock that only the test moves. */
private class Bench(consent: Boolean? = null) {
    var now = 100.0
    var wall = 1_794_000_000_123L
    val run = if (consent == null) {
        TransportRun(clock = { now }, wallClockMs = { wall })
    } else {
        TransportRun(consent, clock = { now }, wallClockMs = { wall })
    }

    fun connect(goggles: FakeGoggles, send: (ByteArray) -> Unit = goggles::take): TransportSession =
        run.connect("DJI", "com.dji.logiclink", send)

    /** Reads and steps every tenth of a second until the session is READY, at most [seconds]. */
    fun start(session: TransportSession, goggles: FakeGoggles, seconds: Double = 10.0): TransportSession {
        val end = now + seconds
        while (session.step(goggles.read()) != TransportSession.State.READY && now < end) now += 0.1
        return session
    }

    fun ready(goggles: FakeGoggles): TransportSession = start(connect(goggles), goggles)
}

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
        val pkts = parsePackets(pkt) // validates the V2 length, the header, CRC-8 and CRC-16
        assertEquals(1, pkts.size)
        val p = pkts[0]
        assertEquals(0x0B to 0x53, p.cmd)
        assertEquals(GOGGLES_1, p.receiver)
        assertEquals(APP_ADDR, p.sender) // the phone sender, type 2 / ID 0
        assertEquals(32 + 100, p.payload.size) // 32-byte video metadata then the chunk
        assertEquals("video", templateOf(p, Route.PHONE))
    }

    /** Byte for byte what goggles-bridge's own serializer writes for the same picture, sequence and time. */
    @Test
    fun test_v2_video_packet_is_goggles_bridges_own() {
        val expected = "55cc4a5742000000551808420060007011010000000200010100011c000009aa0b530000000100701101007b94bbb2" +
            "ffffffff200000000500000001000000000000000000000165530d"
        val packet = DumlV2Video.packets(hex("0000000165"), 70_000, 1_794_000_000_123L.toInt()).single()
        assertArrayEquals(hex(expected), LogicLink.wrap(LogicLink.VIDEO_PORT, packet))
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
        assertEquals("video", templateOf(first, Route.PHONE))
        assertEquals("video", templateOf(last, Route.PHONE))
    }

    // --- The order of a connection: the PC program's, each packet after the answer to the one before ---

    @Test
    fun test_a_connection_starts_in_the_order_of_the_pc_program() {
        val bench = Bench()
        val goggles = FakeGoggles()
        val s = bench.connect(goggles)
        assertTrue(goggles.sent.isEmpty()) // a connection alone sends nothing
        val seen = ArrayList<Pair<TransportSession.State, String>>()
        repeat(5) {
            val state = s.step(goggles.read())
            seen.add(state to goggles.names().last())
        }
        assertEquals(
            listOf(
                TransportSession.State.ASKED to "identity",
                TransportSession.State.HEARTBEAT to "heartbeat",
                TransportSession.State.IDENTITY to "identity",
                TransportSession.State.SIMULATOR to "simulator mode",
                TransportSession.State.READY to "simulator mode",
            ),
            seen,
        )
        assertEquals(4, goggles.sent.size)
        assertTrue(goggles.sent.all { LogicLink.channel(it) == LogicLink.COMMAND_PORT })
        assertTrue(s.sendPicture(keyframe(1000)))
        assertEquals("video", goggles.names().last())
        assertEquals(LogicLink.VIDEO_PORT, LogicLink.channel(goggles.sent.last()))
    }

    /** goggles-bridge's session: the capture starts at "ready", which is the answer to simulator mode. */
    @Test
    fun test_no_picture_before_the_goggles_accepted_simulator_mode() {
        val bench = Bench()
        val goggles = FakeGoggles(simulator = null)
        val s = bench.connect(goggles)
        assertRaises<ForbiddenPacket> { s.sendPicture(keyframe(1000)) }
        repeat(4) {
            s.step(goggles.read())
            assertRaises<ForbiddenPacket> { s.sendPicture(keyframe(1000)) }
        }
        assertEquals("simulator mode", goggles.names().last()) // asked, but not answered
        assertFalse("video" in goggles.names())
        goggles.simulator = byteArrayOf(0)
        bench.start(s, goggles, 1.0) // the same request again after half a second, and now an answer
        assertTrue(s.sendPicture(keyframe(1000)))
    }

    /** An answer counts only from the one who was asked, to us, with the response bit and our sequence. */
    @Test
    fun test_a_foreign_answer_moves_nothing() {
        val bench = Bench()
        val goggles = FakeGoggles(simulator = null)
        val s = bench.connect(goggles)
        repeat(4) { s.step(goggles.read()) }
        val p = parsePackets(LogicLink.unwrap(goggles.sent.last())!!).single()
        fun answer(to: Int = p.sender, id: Int = p.cmd.second, flags: Int = 0x80, seq: Int = p.seq, from: Int = p.receiver) =
            makePkt(to, p.cmd.first, id, byteArrayOf(0), flags, seq, from)
        for (other in listOf(answer(to = 0x2A), answer(id = 0x1B), answer(flags = 0), answer(seq = p.seq + 1), answer(from = GOGGLES_1))) {
            assertEquals(TransportSession.State.SIMULATOR, s.step(other))
        }
        assertEquals(TransportSession.State.READY, s.step(answer()))
    }

    // --- The identity gate ---

    @Test
    fun test_goggles2_opens_stage2_only_with_consent() {
        for (bench in listOf(Bench(), Bench(consent = false))) { // off by default
            val goggles = FakeGoggles(says = "E3T ZV900 DJI Goggles 2")
            val refused = assertRaises<ConsentRefused> { bench.ready(goggles) }
            assertEquals(ConsentRefused.CODE, refused.code)
            assertEquals(listOf("identity"), goggles.names())
        }
        val goggles = FakeGoggles(says = "E3T ZV900 DJI Goggles 2")
        assertTrue(Bench(consent = true).ready(goggles).sendPicture(keyframe(1000)))
    }

    /** transport_factory: a refusal ends the run. No request, no picture, no new connection after it. */
    @Test
    fun test_a_refusal_ends_the_connection_and_the_run() {
        for ((text, kind) in listOf(
            "E3T ZV902 DJI Goggles 3" to Goggles3Answered::class.java, "WM260" to IdentityRefused::class.java,
            "" to IdentityRefused::class.java, "E3T ZV900" to ConsentRefused::class.java,
        )) {
            val bench = Bench()
            val goggles = FakeGoggles(says = text)
            val s = bench.connect(goggles)
            val first = assertRaises<Refused> { bench.start(s, goggles) }
            assertEquals(kind, first.javaClass)
            goggles.says = "E3T ZV901" // whatever is said later
            repeat(500) {
                bench.now += 1.0
                assertSame(first, assertRaises<Refused> { s.step(goggles.read()) })
                assertSame(first, assertRaises<Refused> { s.sendPicture(keyframe(1000)) })
            }
            assertSame(first, assertRaises<Refused> { bench.connect(goggles) })
            assertEquals(TransportSession.State.ENDED, s.state)
            assertEquals(listOf("identity"), goggles.names())
        }
    }

    /** The second identity answer of a connection is judged like the first. */
    @Test
    fun test_another_model_in_a_later_answer_ends_the_run() {
        val bench = Bench()
        val goggles = FakeGoggles()
        val s = bench.connect(goggles)
        repeat(2) { s.step(goggles.read()) }
        goggles.says = "E3T ZV902"
        assertRaises<Goggles3Answered> { bench.start(s, goggles) }
        assertFalse("simulator mode" in goggles.names())
        assertRaises<Goggles3Answered> { bench.connect(goggles) }
    }

    /** probe_identity and PROBE_ATTEMPTS: one request per connection, 1.5 s to answer, three connections per run. */
    @Test
    fun test_silence_ends_after_three_requests_not_endless() {
        val bench = Bench()
        val goggles = FakeGoggles(says = null)
        for (attempt in 1..3) {
            val s = bench.connect(goggles)
            repeat(15) {
                s.step()
                bench.now += 0.099
            }
            assertEquals(attempt, goggles.sent.size) // still one per connection
            bench.now += 0.1
            if (attempt < 3) assertRaises<SessionLost> { s.step() } else assertRaises<IdentityRefused> { s.step() }
            assertEquals(attempt, goggles.sent.size)
        }
        assertRaises<IdentityRefused> { bench.connect(goggles) }
        // each with a sequence of its own, as on the PC: 0x2700, 0x2701, 0x2702
        assertEquals(listOf(0x2700, 0x2701, 0x2702), goggles.sent.map { parsePackets(LogicLink.unwrap(it)!!).single().seq })
    }

    /** Only `DJI` / `com.dji.logiclink` gets a connection; the run ends before the first packet. */
    @Test
    fun test_another_accessory_is_refused_before_the_first_packet() {
        for ((maker, model) in listOf("DJI" to "com.dji.link", "DJI" to "WM160", "Other" to "com.dji.logiclink", "" to "")) {
            val bench = Bench()
            assertRaises<DeviceRefused> { bench.run.connect(maker, model) { throw AssertionError("sent") } }
            assertRaises<DeviceRefused> { bench.connect(FakeGoggles()) }
        }
    }

    /** A request the goggles refuse (d6 to simulator mode) ends the run; nothing is asked again. */
    @Test
    fun test_a_refused_simulator_mode_ends_the_run() {
        val bench = Bench()
        val goggles = FakeGoggles(simulator = hex("d6"))
        val s = bench.connect(goggles)
        val refused = assertRaises<SessionRefused> { bench.start(s, goggles) }
        assertTrue(refused.message!!, "d6" in refused.message!!)
        val sent = goggles.sent.size
        assertRaises<SessionRefused> { s.step() }
        assertRaises<SessionRefused> { bench.connect(goggles) }
        assertEquals(sent, goggles.sent.size)
    }

    // --- Silence after the identity ---

    @Test
    fun test_simulator_mode_is_asked_three_times_and_then_the_connection_is_over() {
        val bench = Bench()
        val goggles = FakeGoggles(simulator = null)
        val s = bench.connect(goggles)
        assertRaises<SessionLost> { bench.start(s, goggles) }
        val asked = goggles.sent.filter { "simulator mode" == templateOf(parsePackets(LogicLink.unwrap(it)!!).single(), Route.PHONE) }
        assertEquals(3, asked.size)
        assertTrue(asked.all { it.contentEquals(asked[0]) }) // the same request, not a new one
        assertEquals(TransportSession.State.ENDED, s.state)
        assertTrue(bench.ready(FakeGoggles()).sendPicture(keyframe(100))) // no refusal: the person may connect again
    }

    @Test
    fun test_a_start_takes_four_seconds_at_most() {
        val bench = Bench()
        val goggles = FakeGoggles(heartbeats = false)
        val s = bench.connect(goggles)
        val began = bench.now
        assertRaises<SessionLost> { bench.start(s, goggles) }
        assertTrue("${bench.now - began}", bench.now - began in 3.9..4.3)
        assertEquals(setOf("identity", "heartbeat"), goggles.names().toSet()) // no step past the one without an answer
    }

    @Test
    fun test_a_heartbeat_every_half_second_and_three_without_an_answer_end_it() {
        val bench = Bench()
        val goggles = FakeGoggles()
        val s = bench.ready(goggles)
        goggles.sent.clear()
        repeat(100) {
            bench.now += 0.1
            s.step(goggles.read())
        }
        assertTrue("${goggles.sent.size}", goggles.sent.size in 16..20) // ten seconds
        goggles.heartbeats = false
        goggles.read()
        goggles.sent.clear()
        assertRaises<SessionLost> {
            repeat(100) {
                bench.now += 0.1
                s.step(goggles.read())
            }
        }
        assertTrue("${goggles.sent.size}", goggles.sent.size <= 4)
        assertRaises<SessionLost> { s.sendPicture(keyframe(1000)) }
    }

    // --- One session, one cable ---

    @Test
    fun test_a_pulled_cable_ends_the_session_and_the_next_one_asks_again() {
        val bench = Bench()
        val goggles = FakeGoggles()
        var pulled = false
        val s = bench.connect(goggles) { if (pulled) throw IOException("ENODEV") else goggles.take(it) }
        bench.start(s, goggles)
        assertTrue(s.sendPicture(keyframe(1000)))
        pulled = true
        assertTrue(assertRaises<SessionLost> { s.sendPicture(keyframe(1000)) }.cause is IOException)
        pulled = false
        goggles.sent.clear()
        assertRaises<SessionLost> { s.sendPicture(keyframe(1000)) } // the old session never speaks to what comes next
        assertRaises<SessionLost> { s.step() }
        assertTrue(goggles.sent.isEmpty())
        val next = FakeGoggles(says = null) // what is plugged in now has not said who it is
        val s2 = bench.connect(next)
        repeat(10) {
            assertRaises<ForbiddenPacket> { s2.sendPicture(keyframe(1000)) }
            s2.step(next.read())
        }
        assertEquals(listOf("identity"), next.names())
    }

    /** A failed write of the identity request counts as a try: it may have gone out (transport_factory). */
    @Test
    fun test_a_failed_identity_request_counts() {
        val bench = Bench()
        repeat(2) { assertRaises<SessionLost> { bench.connect(FakeGoggles()) { throw IOException("ENODEV") }.step() } }
        assertRaises<IdentityRefused> { bench.connect(FakeGoggles()) { throw IOException("ENODEV") }.step() }
        assertRaises<IdentityRefused> { bench.connect(FakeGoggles()) }
    }

    @Test
    fun test_a_new_connection_and_a_close_end_the_session_before_it() {
        val bench = Bench()
        val goggles = FakeGoggles()
        val old = bench.ready(goggles)
        goggles.sent.clear()
        val s = bench.ready(FakeGoggles())
        assertRaises<SessionLost> { old.sendPicture(keyframe(1000)) }
        assertRaises<SessionLost> { old.step() }
        assertTrue(goggles.sent.isEmpty())
        s.close()
        assertRaises<SessionLost> { s.sendPicture(keyframe(1000)) }
    }

    /** A heartbeat timer and an encoder in two threads: one packet at a time, no sequence twice, no check overtaken. */
    @Test
    fun test_two_threads_never_send_at_once() {
        val goggles = FakeGoggles()
        val inside = AtomicInteger()
        val together = AtomicInteger()
        val now = AtomicInteger()
        val run = TransportRun(clock = { now.incrementAndGet() / 1000.0 }, wallClockMs = { 1L })
        val controls = Collections.synchronizedList(ArrayList<Int>())
        val videos = Collections.synchronizedList(ArrayList<Int>())
        val s = run.connect("DJI", "com.dji.logiclink") { wire ->
            if (inside.incrementAndGet() > 1) together.incrementAndGet()
            goggles.take(wire)
            val p = parsePackets(LogicLink.unwrap(wire)!!).single()
            (if (p.v2) videos else controls).add(p.seq)
            Thread.yield()
            inside.decrementAndGet()
        }
        while (s.step(goggles.read()) != TransportSession.State.READY) Unit
        controls.clear()
        val broken = Collections.synchronizedList(ArrayList<Throwable>())
        val timer = { repeat(3000) { s.step(synchronized(run.lock) { goggles.read() }) } }
        val encoder = { repeat(1000) { s.sendPicture(keyframe(200)) } }
        val threads = listOf(timer, timer, encoder, encoder).map { work ->
            Thread { try { work() } catch (e: Throwable) { broken.add(e) } }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(emptyList<Throwable>(), broken)
        assertEquals(0, together.get())
        assertTrue(controls.size > 3)
        assertEquals(controls.size, controls.toSet().size)
        assertEquals((0 until 2000).toList(), videos)
    }

    /** A session closed while its question is open is a try like any other: connect, ask, close cannot go on for ever. */
    @Test
    fun test_closing_an_unanswered_question_is_counted() {
        val bench = Bench()
        val goggles = FakeGoggles(says = null)
        var refused = 0
        repeat(1000) {
            try {
                val s = bench.connect(goggles)
                s.step()
                s.close()
                s.close() // and only once per connection
            } catch (e: IdentityRefused) {
                refused++
            }
        }
        assertEquals(3, goggles.sent.size)
        assertEquals(997, refused)
        assertRaises<IdentityRefused> { bench.connect(goggles) }
    }

    /** A request that got no answer is sent again after half a second, not sooner, however often step is called. */
    @Test
    fun test_an_unanswered_request_is_repeated_every_half_second() {
        val bench = Bench()
        val goggles = FakeGoggles(simulator = null)
        val asked = ArrayList<Double>()
        val s = bench.connect(goggles) { wire ->
            goggles.take(wire)
            if (goggles.names().last() == "simulator mode") asked.add(bench.now)
        }
        assertRaises<SessionLost> {
            repeat(500) {
                s.step(goggles.read())
                bench.now += 0.01
            }
        }
        assertEquals(3, asked.size)
        for ((before, after) in asked.zipWithNext()) assertTrue("${after - before} s", after - before >= 0.499)
    }

    /** An Error of the USB layer is not an Exception, and still nobody knows how much went out: the session is over. */
    @Test
    fun test_an_error_of_the_usb_layer_ends_the_session() {
        val bench = Bench()
        val goggles = FakeGoggles()
        var broken = false
        val s = bench.start(bench.connect(goggles) { if (broken) throw NoClassDefFoundError("usb") else goggles.take(it) }, goggles)
        broken = true
        assertRaises<NoClassDefFoundError> { s.sendPicture(keyframe(1000)) }
        broken = false
        val sent = goggles.sent.size
        assertEquals(TransportSession.State.ENDED, s.state)
        assertRaises<SessionLost> { s.sendPicture(keyframe(1000)) }
        assertRaises<SessionLost> { s.step() }
        assertEquals(sent, goggles.sent.size)
    }

    /** An Error of the USB layer at the question itself: that try is counted like any other. */
    @Test
    fun test_an_error_at_the_question_is_counted() {
        val bench = Bench()
        val goggles = FakeGoggles(says = null)
        var sent = 0
        repeat(1000) {
            try {
                bench.connect(goggles) { sent++; throw NoClassDefFoundError("usb") }.step()
            } catch (e: NoClassDefFoundError) {
            } catch (e: IdentityRefused) {
            }
        }
        assertEquals(3, sent)
        assertRaises<IdentityRefused> { bench.connect(goggles) }
    }

    // --- The frame cap and the look at the encoder's output (the guard's rules, on the phone route) ---

    @Test
    fun test_frame_cap_drops_an_oversized_frame_and_the_next_keyframe_resyncs() {
        val bench = Bench()
        val goggles = FakeGoggles()
        val s = bench.ready(goggles)
        goggles.sent.clear()
        assertFalse(s.sendPicture(keyframe(56_001))) // over the 56 000 cap: dropped whole, nothing goes out
        assertFalse(s.sendPicture(keyframe(130_000))) // three V2 packets, none of them goes out
        assertEquals(0, goggles.sent.size)
        assertTrue(s.sendPicture(keyframe(1000))) // a keyframe after the drop: sent (resync satisfied)
        assertTrue(s.sendPicture(keyframe(56_000)))
        assertEquals(listOf("video", "video"), goggles.names())
        assertEquals(56_069, goggles.sent.last().size)
    }

    @Test
    fun test_three_oversized_frames_end_the_run() {
        val bench = Bench()
        val goggles = FakeGoggles()
        val s = bench.ready(goggles)
        repeat(2) { assertFalse(s.sendPicture(keyframe(60_000))) }
        assertRaises<FrameTooLarge> { s.sendPicture(keyframe(60_000)) }
        val sent = goggles.sent.size
        assertRaises<FrameTooLarge> { s.step() }
        assertRaises<FrameTooLarge> { bench.connect(goggles) }
        assertEquals(sent, goggles.sent.size)
    }

    /** Two pictures in the same millisecond get two stamps, and the low 32 bits are sign-extended. */
    @Test
    fun test_the_time_stamp_is_never_the_same_twice() {
        val bench = Bench()
        val goggles = FakeGoggles()
        val s = bench.ready(goggles)
        goggles.sent.clear()
        repeat(3) { s.sendPicture(keyframe(100)) }
        bench.wall += 40
        s.sendPicture(keyframe(100))
        val stamps = goggles.sent.map { it.copyOfRange(8 + 27 + 8, 8 + 27 + 16).joinToString("") { b -> "%02x".format(b) } }
        assertEquals(listOf("7b94bbb2ffffffff", "7c94bbb2ffffffff", "7d94bbb2ffffffff", "a394bbb2ffffffff"), stamps)
    }

    @Test
    fun test_encoder_check_refuses_what_does_not_start_as_h264() {
        assertFalse(EncoderCheck.startsWithNal(ByteArray(0)))
        assertFalse(EncoderCheck.startsWithNal(byteArrayOf(1, 2, 3))) // no start code
        assertFalse(EncoderCheck.startsWithNal(byteArrayOf(0, 0, 1))) // nothing after it
        assertFalse(EncoderCheck.startsWithNal(byteArrayOf(0, 0, 1, 0x85.toByte()))) // forbidden bit set
        for (type in 0..31) {
            val defined = type in 1..16 || type in 19..21
            assertEquals("type $type", defined, EncoderCheck.startsWithNal(byteArrayOf(0, 0, 0, 1, type.toByte())))
        }
        val bench = Bench()
        val goggles = FakeGoggles()
        val s = bench.ready(goggles)
        goggles.sent.clear()
        assertRaises<ForbiddenPacket> { s.sendPicture(byteArrayOf(1, 2, 3)) }
        assertEquals(0, goggles.sent.size)
        assertTrue(s.sendPicture(keyframe(1000))) // the session goes on
    }
}
