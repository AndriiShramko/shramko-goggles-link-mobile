/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The send gate, ported from the main project's send rules and tinkerglass check:
 *   - orchestrator/duml.py and goggles_usb.py (Shramko Goggles Link): "A node not known as zv902 gets
 *     only the identity request 00/ff" (device-safety rule 2), then the handshake in its order, and the
 *     one WMS 0x07/0x64 enable packet only after a </dji> answer that names a Goggles 3; duml.py was
 *     ported from grom-labs/toolya core/src/lib.rs + contract.rs (AGPL-3.0). The full credit chain is
 *     in the repository NOTICE.
 *   - orchestrator/tinkerglass_guard.py is the tinkerglass USB-mode check: goggles with bcdDevice
 *     0x0540, 0x0541 or 0x0542 run tinkerglass, and our receiver must never act on them.
 *   - orchestrator/hand_over.py says_goggles3 is the rule by which an answer names a Goggles 3.
 *
 * Where it is stricter than the PC program, on purpose: goggles that call themselves "Goggles3-..." on USB get
 * the handshake at once from the PC program, from the phone only after they have answered the identity
 * request; and that answer has to be a whole, valid reply to this very request.
 *
 * This is the one gate every DUML packet passes before the USB layer (g3-usb-handshake) sends it.
 * Pure logic: no UsbManager, no sockets - the USB code passes the device descriptor's bcdDevice in
 * and the bytes it read back, and the gate says whether a packet may go out.
 */
package org.shramko.goggleslink.duml

/** The gate's verdict on one candidate packet. */
sealed class Verdict {
    /** The packet may be sent as-is, once. */
    class Send internal constructor(packet: ByteArray) : Verdict() {
        private val bytes = packet.copyOf()

        /** The packet the gate looked at. A copy: nobody can change it after the verdict. */
        val packet: ByteArray get() = bytes.copyOf()
    }

    /** The packet must not be sent; [reason] is the error the caller logs. Nothing goes out. */
    class Refuse(val reason: String) : Verdict()
}

/**
 * The single gate every DUML packet of one connection passes before it is sent to the goggles.
 *
 * @param bcdDevice the goggles' USB device-descriptor bcdDevice, read by the USB layer (never a guess: a device
 *   whose descriptor cannot be read gets no gate). 0x0540 to 0x0542 mean the goggles run tinkerglass' USB mode, and
 *   the gate then refuses before the first packet: our receiver and tinkerglass must not act on the same goggles.
 */
class DumlGate(val bcdDevice: Int) {
    /** True when the goggles run tinkerglass' USB mode. */
    val tinkerglassMode: Boolean = bcdDevice in TINKERGLASS_MODE_BCDS

    private var zv902Identified = false
    private var nextHandshake = 0 // the place in the plan of the handshake packet that may come next
    private var enableAllowed = false

    /** True while the last identity reply names the device as zv902 (DJI Goggles 3). */
    val identifiedAsZv902: Boolean @Synchronized get() = zv902Identified

    /**
     * The bytes read after the identity request. Returns the model code they name (`"zv901"`), or null when they hold
     * no valid reply to it or a reply that names no known model. Only "E3T ZV902" opens the handshake; everything
     * else, also a later reply, closes the gate again: what was said before proves nothing about now.
     */
    @Synchronized
    fun noteIdentityReply(read: ByteArray): String? {
        val text = Duml.identityReply(read)
        zv902Identified = text != null && Duml.namesGoggles3(text)
        nextHandshake = 0
        enableAllowed = false
        val code = Duml.codeOf(text)
        return if (code == "zv902" && !zv902Identified) null else code
    }

    /**
     * The bytes read during the handshake. The `</dji>` answer that names a Goggles 3 allows the enable packet once;
     * one that names another device closes the gate. Returns whether the enable packet may go out now.
     */
    @Synchronized
    fun noteHandshakeReply(read: ByteArray): Boolean {
        if (!zv902Identified || nextHandshake == 0 || !Duml.answersHandshake(read)) return false
        enableAllowed = Duml.handshakeModel(read) == "zv902"
        if (!enableAllowed) zv902Identified = false
        return enableAllowed
    }

    /**
     * The one gate every packet passes. [candidate] is a framed DUML packet the USB layer is about to
     * send. Returns [Verdict.Send] when it may go out, or [Verdict.Refuse] - carrying the error the
     * caller logs - when nothing may be sent: goggles that run tinkerglass; before a zv902 reply anything
     * but the bytes of the identity request; after it anything but the next packet of the handshake (or
     * its first, to start over) and, once per `</dji>` answer, the 0x07/0x64 enable.
     */
    @Synchronized
    fun decide(candidate: ByteArray): Verdict {
        val packet = candidate.copyOf()
        if (tinkerglassMode) return Verdict.Refuse(tinkerglassText(bcdDevice))
        val kind = Duml.pktKind(packet)
            ?: return Verdict.Refuse(
                "packet does not parse (%d bytes, a DUML packet needs at least 11): nothing is sent"
                    .format(packet.size),
            )
        val what = "cmd_set %02X cmd_id %02X, %d bytes".format(kind.first, kind.second, packet.size)
        if (!zv902Identified) {
            if (packet.contentEquals(Duml.identityPkt())) return Verdict.Send(packet)
            return Verdict.Refuse("before a zv902 reply only the identity request 00/ff is allowed, got $what: nothing is sent")
        }
        val plan = Duml.enablePlan()
        if (packet.contentEquals(plan.enable)) {
            if (!enableAllowed) return Verdict.Refuse("the enable packet waits for a </dji> answer of Goggles 3: nothing is sent")
            enableAllowed = false
            nextHandshake = 0 // the next </dji> answer has to follow a new handshake
            return Verdict.Send(packet)
        }
        val place = plan.handshake.indexOfFirst { it.contentEquals(packet) }
        if (place == 0 || (place > 0 && place == nextHandshake)) {
            nextHandshake = place + 1
            enableAllowed = false
            return Verdict.Send(packet)
        }
        return Verdict.Refuse(
            "after identification only the handshake in its order and the one enable packet are allowed, got $what: nothing is sent",
        )
    }

    companion object {
        /** tinkerglass' USB-mode bcdDevice values (tinkerglass_guard.py MODE_BCDS): one per release so far. */
        val TINKERGLASS_MODE_BCDS: IntRange = 0x0540..0x0542

        /** What the person is told when the goggles run tinkerglass. */
        fun tinkerglassText(bcdDevice: Int): String =
            "the goggles run tinkerglass (bcdDevice %04X): our receiver and tinkerglass must not act on the same goggles, so nothing is sent"
                .format(bcdDevice)
    }
}
