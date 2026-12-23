/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The JVM tests of the Goggles 3 identity handshake (docs/tasks/g3-usb-handshake.md "Done means"): every
 * fake-device case the task names - a Goggles 3 reply, an Integra reply, an unknown model, silence, a
 * pulled cable, tinkglass' bcdDevice - plus the gate guarantee that on a non-zv902 reply nothing but the
 * identity request was ever written. The send sink and the clock are the fake and the injected no-op sleep,
 * so these run on any computer with no phone and no goggles; the maintainer's live run on real goggles is
 * deferred (the PR body says so).
 */
package org.shramko.goggleslink.g3usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.shramko.goggleslink.duml.Duml
import org.shramko.goggleslink.duml.DumlGate

class G3IdentityHandshakeTest {
    /** The handshake with the 2-second retry loop collapsed to a no-op sleep, so silence is instant. */
    private fun hs() = G3IdentityHandshake(sleep = {})

    // --- The six fake-device cases the task names.

    @Test
    fun goggles3ReplyIsIdentified() {
        val fake = FakeGoggles(reply = "E3T ZV902 01.00.1400".toByteArray())
        val result = hs().readIdentity(listOf(fake))
        val id = result as G3IdentityResult.Identified
        assertEquals("zv902", id.modelCode)
        assertEquals("DJI Goggles 3", id.displayName)
        assertEquals("01.00.1400", id.firmware)
        // The DUML bulk interface (MI_04) is the one claimed - not the plan's fallback MI_01, not the ADB one.
        assertEquals(4, fake.claimedNumber)
        assertTrue(fake.released)
        assertTrue(fake.closed)
    }

    @Test
    fun integraReplyIsShownAndStops() {
        val fake = FakeGoggles(productName = "Integra-TESTSERIAL", reply = "e3t_zv901".toByteArray())
        val id = hs().readIdentity(listOf(fake)) as G3IdentityResult.Identified
        assertEquals("zv901", id.modelCode)
        assertEquals("zv901", id.displayName) // any other model is shown by its code and the handshake stops
        assertNull(id.firmware)
        assertTrue(fake.released)
        assertTrue(fake.closed)
    }

    @Test
    fun unknownModelReplyStops() {
        val fake = FakeGoggles(reply = "E3T ZV903".toByteArray()) // a model the registry does not know
        val result = hs().readIdentity(listOf(fake))
        assertTrue(result is G3IdentityResult.Stopped)
        assertTrue((result as G3IdentityResult.Stopped).reason.contains("known model"))
    }

    @Test
    fun silenceStopsAfterTheRetryLimit() {
        val fake = FakeGoggles(reply = null) // silence: bulkIn always comes back empty
        val result = hs().readIdentity(listOf(fake))
        assertTrue(result is G3IdentityResult.Stopped)
        assertTrue((result as G3IdentityResult.Stopped).reason.contains("silent"))
        // asked again every 2 s up to the limit (service_mode.py): MAX_ATTEMPTS identity requests, nothing else
        assertEquals(G3IdentityHandshake.MAX_ATTEMPTS, fake.written.size)
        assertTrue(fake.written.all { it.contentEquals(Duml.identityPkt()) })
        assertTrue(fake.released)
        assertTrue(fake.closed)
    }

    @Test
    fun pulledCableReleasesAndCloses() {
        val fake = FakeGoggles(inThrows = true) // the cable is pulled mid-read: bulkIn throws
        val result = hs().readIdentity(listOf(fake))
        assertTrue(result is G3IdentityResult.Stopped)
        assertTrue((result as G3IdentityResult.Stopped).reason.contains("connection was lost"))
        assertTrue(fake.released) // a pulled cable never leaves the interface claimed
        assertTrue(fake.closed)
    }

    @Test
    fun tinkglassModeStopsBeforeAnyPacket() {
        val fake = FakeGoggles(bcdDevice = DumlGate.TINKGLASS_MODE_BCD) // 0x0540: tinkglass' USB mode
        val result = hs().readIdentity(listOf(fake))
        assertTrue(result is G3IdentityResult.Stopped)
        assertTrue((result as G3IdentityResult.Stopped).reason.contains("tinkglass"))
        assertTrue(fake.written.isEmpty()) // the gate refuses before the first packet: nothing is sent
        assertTrue(fake.claimedNumber == null)
        assertTrue(fake.closed)
    }

