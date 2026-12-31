/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The Integra / Goggles 2 AOA session (#12): it answers DJI's accessory request and sends only through
 * the guard. The phone route's sender is type 2 / ID 0 (the PC route's is type 10 / ID 1, HOST_ADDR), so
 * the V1 control packets are built with makePkt(sender = APP) rather than buildPacket; the guard does not
 * pin the sender byte, it checks the parsed fields. The video is the DUML V2 packetizer, and every packet
 * — control or video — passes Guard.checkOutgoing (the allowlist and the stage / identity gate) and
 * FrameGuard.write (the 56 000-byte frame cap with drop, keyframe resync and the stop rules) before the
 * LogicLink wrapper goes to the USB layer. The clock and the send sink are injected so the JVM tests run
 * on any computer with no goggles (docs/design/integra-aoa.md). Written from the protocol description and
 * YMirror's goggles/Session.kt + protocol/Control.kt (GPL-3.0, the reference), not copied code.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets.
 */
package org.shramko.goggleslink.transport

import org.shramko.goggleslink.guard.FLAGS_CONTROL
import org.shramko.goggleslink.guard.GOGGLES_0
import org.shramko.goggleslink.guard.GOGGLES_1
import org.shramko.goggleslink.guard.FrameGuard
import org.shramko.goggleslink.guard.Guard
import org.shramko.goggleslink.guard.makePkt

/**
 * The AOA session of the phone route. [send] receives the LogicLink-wrapped bytes the USB accessory
 * endpoint carries; [clock] is the millisecond stamp source (injected so the tests do not sleep);
 * [consent] is the contract-C1 Goggles 2 risk-screen consent the app passes after its own risk screen.
 */
class TransportSession(
    private val guard: Guard,
    private val frameGuard: FrameGuard,
    private val send: (ByteArray) -> Unit,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val consent: Boolean = false,
) {
    companion object {
        /** The phone app's address on the bus: the mobile sender is type 2 / ID 0 (MOBILE_PROTOCOL.md). */
        const val APP = 0x02

        /** YMirror's Control numbers the V1 control packets from 0x0200; the V2 video has its own counter. */
        private const val CONTROL_SEQ_START = 0x0200
    }

    private var controlSeq = CONTROL_SEQ_START
    private var videoSeq = 0
    private var lastStamp: Int? = null

    /**
     * Stage 1 — the one packet a new open may send before the goggles have named themselves: the identity
     * request (00/ff). The reply opens stage 2 through [noteIdentityReply].
     */
    fun identityRequest() {
        emit(makePkt(GOGGLES_1, 0x00, 0xFF, byteArrayOf(0x00), FLAGS_CONTROL, controlSeq++, sender = APP),
            LogicLink.COMMAND_PORT)
    }

    /**
     * The goggles answered the identity request. Delegates to the guard's identity gate: an exact Integra
     * (ZV901) opens stage 2; Goggles 2 (ZV900) only with [consent]; a Goggles 3 (ZV902) or any other
     * answer ends the session (the guard raises, nothing more is sent).
     */
    fun noteIdentityReply(replyText: String?) {
        guard.noteIdentityReply(replyText, consent)
    }

    /** Stage 2 — a heartbeat (00/00): how the goggles know the session is still here. */
    fun heartbeat() {
        emit(makePkt(GOGGLES_0, 0x00, 0x00, byteArrayOf(0x00, 0x00, 0x20, 0x00, 0x00, 0x00),
            FLAGS_CONTROL, controlSeq++, sender = APP), LogicLink.COMMAND_PORT)
    }

    /** Stage 2 — simulator mode (0b/1a): asks the goggles to show our video. */
    fun simulatorMode() {
        emit(makePkt(GOGGLES_0, 0x0B, 0x1A, byteArrayOf(0x01, 0x01, 0x00, 0x00),
            FLAGS_CONTROL, controlSeq++, sender = APP), LogicLink.COMMAND_PORT)
    }

    /**
     * One encoded picture. The encoder-output gate runs first (a frame that is not a well-formed H.264
     * access unit is refused, never packetized); the V2 video packets then each pass the guard's allowlist
     * and the frame guard's cap. A frame the guard drops sends nothing; a frame that stops the stream
     * raises once and nothing more is sent.
     */
    fun sendPicture(frame: ByteArray) {
        require(EncoderCheck.isWellFormedAccessUnit(frame)) {
            "the encoder output is not a well-formed H.264 access unit; it is not sent"
        }
        val elapsed = clock().toInt()
        val stamp = lastStamp?.let { maxOf(elapsed, it + 1) } ?: elapsed // never the same stamp twice
        lastStamp = stamp
        for (inner in DumlV2Video.packets(frame, videoSeq, stamp)) {
            videoSeq++
            emit(inner, LogicLink.VIDEO_PORT)
        }
    }

    /**
     * One inner DUML packet through the guard and the frame guard, LogicLink-wrapped on [port] and handed
     * to the USB layer. [Guard.checkOutgoing] refuses anything outside the current stage's templates;
     * [FrameGuard.write] returns the bytes that may go out (empty when the frame in progress is dropped).
     */
    private fun emit(inner: ByteArray, port: Int) {
        guard.checkOutgoing(inner)
        val kept = frameGuard.write(inner)
        if (kept.isNotEmpty()) send(LogicLink.wrap(port, kept))
    }
}