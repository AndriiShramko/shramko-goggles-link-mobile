/* Shramko Goggles Link for Android: the read-only USB side of the goggles pick (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile.usb

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager

/**
 * The read-only USB side of issue #10 (stage M3.1).
 *
 * It lists the devices on the bus with [UsbManager.getDeviceList], reduces each to a
 * [UsbDeviceView] from the system's cached descriptors — no `openDevice()`, no
 * `claimInterface`, no bulk or control transfer — and hands the list to the pure
 * [selectGoggles] rule. The serial in a product name is never read here into a log or
 * the ui/; [maskedProductName] masks it before anything is shown.
 *
 * Neither the list nor the product name needs Android's USB permission, so the app does not
 * ask for it. The first step that opens the goggles (#11) will have to.
 *
 * The device filter (`res/xml/device_filter.xml`, vendor 0x2ca3) tells Android which
 * devices this app is interested in; the pick still refuses by name, because Goggles 3,
 * Integra, N3 and some drones share that id.
 */
class UsbGogglesFinder(private val context: Context) {

    private val usbManager: UsbManager
        get() = context.getSystemService(Context.USB_SERVICE) as UsbManager

    /** The pick result from the devices on the bus right now. Read-only. */
    fun find(): PickResult = selectGoggles(enumerate())

    /** Every USB device on the bus, reduced to what the pick reads. Read-only. */
    fun enumerate(): List<UsbDeviceView> =
        usbManager.deviceList.values.map { it.toView() }

    private fun UsbDevice.toView() = UsbDeviceView(
        busName = deviceName,
        productName = productName.orEmpty(),
        vendorId = vendorId,
        productId = productId,
        // The interface numbers are the indices the system lists the device with; the
        // pick does not read them, a later step (#11) refines the descriptor it needs.
        interfaces = (0 until interfaceCount).toList(),
    )
}
