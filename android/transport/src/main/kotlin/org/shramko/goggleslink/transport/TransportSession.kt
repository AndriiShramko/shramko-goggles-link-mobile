/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The Integra / Goggles 2 AOA session (#12): it answers DJI's accessory request and sends only through
 * the guard. The rules of a run are those of the main project's orchestrator/bridge_goggles2.py
 * (transport_factory, probe_identity: AGPL-3.0-or-later): every connection starts in stage 1 with a guard of
 * its own and asks for the identity once; three connections without a valid answer end the run, and so does
 * any refusal. After the identity the order is the one the PC program has on the wire (heartbeat, identity
 * again, simulator mode, each after the answer to the one before) and the times are its times; only then a
 * picture may go out. Written from that behaviour, from the protocol description and with YMirror's
 * goggles/Session.kt + protocol/Control.kt (GPL-3.0) as a reference, not copied code.
 *
 * Every packet, control or video, passes FrameGuard.write (the allowlist of the current stage, then the
 * 56 000-byte frame cap) before the LogicLink wrapper goes to the USB layer. The clocks and the send sink are
 * injected so the JVM tests run on any computer with no goggles (docs/design/integra-aoa.md).
 *
 * Where the phone differs from the PC program: the sender address, V2 video and the LogicLink wrapper (Guard.kt,
 * DumlV2Video.kt), and a d6 to simulator mode ends the run at once. The PC program waits and tries again
 * when a picture was on before; nobody has seen that answer on this route, so the person starts again.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets.
 */
package org.shramko.goggleslink.transport

import org.shramko.goggleslink.guard.DeviceRefused
import org.shramko.goggleslink.guard.ForbiddenPacket
import org.shramko.goggleslink.guard.FrameGuard
import org.shramko.goggleslink.guard.FrameTooLarge
import org.shramko.goggleslink.guard.Guard
import org.shramko.goggleslink.guard.GuardError
import org.shramko.goggleslink.guard.IdentityRefused
import org.shramko.goggleslink.guard.Packet
import org.shramko.goggleslink.guard.RESPONSE_BIT
import org.shramko.goggleslink.guard.Refused
import org.shramko.goggleslink.guard.Route
import org.shramko.goggleslink.guard.SessionLost
import org.shramko.goggleslink.guard.SessionRefused
import org.shramko.goggleslink.guard.buildPacket
import org.shramko.goggleslink.guard.isDjiAccessory
import org.shramko.goggleslink.guard.parsePackets

/** The identity probe (bridge_goggles2.py PROBE_ATTEMPTS, PROBE_WINDOW_S, PROBE_SEQ). */
private const val PROBE_ATTEMPTS = 3
private const val PROBE_WINDOW_S = 1.5
private const val PROBE_SEQ = 0x2700

/** After the identity: a heartbeat every half second, how long an answer may take, how often one is asked for. */
private const val HEARTBEAT_S = 0.5
private const val ANSWER_S = 0.5
private const val HANDSHAKE_S = 4.0
private const val TRIES = 3

/** YMirror's Control numbers the V1 control packets from 0x0200; the V2 video has its own counter. */
private const val CONTROL_SEQ_START = 0x0200

/**
 * One run, from the person's Start to its end, over as many connections as the cable needs. It is the only way to a
 * [TransportSession], and it keeps what has to outlive a connection: a refusal, and the count of connections on which
 * the goggles did not name themselves. The person's next Start is a new run.
 *
 * [consent]: contract C1, the app's own risk screen for Goggles 2 was confirmed; never true by default. [clock]:
 * monotonic seconds. [wallClockMs]: the picture time stamps. [onEvent]: the frame guard's events.
 */
class TransportRun(
    private val consent: Boolean = false,
    internal val clock: () -> Double = { System.nanoTime() / 1_000_000_000.0 },
    internal val wallClockMs: () -> Long = { System.currentTimeMillis() },
    internal val onEvent: (String, Map<String, Int>) -> Unit = { _, _ -> },
) {
    /** One lock for the run and all its sessions: whatever is checked goes out before the next check begins. */
    internal val lock = Any()
    private var refused: GuardError? = null
    private var unanswered = 0
    private var current: TransportSession? = null

    /** A new sequence for every probe, so that a late answer to the one before is not taken for this one's. */
    internal val probeSeq: Int get() = PROBE_SEQ + unanswered

    /**
     * A new connection of the accessory that calls itself [manufacturer] / [model]; the session before it is over.
     * [send] gets whole LogicLink packets for the accessory's endpoint; it has to throw when not all of one went out.
     * Raises [DeviceRefused] for any other accessory, and the first refusal of the run at every later call.
     */
    fun connect(manufacturer: String, model: String, send: (ByteArray) -> Unit): TransportSession =
        synchronized(lock) {
            current?.close()
            refused?.let { throw it }
            if (!isDjiAccessory(manufacturer, model)) {
                throw refuse(DeviceRefused("this USB accessory is not DJI's Virtual Flight: nothing is sent to it"))
            }
            TransportSession(this, Guard(Route.PHONE, consent), send).also { current = it }
        }

    /** The run ends with [why]; the first refusal stays. */
    internal fun refuse(why: GuardError): GuardError {
        if (refused == null) refused = why
        return why
    }

    /** A connection ended without a valid identity: the next one may ask again, the third one was the last. */
    internal fun noIdentity(): GuardError {
        unanswered++
        if (unanswered < PROBE_ATTEMPTS) {
            return SessionLost("no valid identity reply (try $unanswered of $PROBE_ATTEMPTS); connect again")
        }
        return refuse(
            IdentityRefused("the goggles did not answer the identity request ($unanswered tries); nothing else was sent to them"),
        )
    }
}

/**
 * One cable connection. The app calls [step] with the bytes of every read, also when a read brought nothing (at least
 * twice a second), and [sendPicture] once [state] is READY; there is no other way to make it send. After any end
 * (a refusal, a failed write, silence, [close]) every call raises the same error and nothing goes out any more.
 */
class TransportSession internal constructor(
    private val run: TransportRun,
    private val guard: Guard,
    private val send: (ByteArray) -> Unit,
) {
    enum class State { NEW, ASKED, HEARTBEAT, IDENTITY, SIMULATOR, READY, ENDED }

    /** A control packet that waits for its answer. */
    private class Request(val name: String, val bytes: ByteArray, val packet: Packet, var at: Double, var tries: Int = 1)

    private val frameGuard = FrameGuard(guard, run.clock, run.onEvent)
    private val requests = LinkedHashMap<Int, Request>()
    private var ended: GuardError? = null
    private var askedAt = 0.0
    private var startedAt = 0.0
    private var nextHeartbeat = 0.0
    private var silentHeartbeats: Int? = null // null until the goggles have answered one
    private var controlSeq = CONTROL_SEQ_START
    private var videoSeq = 0
    private var lastStamp: Int? = null

    /** READY once the goggles have accepted simulator mode: from then on pictures may go out. */
    @Volatile
    var state = State.NEW
        private set

    /** Take in what was read, send what is due (the identity request at the first call), and say where it stands. */
    fun step(received: ByteArray = ByteArray(0)): State = synchronized(run.lock) {
        ended?.let { throw it }
        val now = run.clock()
        val answers = ending { guard.received(received) }
        when (state) {
            State.NEW -> ask(now)
            State.ASKED -> named(now)
            else -> {
                for (p in answers) answered(p, now)
                due(now)
            }
        }
        state
    }

    /**
     * One encoded picture; true when it went out, false when the frame guard dropped it (over the cap, or waiting for
     * a keyframe after such a drop). [ForbiddenPacket] before the goggles accepted simulator mode, and for bytes that
     * do not start as H.264; [FrameTooLarge] when the frame guard stops the stream, which ends the run.
     */
    fun sendPicture(frame: ByteArray): Boolean = synchronized(run.lock) {
        ended?.let { throw it }
        if (state != State.READY) {
            throw ForbiddenPacket("no picture before the goggles have accepted simulator mode (now: $state)")
        }
        if (!EncoderCheck.startsWithNal(frame)) {
            throw ForbiddenPacket("the encoder output does not start with an H.264 NAL unit; it is not sent")
        }
        val elapsed = run.wallClockMs().toInt()
        val stamp = lastStamp?.let { maxOf(elapsed, it + 1) } ?: elapsed // never the same stamp twice
        lastStamp = stamp
        var whole = true
        for (inner in DumlV2Video.packets(frame, videoSeq, stamp)) {
            videoSeq++
            whole = emit(inner, LogicLink.VIDEO_PORT) && whole
        }
        whole
    }

    /** The end of this connection from our side. Nothing is sent for it, as on the PC. */
    fun close(): Unit = synchronized(run.lock) {
        if (state == State.ASKED) run.noIdentity() // the question is still open: counted
        if (ended == null) over(SessionLost("this connection was closed"))
    }

    /** The first packet of a connection: the identity request, once. */
    private fun ask(now: Double) {
        state = State.ASKED
        askedAt = now
        try {
            emit(buildPacket("identity", run.probeSeq, Route.PHONE), LogicLink.COMMAND_PORT)
        } catch (lost: SessionLost) {
            val count = run.noIdentity() // it may have gone out: counted
            throw if (count is Refused) over(count) else lost
        } catch (e: Error) {
            run.noIdentity() // not only an Exception: this one may have gone out too
            throw e
        }
    }

    private fun named(now: Double) {
        if (guard.stage == 2) {
            state = State.HEARTBEAT
            startedAt = now
            nextHeartbeat = now
            due(now)
        } else if (now - askedAt >= PROBE_WINDOW_S) {
            throw over(run.noIdentity())
        }
    }

    /** One packet from the goggles: only the answer to a request of ours, from the one we asked, counts. */
    private fun answered(reply: Packet, now: Double) {
        val request = requests[reply.seq] ?: return
        if (reply.flags and RESPONSE_BIT == 0 || reply.cmd != request.packet.cmd ||
            reply.sender != request.packet.receiver || reply.receiver != request.packet.sender
        ) {
            return
        }
        requests.remove(reply.seq)
        if (reply.payload.isEmpty() || reply.payload[0] != 0.toByte()) {
            val answer = reply.payload.take(4).joinToString("") { "%02x".format(it) }
            throw over(run.refuse(SessionRefused("the goggles refused ${request.name} (answer $answer): nothing more is sent")))
        }
        if (request.name == "heartbeat") silentHeartbeats = 0
        when {
            state == State.HEARTBEAT && request.name == "heartbeat" -> next(State.IDENTITY, "identity", now)
            // another model has already ended the session in guard.received
            state == State.IDENTITY && request.name == "identity" -> next(State.SIMULATOR, "simulator mode", now)
            state == State.SIMULATOR && request.name == "simulator mode" -> state = State.READY
        }
    }

    private fun next(then: State, name: String, now: Double) {
        state = then
        request(name, now)
    }

    /** What the clock asks for: a request again, a heartbeat, or the end when the goggles no longer answer. */
    private fun due(now: Double) {
        if (state != State.READY && now - startedAt >= HANDSHAKE_S) {
            throw over(SessionLost("the goggles did not finish the start within $HANDSHAKE_S s: is More > DJI Virtual Flight open?"))
        }
        for ((seq, r) in requests.toList()) {
            if (now - r.at < ANSWER_S) continue
            if (r.name == "heartbeat") {
                requests.remove(seq) // the next one takes its place
                val silent = silentHeartbeats?.plus(1)
                silentHeartbeats = silent
                if (silent == TRIES) throw over(SessionLost("$TRIES heartbeats in a row got no answer"))
            } else if (r.tries == TRIES) {
                throw over(SessionLost("no answer to ${r.name} after $TRIES tries: is More > DJI Virtual Flight open?"))
            } else {
                r.tries++
                r.at = now
                emit(r.bytes, LogicLink.COMMAND_PORT)
            }
        }
        if (now >= nextHeartbeat) {
            nextHeartbeat = now + HEARTBEAT_S
            request("heartbeat", now)
        }
    }

    private fun request(name: String, now: Double) {
        while (controlSeq in requests) controlSeq = (controlSeq + 1) and 0xFFFF
        val bytes = buildPacket(name, controlSeq, Route.PHONE)
        requests[controlSeq] = Request(name, bytes, parsePackets(bytes).single(), now)
        controlSeq = (controlSeq + 1) and 0xFFFF
        emit(bytes, LogicLink.COMMAND_PORT)
    }

    /**
     * One inner DUML packet through the guard and the frame guard, LogicLink-wrapped on [port] and handed to the USB
     * layer; false when the frame guard dropped it. A write that failed ends the connection: nobody knows how much of
     * it went out, and what is plugged in next is asked for its identity again.
     */
    private fun emit(inner: ByteArray, port: Int): Boolean {
        val kept = ending { frameGuard.write(inner) }
        if (kept.isEmpty()) return false
        var out = false
        try {
            send(LogicLink.wrap(port, kept))
            out = true
        } catch (e: Exception) {
            throw over(SessionLost("the connection was lost (${e.message ?: e.javaClass.simpleName})")).also { it.initCause(e) }
        } finally {
            if (!out && ended == null) over(SessionLost("the connection was lost"))
        }
        return true
    }

    /** Runs a check of the guard; a refusal, or a stop of the frame guard, ends this session and the run. */
    private fun <T> ending(check: () -> T): T =
        try {
            check()
        } catch (e: Refused) {
            throw over(run.refuse(e))
        } catch (e: FrameTooLarge) {
            throw over(run.refuse(e))
        }

    private fun over(why: GuardError): GuardError {
        ended = why
        state = State.ENDED
        requests.clear()
        return why
    }
}
