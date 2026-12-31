/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The small USB interface of the Goggles 3 identity handshake (stage M3.3, docs/tasks/g3-usb-handshake.md).
 * Every USB call the handshake makes goes through [G3UsbDevice] - the deferred UsbManager adapter performs
 * the open and the permission dialog and hands the opened device over; the handshake then claims, does the
 * bulk transfers and closes. No android.* type appears here, so the logic is pure Kotlin/JVM and tested on
 * any computer with a fake device.
 *
 * The goggles pick below mirrors the bus-name rule of #10 (PR #31, android/app .../usb/GogglesPicker.kt,
 * itself the port of the main project's launcher rule eyepiece-pc/tg_usb.py choose): Goggles 3, Integra,
 * N3 and some drones share the USB id 2ca3:0020 and one serial, so "the first DJI device" is never allowed
 * and a DJI device whose name is not one of the project's goggles is refused (device-safety rule 3). This is the
 * Goggles 3 path, so goggles whose name says another model are not asked either, as in the main project
 * (goggles_usb.py: nothing is sent to them). Goggles 3 switched on by charging can call themselves "e3t-...", the
 * Integra's name: they are refused here, as by the main project on Linux and macOS; its Windows program asks them.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets.
 */
package org.shramko.goggleslink.g3usb

/** DJI's vendor id. Goggles 3, Integra, N3 and some drones all report it (#10 / PR #31). */
const val DJI_VENDOR_ID = 0x2CA3

/** The USB product id the DJI goggles family reports (Goggles 3, Integra, N3 and some drones share it). */
const val DJI_PRODUCT_ID = 0x0020

/**
 * The model tags the project's goggles report at the start of their USB product name (#10 / PR #31).
 * Goggles 3 call themselves `Goggles3-...`; the rest of the DJI goggles family follows DJI's naming. A
 * name that is not one of these - a DJI drone, or an empty name - is unknown and refused.
 */
val KNOWN_GOGGLES_TAGS = listOf("Goggles3", "Integra", "Goggles2", "N3")

/** The one of them this path may ask. */
const val GOGGLES_3_TAG = "Goggles3"

/** One USB interface as the handshake reads it: its number, its class triple and its bulk endpoints. */
data class G3UsbInterface(
    val number: Int,
    val usbClass: Int,
    val subclass: Int,
    val protocol: Int,
    /** The bulk OUT endpoint address, e.g. 0x04 for the DUML interface; 0 when the interface has none. */
    val epOut: Int,
    /** The bulk IN endpoint address, e.g. 0x85 for the DUML interface. */
    val epIn: Int,
)

/**
 * One opened USB device as the identity handshake sees it: the descriptors it reads and the transfers it
 * does. The handshake only ever claims the one DUML bulk interface and never touches anything else on the
 * device (no RNDIS, no storage, no ACM). The serial in a product name is never read into a log or the ui/.
 */
interface G3UsbDevice {
    val vendorId: Int
    val productId: Int

    /** The device descriptor's bcdDevice, read and never assumed: DumlGate.TINKERGLASS_MODE_BCDS is tinkerglass. */
    val bcdDevice: Int

    /** The USB product string; the #10 pick reads its model tag. */
    val productName: String

    /** All interfaces of the device, also those without bulk endpoints: an ADB one says that service mode is on. */
    val interfaces: List<G3UsbInterface>

    /** Claim one interface; false when another app holds it - the handshake then stops, never forces it. */
    fun claimInterface(number: Int): Boolean

    fun releaseInterface(number: Int)

    /**
     * Write bytes to a bulk OUT endpoint. Returns how many went out, a negative number when the transfer failed (as
     * Android's bulkTransfer does); it may also throw. Anything but all the bytes ends the handshake.
     */
    fun bulkOut(endpoint: Int, data: ByteArray): Int

    /** Read up to maxBytes from a bulk IN endpoint; empty means silence, throws when the cable is pulled. */
    fun bulkIn(endpoint: Int, maxBytes: Int): ByteArray

    fun close()
}

/** Why the #10 pick refused; each maps to one plain-language line the debug screen shows. */
enum class GogglesPickRefusal {
    /** No device with DJI's vendor id is on the bus. */
    NO_DJI_DEVICE,

    /** Two or more DJI devices are on the bus and none is named: never a guess. */
    TWO_DJI_GOGGLES,

    /** A DJI device is on the bus, but its name is not one of the project's goggles. */
    UNKNOWN_NAME,

    /** DJI goggles whose name says another model than Goggles 3. */
    OTHER_GOGGLES,
}

/** The outcome of [pickGoggles]: the one goggles, or the reason nothing was picked. */
sealed class GogglesPick {
    data class Picked(val device: G3UsbDevice) : GogglesPick()
    data class Refused(val reason: GogglesPickRefusal) : GogglesPick()
}

/**
 * The one DJI Goggles 3 on the bus, or the reason there is not exactly one. Mirrors the pure rule of #10
 * (PR #31, `selectGoggles`): one device, chosen by its name, because Goggles 3 and Integra share the USB
 * id 2ca3:0020 and one serial. Read-only by contract - it never opens, claims or sends anything.
 */
fun pickGoggles(devices: List<G3UsbDevice>): GogglesPick {
    val dji = devices.filter { it.vendorId == DJI_VENDOR_ID && it.productId == DJI_PRODUCT_ID }
    if (dji.size > 1) return GogglesPick.Refused(GogglesPickRefusal.TWO_DJI_GOGGLES)
    if (dji.isEmpty()) return GogglesPick.Refused(GogglesPickRefusal.NO_DJI_DEVICE)
    val device = dji.single()
    return when {
        !isKnownGoggles(device.productName) -> GogglesPick.Refused(GogglesPickRefusal.UNKNOWN_NAME)
        !hasTag(device.productName, GOGGLES_3_TAG) -> GogglesPick.Refused(GogglesPickRefusal.OTHER_GOGGLES)
        else -> GogglesPick.Picked(device)
    }
}

/**
 * True when [productName] is one of the project's goggles: its model tag ([KNOWN_GOGGLES_TAGS]) is the
 * whole name or is followed by the dash that starts the serial (#10 / PR #31, `isKnownGoggles`). The
 * serial after the dash is never part of the match and is never shown or logged.
 */
fun isKnownGoggles(productName: String): Boolean = KNOWN_GOGGLES_TAGS.any { hasTag(productName, it) }

private fun hasTag(productName: String, tag: String): Boolean {
    val name = productName.trim()
    return name.equals(tag, ignoreCase = true) || name.startsWith("$tag-", ignoreCase = true)
}
