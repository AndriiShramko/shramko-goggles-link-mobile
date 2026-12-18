/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The send gate, ported from the main project's send rules and tinkglass check:
 *   - orchestrator/duml.py (Shramko Goggles Link) states device-safety rule 2: "A node not known
 *     as zv902 gets only the identity request 00/ff", and the enable is the single WMS 0x07/0x64
 *     packet; that duml.py was ported from grom-labs/toolya core/src/lib.rs + contract.rs
 *     (AGPL-3.0). The full credit chain is in the repository NOTICE.
 *   - orchestrator/tinkerglass_guard.py (Shramko Goggles Link) is the tinkglass USB-mode check:
 *     goggles with bcdDevice 0x0540 run tinkglass, and our receiver must never act on them.
 *
 * This is the one gate every DUML packet passes before the USB layer (g3-usb-handshake) sends it.
 * Pure logic: no UsbManager, no sockets - the USB code passes the device descriptor's bcdDevice in
 * and the parsed identity reply back, and the gate says whether a packet may go out.
 */
package org.shramko.goggleslink.duml

/** The gate's verdict on one candidate packet. */
sealed class Verdict {
    /** The packet may be sent as-is. */
    class Send(val packet: ByteArray) : Verdict()

    /** The packet must not be sent; [reason] is the error the caller logs. Nothing goes out. */
    class Refuse(val reason: String) : Verdict()
}

/**
 * The single gate every DUML packet passes before it is sent to the goggles.
 *
 * @param bcdDevice the goggles' USB device-descriptor bcdDevice, passed in by the USB layer. The
 *   value 0x0540 means the goggles run tinkglass' USB mode, and the gate then refuses before the
 *   first packet (tinkerglass_guard.py): our receiver and tinkglass must not act on the same goggles.
 */
class DumlGate(val bcdDevice: Int) {
    /** True when the goggles run tinkglass' USB mode (bcdDevice 0x0540). */
    val tinkglassMode: Boolean = bcdDevice == TINKGLASS_MODE_BCD

    private var zv902Identified = false

    /** True once an identity reply has named the device as zv902 (DJI Goggles 3). */
    val identifiedAsZv902: Boolean get() = zv902Identified

    /**
     * Record the model code parsed from an identity reply ([Duml.parseIdentity]). Only a zv902 reply
     * opens the handshake + enable path; any other code (or none) leaves the gate at identity-only.
     */
    fun noteIdentityReply(modelCode: String?) {
        if (modelCode == "zv902") zv902Identified = true
    }

    /**
     * The one gate every packet passes. [candidate] is a framed DUML packet the USB layer is about to
     * send. Returns [Verdict.Send] when it may go out, or [Verdict.Refuse] - carrying the error the
     * caller logs - when nothing may be sent: a tinkglass device, a packet that does not parse, or
     * anything other than the identity request before a zv902 reply, or anything other than the
     * handshake and the single 0x07/0x64 enable afterwards.
     */
    fun decide(candidate: ByteArray): Verdict {
        if (tinkglassMode) {
            return Verdict.Refuse(
                "goggles run tinkglass (bcdDevice %04X): our receiver and tinkglass must not act on " +
                    "the same goggles, so nothing is sent".format(bcdDevice),
            )
        }
        val kind = Duml.pktKind(candidate)
            ?: return Verdict.Refuse(
                "packet does not parse (%d bytes, a DUML packet needs at least 11): nothing is sent"
                    .format(candidate.size),
            )
        if (!zv902Identified) {
            // device-safety rule 2: a node not yet known as zv902 gets only the identity request 00/ff.
            val isIdentityRequest =
                (candidate[5].toInt() and 0xFF) == Duml.IDENTITY_DST &&
                    kind == (Duml.IDENTITY_KIND.first to Duml.IDENTITY_KIND.second)
            if (isIdentityRequest) return Verdict.Send(candidate)
            return Verdict.Refuse(
                "before a zv902 reply only the identity request 00/ff to 0x%02X is allowed, got " +
                    "cmd_set %02X cmd_id %02X: nothing is sent"
                    .format(Duml.IDENTITY_DST, kind.first, kind.second),
            )
        }
        // After a zv902 reply: the handshake and the single enable packet, exactly as enablePlan builds them.
        val plan = Duml.enablePlan()
        if (candidate.contentEquals(plan.enable)) return Verdict.Send(candidate)
        if (plan.handshake.any { it.contentEquals(candidate) }) return Verdict.Send(candidate)
        return Verdict.Refuse(
            "after identification only the handshake and the single 0x07/0x64 enable to WMS 0x1B are " +
                "allowed, got cmd_set %02X cmd_id %02X: nothing is sent".format(kind.first, kind.second),
        )
    }

    companion object {
        /** tinkglass' USB-mode bcdDevice (contract/device.json `usb` in the tinkglass repository). */
        const val TINKGLASS_MODE_BCD = 0x0540
    }
}