    // --- The gate guarantee the task asks for as its own test.

    @Test
    fun onlyIdentityRequestsAreWrittenOnANonZv902Reply() {
        val fake = FakeGoggles(productName = "Integra-TESTSERIAL", reply = "e3t_zv901".toByteArray())
        hs().readIdentity(listOf(fake))
        // device-safety rule 2: before a zv902 reply only the identity request 00/ff may go out - no
        // handshake, no enable, nothing else. Every byte written to the fake device is the identity request.
        assertTrue(fake.written.isNotEmpty())
        assertTrue(fake.written.all { it.contentEquals(Duml.identityPkt()) })
    }

    // --- One client per goggles: a held interface is never forced.

    @Test
    fun interfaceHeldByAnotherAppStops() {
        val fake = FakeGoggles(claimOk = false)
        val result = hs().readIdentity(listOf(fake))
        assertTrue(result is G3IdentityResult.Stopped)
        assertTrue((result as G3IdentityResult.Stopped).reason.contains("another app"))
        assertTrue(fake.written.isEmpty()) // never forced, nothing sent
        assertTrue(fake.closed)
    }

    // --- The #10 bus-name pick the handshake starts from.

    @Test
    fun pickRefusesDronesAndDoubles() {
        assertEquals(
            GogglesPickRefusal.NO_DJI_DEVICE,
            (pickGoggles(emptyList()) as GogglesPick.Refused).reason,
        )
        // a DJI drone shares 2ca3:0020 but its name is not one of the project's goggles
        val drone = FakeGoggles(productName = "DJI Drone")
        assertEquals(
            GogglesPickRefusal.UNKNOWN_NAME,
            (pickGoggles(listOf(drone)) as GogglesPick.Refused).reason,
        )
        // two DJI goggles on the bus: never a guess
        val g3 = FakeGoggles(productName = "Goggles3-AAA")
        val integra = FakeGoggles(productName = "Integra-BBB")
        assertEquals(
            GogglesPickRefusal.TWO_DJI_GOGGLES,
            (pickGoggles(listOf(g3, integra)) as GogglesPick.Refused).reason,
        )
        assertTrue(pickGoggles(listOf(g3)) is GogglesPick.Picked)
        // isKnownGoggles mirrors #10: the model tag is the whole name or followed by the serial dash
        assertTrue(isKnownGoggles("Goggles3-753XN9N702FSPF"))
        assertTrue(isKnownGoggles("N3"))
        assertTrue(!isKnownGoggles("DJI Drone"))
        assertTrue(!isKnownGoggles(""))
    }
}

/**
 * The fake device of the JVM tests: the descriptors of a Goggles 3 (the #23 enable plan's MI_01 and MI_04
 * bulk interfaces plus an ADB interface the handshake must never touch) and a scripted bulkIn reply. It
 * records every byte written so the tests can assert what the gate let out.
 */
private class FakeGoggles(
    override val bcdDevice: Int = 0x0100,
    override val productName: String = "Goggles3-TESTSERIAL",
    private val reply: ByteArray? = null,
    private val inThrows: Boolean = false,
    private val claimOk: Boolean = true,
) : G3UsbDevice {
    override val vendorId = DJI_VENDOR_ID
    override val productId = DJI_PRODUCT_ID
    override val interfaces = listOf(
        G3UsbInterface(1, 0xFF, 0x43, 0x01, 0x01, 0x81), // the #23 plan's fallback port (MI_01)
        G3UsbInterface(4, 0xFF, 0x43, 0x01, 0x04, 0x85), // the DUML bulk interface (MI_04)
        G3UsbInterface(2, 0xFF, 0x42, 0x01, 0x02, 0x82), // an ADB interface - never touched
    )

    val written = ArrayList<ByteArray>()
    var claimedNumber: Int? = null
    var released = false
    var closed = false

    override fun claimInterface(number: Int): Boolean {
        if (!claimOk) return false
        claimedNumber = number
        return true
    }

    override fun releaseInterface(number: Int) {
        released = true
    }

    override fun bulkOut(endpoint: Int, data: ByteArray): Int {
        written.add(data)
        return data.size
    }

    override fun bulkIn(endpoint: Int, maxBytes: Int): ByteArray {
        if (inThrows) throw java.io.IOException("cable pulled")
        return reply ?: ByteArray(0)
    }

    override fun close() {
        closed = true
    }
}