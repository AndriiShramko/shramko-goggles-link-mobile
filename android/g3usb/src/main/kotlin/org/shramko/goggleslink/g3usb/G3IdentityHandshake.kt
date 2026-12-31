/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The Goggles 3 USB identity handshake (stage M3.3, docs/tasks/g3-usb-handshake.md, the first step of the
 * #11 chain). On a PC the main project does this with one identity request on the goggles' DUML bulk
 * interface (orchestrator/goggles_usb.py, detect()); this is the same from the phone side, read-only: it
 * picks the one DJI goggles (#10), stops on tinkglass' USB mode, claims only the DUML bulk interface -
 * checked against its descriptors (the goggles-bridge notes list Goggles 3's interface 4 as ff/43/01),
 * never by its number alone - sends only the identity request through the #23 gate with the 2-second
 * retry of orchestrator/service_mode.py (POLL_S 2.0, SILENT_MAX_S 180), parses the reply with the #23
 * library and closes. The interface is released and the connection closed in every case, also on errors
 * and when the cable is pulled.
 *
 * No handshake, no service mode, no ADB in here: those are #11, after its design note is approved. The
 * contributors' agents never run this against real goggles; the maintainer's lab does, after the
 * goggles-safety review.
 *
 * Pure Kotlin/JVM: every USB call goes through [G3UsbDevice], so the JVM tests run on any computer with a
 * fake device. The UsbManager adapter, the debug screen and the live run are deferred (the PR body says so).
 */
package org.shramko.goggleslink.g3usb

import org.shramko.goggleslink.duml.Duml
import org.shramko.goggleslink.duml.DumlGate
import org.shramko.goggleslink.duml.Verdict

/** The outcome of [G3IdentityHandshake.readIdentity]. */
sealed class G3IdentityResult {
    /**
     * The identity reply named the model. [displayName] is the plain-language name (zv902 is
     * "DJI Goggles 3"; any other model is shown by its code and the handshake stops there), [firmware]
     * the version when the reply carried one.
     */
    data class Identified(
        val modelCode: String,
        val displayName: String,
        val firmware: String?,
    ) : G3IdentityResult()

    /** Nothing was identified; [reason] is the plain-language line the debug screen shows. */
    data class Stopped(val reason: String) : G3IdentityResult()
}

/**
 * The read-only identity handshake. [sleep] is injected so the JVM tests run the 2-second retry loop
 * instantly; on a phone the deferred UsbManager adapter leaves it at the real [Thread.sleep].
 */
class G3IdentityHandshake(private val sleep: (Long) -> Unit = { Thread.sleep(it) }) {
    companion object {
        /** The DUML interface class triple the goggles-bridge notes list for Goggles 3's interface 4. */
        const val DUML_IFACE_CLASS = 0xFF
        const val DUML_IFACE_SUBCLASS = 0x43
        const val DUML_IFACE_PROTOCOL = 0x01

        /** service_mode.py POLL_S = 2.0: a just-switched-on goggles stays silent, so ask again. */
        const val POLL_MS = 2000L

        /** service_mode.py SILENT_MAX_S = 180: then give up. */
        const val SILENT_MAX_MS = 180_000L

        /** The identity requests before giving up: SILENT_MAX_MS / POLL_MS, as service_mode.py bounds it. */
        val MAX_ATTEMPTS: Int = (SILENT_MAX_MS / POLL_MS).toInt()

        private const val READ_BYTES = 65536
    }

    /**
     * Read the identity of the one DJI goggles on the bus, read-only. Returns [G3IdentityResult.Identified]
     * when the reply named the model and [G3IdentityResult.Stopped] with the plain-language reason when
     * nothing could be identified. Once a device is picked, its DUML interface is released and the device
     * closed in every case below, also on errors and when the cable is pulled.
     */
    fun readIdentity(devices: List<G3UsbDevice>): G3IdentityResult {
        // 1. The one DJI goggles on the bus (#10): never a guess, never a drone.
        val device = when (val pick = pickGoggles(devices)) {
            is GogglesPick.Picked -> pick.device
            is GogglesPick.Refused -> return G3IdentityResult.Stopped(refusalLine(pick.reason))
        }
        // The release only happens once the claim succeeded; the close happens in every case below.
        var claimed: Int? = null
        try {
            // 2. Before any packet: the #23 gate decides on the device descriptor's bcdDevice; this code
            //    only passes the value in. 0x0540 is tinkglass' USB mode - our receiver and tinkglass must
            //    not act on the same goggles, so stop and say so.
            val gate = DumlGate(device.bcdDevice)
            if (gate.tinkglassMode) {
                return G3IdentityResult.Stopped(
                    "the goggles run tinkglass (bcdDevice %04X): our receiver and tinkglass must not act " +
                        "on the same goggles, so nothing is sent".format(device.bcdDevice),
                )
            }

            // 3. Claim only the DUML bulk interface, checked against its descriptors, never by its number
            //    alone. Nothing else on the device is touched: no RNDIS, no storage, no ACM.
            val intf = findDumlInterface(device)
                ?: return G3IdentityResult.Stopped(
                    "the goggles are on USB but their DUML bulk interface is missing",
                )
            if (!device.claimInterface(intf.number)) {
                // One client per goggles: another app holds the interface. Stop and say so; never force it.
                return G3IdentityResult.Stopped(
                    "another app holds the DUML interface %d: never force it, close the other app and retry"
                        .format(intf.number),
                )
            }
            claimed = intf.number

            // 4. The identity request built by #23, through its gate. A just-switched-on goggles stays
            //    silent for several seconds, so ask again every 2 s up to the limit, as service_mode.py does.
            val identityPkt = Duml.identityPkt()
            var attempt = 0
            while (attempt < MAX_ATTEMPTS) {
                attempt++
                when (val verdict = gate.decide(identityPkt)) {
                    is Verdict.Refuse -> return G3IdentityResult.Stopped(verdict.reason)
                    is Verdict.Send -> device.bulkOut(intf.epOut, verdict.packet)
                }
                val reply = device.bulkIn(intf.epIn, READ_BYTES)
                if (reply.isNotEmpty()) {
                    // 5. Parse the reply with the #23 library. Only a zv902 reply is the Goggles 3; any
                    //    other model is shown and the handshake stops here (the handshake + enable are #11).
                    val model = Duml.parseIdentity(reply)
                    gate.noteIdentityReply(model)
                    if (model == null) {
                        return G3IdentityResult.Stopped(
                            "the goggles answered but the reply did not name a known model",
                        )
                    }
                    return G3IdentityResult.Identified(
                        modelCode = model,
                        displayName = if (model == "zv902") "DJI Goggles 3" else model,
                        firmware = firmwareOf(reply),
                    )
                }
                // Silence: ask again after the 2 s poll.
                sleep(POLL_MS)
            }
            return G3IdentityResult.Stopped(
                "the goggles stayed silent for ${SILENT_MAX_MS / 1000} s: no identity reply",
            )
        } catch (e: Exception) {
            // 6. The cable pulled or the device gone mid-transfer: say so. The finally still releases and
            //    closes, so a pulled cable never leaves the interface claimed.
            return G3IdentityResult.Stopped(
                "the connection was lost: ${(e.message ?: e.javaClass.simpleName)}",
            )
        } finally {
            claimed?.let { iface -> runCatching { device.releaseInterface(iface) } }
            runCatching { device.close() }
        }
    }

    /**
     * The DUML bulk interface, checked against its descriptors: a vendor-specific (class 0xFF) interface
     * with the goggles-bridge class triple (ff/43/01) and the bulk endpoints of one of the #23 enable
     * plan's ports. The plan's first port is Goggles 3's interface 4 (0x04 OUT / 0x85 IN); the second is
     * interface 1 (0x01 / 0x81), tried the same way as a fallback - the same order the main project ranks
     * them in (MI_04 first, MI_01 as the fallback).
     */
    private fun findDumlInterface(device: G3UsbDevice): G3UsbInterface? {
        for (port in Duml.enablePlan().ports) {
            val epIn = port.epIn or 0x80 // the plan stores the low nibble; the IN address has the 0x80 bit
            val intf = device.interfaces.firstOrNull {
                it.usbClass == DUML_IFACE_CLASS &&
                    it.subclass == DUML_IFACE_SUBCLASS &&
                    it.protocol == DUML_IFACE_PROTOCOL &&
                    it.epOut == port.epOut &&
                    it.epIn == epIn
            }
            if (intf != null) return intf
        }
        return null
    }

    /**
     * The firmware version when the reply carries one, else null. Best effort: the identity reply usually
     * names only the model (the firmware proper comes from the #11 handshake reply, duml.py parse_version);
     * when the reply does carry a `digits.digits.digits` version, report it.
     */
    private fun firmwareOf(reply: ByteArray): String? {
        val text = String(reply, Charsets.ISO_8859_1) // bytes map 1:1 to chars, no decode failure
        return Regex("\\d+\\.\\d+\\.\\d+").find(text)?.value
    }

    private fun refusalLine(reason: GogglesPickRefusal): String = when (reason) {
        GogglesPickRefusal.NO_DJI_DEVICE -> "no DJI device is on the USB bus"
        GogglesPickRefusal.TWO_DJI_GOGGLES ->
            "two DJI devices are on the bus and none is named: never a guess"
        GogglesPickRefusal.UNKNOWN_NAME ->
            "a DJI device is on the bus but its name is not one of the project's goggles"
    }
}