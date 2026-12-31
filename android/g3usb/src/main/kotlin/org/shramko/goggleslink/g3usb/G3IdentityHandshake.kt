/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The Goggles 3 USB identity handshake (stage M3.3, docs/tasks/g3-usb-handshake.md, the first step of the
 * #11 chain). On a PC the main project does this with one identity request on the goggles' DUML bulk
 * interface (orchestrator/goggles_usb.py, _classify()); this is the same from the phone side, read-only: it
 * picks the one DJI Goggles 3 (#10), stops on tinkerglass' USB mode and on goggles already in service mode,
 * claims only the DUML bulk interface - checked against its descriptors (the goggles-bridge notes list
 * Goggles 3's interface 4 as ff/43/01), never by its number alone - sends only the identity request through
 * the #23 gate with the 2-second retry of orchestrator/service_mode.py (POLL_S 2.0, SILENT_MAX_S 180), takes
 * only a valid reply to it and closes. As on the PC the interface is held for one question at a time.
 *
 * Where it is stricter than the PC program, on purpose: goggles that name themselves Goggles 3 are asked too,
 * instead of getting the handshake at once; with two DJI devices on the bus nothing is asked; an interface
 * held by another app ends it at once instead of waiting for five minutes.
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
 * The read-only identity handshake. [clock] (monotonic milliseconds) and [sleep] are injected so the JVM tests run
 * the 2-second retry loop instantly.
 */
class G3IdentityHandshake(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) {
    companion object {
        /** The DUML interface class triple the goggles-bridge notes list for Goggles 3's interface 4. */
        const val DUML_IFACE_CLASS = 0xFF
        const val DUML_IFACE_SUBCLASS = 0x43
        const val DUML_IFACE_PROTOCOL = 0x01

        /** service_mode.py POLL_S = 2.0: a just-switched-on goggles stays silent, so ask again. */
        const val POLL_MS = 2000L

        /** service_mode.py SILENT_MAX_S = 180: then give up. */
        const val SILENT_MAX_MS = 180_000L

        /** The most identity requests in that time: SILENT_MAX_MS / POLL_MS. */
        const val MAX_ATTEMPTS = 90

        private const val READ_BYTES = 65536

        /** Reads after one request. goggles_usb.py empties the line first (15 reads), then reads the answer (4). */
        private const val READS = 19
    }

    /**
     * Read the identity of the one DJI Goggles 3 on the bus, read-only. Returns [G3IdentityResult.Identified]
     * when the reply named the model and [G3IdentityResult.Stopped] with the plain-language reason when
     * nothing could be identified. Once a device is picked, its DUML interface is released and the device
     * closed in every case below, also on errors and when the cable is pulled.
     */
    fun readIdentity(devices: List<G3UsbDevice>): G3IdentityResult {
        // 1. The one DJI Goggles 3 on the bus (#10): never a guess, never a drone, never another model.
        val device = when (val pick = pickGoggles(devices)) {
            is GogglesPick.Picked -> pick.device
            is GogglesPick.Refused -> return G3IdentityResult.Stopped(refusalLine(pick.reason))
        }
        try {
            // 2. Before any packet: the #23 gate decides on the device descriptor's bcdDevice; this code
            //    only passes the value in.
            val gate = DumlGate(device.bcdDevice)
            if (gate.tinkerglassMode) return G3IdentityResult.Stopped(DumlGate.tinkerglassText(device.bcdDevice))
            // As goggles_usb.py: an ADB interface means that service mode is on, and then nothing is asked.
            if (device.interfaces.any { it.usbClass == 0xFF && it.subclass == 0x42 && it.protocol == 0x01 }) {
                return G3IdentityResult.Stopped("the goggles are in service mode already: nothing is sent")
            }

            // 3. Only the DUML bulk interface, checked against its descriptors, never by its number
            //    alone. Nothing else on the device is touched: no RNDIS, no storage, no ACM.
            val intf = findDumlInterface(device)
                ?: return G3IdentityResult.Stopped(
                    "the goggles are on USB but their DUML bulk interface is missing",
                )

            // 4. A just-switched-on goggles stays silent for several seconds, so ask again every 2 s up to
            //    the limit, as service_mode.py does.
            val started = clock()
            for (attempt in 1..MAX_ATTEMPTS) {
                if (attempt > 1) sleep(POLL_MS)
                if (clock() - started >= SILENT_MAX_MS) break
                ask(device, intf, gate)?.let { return it }
            }
            return G3IdentityResult.Stopped(
                "the goggles stayed silent for ${SILENT_MAX_MS / 1000} s: no identity reply",
            )
        } catch (e: Exception) {
            // 6. The cable pulled or the device gone mid-transfer: say so. The interface is released and the
            //    device closed all the same.
            return G3IdentityResult.Stopped(
                "the connection was lost: ${(e.message ?: e.javaClass.simpleName)}",
            )
        } finally {
            runCatching { device.close() }
        }
    }

    /** One question on the claimed interface: the result, or null when no valid answer came. */
    private fun ask(device: G3UsbDevice, intf: G3UsbInterface, gate: DumlGate): G3IdentityResult? {
        if (!device.claimInterface(intf.number)) {
            // One client per goggles: another app holds the interface. Stop and say so; never force it.
            return G3IdentityResult.Stopped(
                "another app holds the DUML interface %d: never force it, close the other app and retry"
                    .format(intf.number),
            )
        }
        try {
            val request = when (val verdict = gate.decide(Duml.identityPkt())) {
                is Verdict.Refuse -> return G3IdentityResult.Stopped(verdict.reason)
                is Verdict.Send -> verdict.packet
            }
            // Android's bulkTransfer does not throw when the cable is pulled, it returns a negative number.
            if (device.bulkOut(intf.epOut, request) != request.size) {
                return G3IdentityResult.Stopped("the connection was lost: the request did not go out whole")
            }
            var read = ByteArray(0)
            repeat(READS) {
                val more = device.bulkIn(intf.epIn, READ_BYTES)
                if (more.isEmpty()) return null
                read += more
                // 5. Other messages of the goggles, and a reply that is not whole yet, are read past.
                val text = Duml.identityReply(read)
                if (text != null) return named(gate.noteIdentityReply(read), text)
            }
            return null
        } finally {
            runCatching { device.releaseInterface(intf.number) }
        }
    }

    /** Any other model than zv902 is shown and the handshake stops here (the handshake + enable are #11). */
    private fun named(model: String?, text: String): G3IdentityResult =
        if (model == null) {
            G3IdentityResult.Stopped("the goggles answered but the reply did not name a known model")
        } else {
            G3IdentityResult.Identified(
                modelCode = model,
                displayName = if (model == "zv902") "DJI Goggles 3" else model,
                firmware = Regex("\\d+\\.\\d+\\.\\d+").find(text)?.value,
            )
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

    private fun refusalLine(reason: GogglesPickRefusal): String = when (reason) {
        GogglesPickRefusal.NO_DJI_DEVICE -> "no DJI device is on the USB bus"
        GogglesPickRefusal.TWO_DJI_GOGGLES ->
            "two DJI devices are on the bus and none is named: never a guess"
        GogglesPickRefusal.UNKNOWN_NAME ->
            "a DJI device is on the bus but its name is not one of the project's goggles"
        GogglesPickRefusal.OTHER_GOGGLES ->
            "these DJI goggles are not Goggles 3 by their USB name: nothing is sent to them on this path"
    }
}
