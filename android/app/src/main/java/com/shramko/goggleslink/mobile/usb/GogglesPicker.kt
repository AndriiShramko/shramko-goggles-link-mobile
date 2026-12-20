/* Shramko Goggles Link for Android: the goggles pick (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile.usb

/**
 * The USB bus-name pick of issue #10 (stage M3.1), as a pure Kotlin rule with no
 * Android types, so it is tested on the JVM like the main project's `tg_usb.choose`
 * is tested on a computer.
 *
 * The rule it ports (the main project's launcher rule, `eyepiece-pc/tg_usb.py`):
 * one device, chosen by its name on the bus — Goggles 3 and Integra share the USB
 * id 2ca3:0020 and one USB serial, so "the first DJI device" is never allowed and
 * two DJI devices are never a guess (device-safety rule 3). A DJI device whose name
 * is not one of the project's goggles is refused: the same id is shared with some
 * drones.
 */

/** DJI's vendor id. Goggles 3, Integra, N3 and some drones all report it. */
const val DJI_VENDOR_ID = 0x2ca3

/**
 * A USB device reduced to what the pick needs — the fields of an Android `UsbDevice`
 * the rule reads, with no `android.*` type so the rule stays JVM-testable.
 *
 * @param busName     the bus name (`UsbDevice.deviceName`), e.g. `/dev/bus/usb/001/002`
 * @param productName the USB product string (`UsbDevice.productName`); Goggles 3 call
 *                    themselves `Goggles3-...`, the part after the dash being the serial
 * @param vendorId    `UsbDevice.vendorId`, e.g. `0x2ca3`
 * @param productId   `UsbDevice.productId`, e.g. `0x0020`
 * @param interfaces  the interface numbers present (read-only descriptor data)
 */
data class UsbDeviceView(
    val busName: String,
    val productName: String,
    val vendorId: Int,
    val productId: Int,
    val interfaces: List<Int> = emptyList(),
)

/**
 * The model tags the project's goggles report at the start of their USB product name.
 *
 * `Goggles3` is verified from the project's own cable-check task ("Goggles 3 call
 * themselves `Goggles3-...`", docs/tasks/g3-plain-cable-check.md). The rest of the
 * DJI goggles family follows DJI's naming and is confirmed on real goggles by the
 * tester's live check, which is deferred here (no goggles attached). A name that is
 * not one of these — a DJI drone, or an empty name — is unknown and refused.
 */
val KNOWN_GOGGLES_TAGS = listOf("Goggles3", "Integra", "Goggles2", "N3")

/** Why nothing was picked. Each maps to one plain-language line in the ui/ i18n files. */
enum class RefusalReason {
    /** No device with DJI's vendor id is on the bus. */
    NO_DJI_DEVICE,

    /** Two or more DJI devices are on the bus and none is named: never a guess. */
    TWO_DJI_DEVICES,

    /** A DJI device is on the bus, but its name is not one of the project's goggles. */
    UNKNOWN_NAME,
}

/** The outcome of [selectGoggles]: the one goggles, or the reason nothing was picked. */
sealed class PickResult {
    data class Picked(val device: UsbDeviceView) : PickResult()
    data class Refused(val reason: RefusalReason, val device: UsbDeviceView? = null) : PickResult()
}

/**
 * The one DJI goggles on the bus, or the reason there is not exactly one.
 *
 * Read-only by contract: this function only looks at the device descriptors it is
 * given — it never opens, claims or sends anything to a device (issue #10).
 */
fun selectGoggles(devices: List<UsbDeviceView>): PickResult {
    val dji = devices.filter { it.vendorId == DJI_VENDOR_ID }
    if (dji.size > 1) {
        // Two and none named: never a guess (device-safety rule 3, as tg_usb.choose).
        return PickResult.Refused(RefusalReason.TWO_DJI_DEVICES, dji.first())
    }
    if (dji.isEmpty()) {
        return PickResult.Refused(RefusalReason.NO_DJI_DEVICE)
    }
    val device = dji.single()
    if (!isKnownGoggles(device.productName)) {
        return PickResult.Refused(RefusalReason.UNKNOWN_NAME, device)
    }
    return PickResult.Picked(device)
}

/**
 * True when [productName] is one of the project's goggles: its model tag ([KNOWN_GOGGLES_TAGS])
 * is the whole name or is followed by the dash that starts the serial. The serial after
 * the dash is never part of the match and is never shown or logged (issue #10).
 */
fun isKnownGoggles(productName: String): Boolean {
    val name = productName.trim()
    return KNOWN_GOGGLES_TAGS.any { tag ->
        name.equals(tag, ignoreCase = true) || name.startsWith("$tag-", ignoreCase = true)
    }
}

/**
 * The product name with its serial masked, for the Connect screen and any log: the
 * model tag stays, everything after its dash becomes `XXXX` (the convention of the
 * cable-check task). The serial itself never reaches the ui/ or a log line.
 */
fun maskedProductName(productName: String): String {
    val name = productName.trim()
    val dash = name.indexOf('-')
    return if (dash >= 0) name.substring(0, dash) + "-XXXX" else name
}