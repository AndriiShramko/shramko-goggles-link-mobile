/* Shramko Goggles Link for Android: the goggles pick unit tests (AGPL-3.0-or-later). */
package com.shramko.goggleslink.mobile.usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bus-name pick of issue #10, tested on the JVM with fake device descriptors —
 * no phone and no goggles, as the task asks. The planted "two goggles" case and the
 * "never picks by index" rule are covered here.
 */
class GogglesPickerTest {

    private fun dji(productName: String, bus: String = "/dev/bus/usb/001/002") =
        UsbDeviceView(busName = bus, productName = productName, vendorId = 0x2ca3, productId = 0x0020)

    private fun other(productName: String = "Some other device") =
        UsbDeviceView(busName = "/dev/bus/usb/001/003", productName = productName, vendorId = 0x1234, productId = 0x5678)

    @Test
    fun `one Goggles 3 is picked`() {
        val result = selectGoggles(listOf(dji("Goggles3-ABC123")))
        assertTrue(result is PickResult.Picked)
        assertEquals("Goggles3-ABC123", (result as PickResult.Picked).device.productName)
    }

    @Test
    fun `two DJI devices are refused, never a guess`() {
        val result = selectGoggles(listOf(dji("Goggles3-AAA", "/dev/bus/usb/001/002"), dji("Integra-BBB", "/dev/bus/usb/001/004")))
        assertTrue(result is PickResult.Refused)
        assertEquals(RefusalReason.TWO_DJI_DEVICES, (result as PickResult.Refused).reason)
    }

    @Test
    fun `two devices with the same name are still refused`() {
        val result = selectGoggles(listOf(dji("Goggles3-AAA", "/dev/bus/usb/001/002"), dji("Goggles3-AAA", "/dev/bus/usb/001/005")))
        assertEquals(RefusalReason.TWO_DJI_DEVICES, (result as PickResult.Refused).reason)
    }

    @Test
    fun `a DJI drone with an unknown name is refused`() {
        val result = selectGoggles(listOf(dji("DJI Mini 4 Pro-CCC")))
        assertTrue(result is PickResult.Refused)
        assertEquals(RefusalReason.UNKNOWN_NAME, (result as PickResult.Refused).reason)
    }

    @Test
    fun `an empty product name is unknown and refused`() {
        val result = selectGoggles(listOf(dji("")))
        assertEquals(RefusalReason.UNKNOWN_NAME, (result as PickResult.Refused).reason)
    }

    @Test
    fun `no DJI device on the bus is refused`() {
        val result = selectGoggles(listOf(other()))
        assertEquals(RefusalReason.NO_DJI_DEVICE, (result as PickResult.Refused).reason)
        assertNull(result.device)
    }

    @Test
    fun `an empty list is refused`() {
        assertEquals(RefusalReason.NO_DJI_DEVICE, (selectGoggles(emptyList()) as PickResult.Refused).reason)
    }

    @Test
    fun `never picks by index - the goggles are found even when listed second`() {
        // The first device is not DJI; the pick must still find the Goggles 3, not take index 0.
        val result = selectGoggles(listOf(other(), dji("Goggles3-DDD")))
        assertTrue(result is PickResult.Picked)
        assertEquals("Goggles3-DDD", (result as PickResult.Picked).device.productName)
    }

    @Test
    fun `a non-DJI device does not make two DJI devices`() {
        val result = selectGoggles(listOf(other("Camera"), dji("Goggles3-EEE")))
        assertTrue(result is PickResult.Picked)
    }

    @Test
    fun `the known family tags are recognised regardless of case`() {
        assertTrue(isKnownGoggles("Goggles3-FFF"))
        assertTrue(isKnownGoggles("goggles3-ggg"))
        assertTrue(isKnownGoggles("Integra-HHH"))
        assertTrue(isKnownGoggles("Goggles2-III"))
        assertTrue(isKnownGoggles("N3-JJJ"))
        assertTrue(isKnownGoggles("Goggles3"))
    }

    @Test
    fun `a tag that is only a prefix of a longer word is not a goggles`() {
        // "Goggles3x" is not "Goggles3-..." (the dash starts the serial) and not the whole tag.
        assertTrue(!isKnownGoggles("Goggles3x-KKK"))
        assertTrue(!isKnownGoggles("MyGoggles3-LLL"))
    }

    @Test
    fun `the serial is masked and never shown`() {
        assertEquals("Goggles3-XXXX", maskedProductName("Goggles3-SECRET-SERIAL-123"))
        assertEquals("Integra-XXXX", maskedProductName("Integra-ZZZ"))
        assertEquals("Goggles3", maskedProductName("Goggles3"))
    }
}