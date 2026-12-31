/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The JVM tests of the Goggles 3 identity handshake (docs/tasks/g3-usb-handshake.md "Done means"): every
 * fake-device case the task names - a Goggles 3 reply, an Integra reply, an unknown model, silence, a
 * pulled cable, tinkerglass' bcdDevice - plus the gate guarantee that nothing but the identity request is ever
 * written, and the rules of the main project's goggles_usb.py about which devices are asked at all. The device
 * and the clock are fakes, so these run on any computer with no phone and no goggles; the maintainer's live run
 * on real goggles is deferred (the PR body says so).
 */
package org.shramko.goggleslink.g3usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.shramko.goggleslink.duml.Duml

class G3IdentityHandshakeTest {
    private var now = 0L
    private val pauses = ArrayList<Long>()

    /** The handshake on a clock of its own: a pause passes at once and is written down. */
    private fun hs() = G3IdentityHandshake(clock = { now }, sleep = { pauses.add(it); now += it })

    private fun stopped(fake: FakeGoggles): String = (hs().readIdentity(listOf(fake)) as G3IdentityResult.Stopped).reason

    /** Every case ends like this: nothing but whole identity requests on the wire, every claim released, closed. */
    private fun assertClean(fake: FakeGoggles, requests: Int) {
        assertEquals(requests, fake.written.size)
        assertTrue(fake.written.all { it.first == 0x04 && it.second.contentEquals(Duml.identityPkt()) })
        assertEquals(fake.claims, fake.releases)
        assertTrue(fake.closed)
    }

    // --- The six fake-device cases the task names.

    @Test
    fun goggles3ReplyIsIdentified() {
        val fake = FakeGoggles(reads = listOf(identityReply("E3T ZV902 01.00.1400")))
        val id = hs().readIdentity(listOf(fake)) as G3IdentityResult.Identified
        assertEquals("zv902", id.modelCode)
        assertEquals("DJI Goggles 3", id.displayName)
        assertEquals("01.00.1400", id.firmware)
        // The DUML bulk interface (MI_04) is the one claimed - not the plan's fallback MI_01.
        assertEquals(listOf(4), fake.claims)
        // Read-only also after a zv902 reply: no handshake, no service mode.
        assertClean(fake, requests = 1)
    }

    @Test
    fun integraReplyIsShownAndStops() {
        // goggles that call themselves Goggles 3 and answer as an Integra: shown by code, and that is all
        val fake = FakeGoggles(reads = listOf(identityReply("E3T ZV901 SIM")))
        val id = hs().readIdentity(listOf(fake)) as G3IdentityResult.Identified
        assertEquals("zv901", id.modelCode)
        assertEquals("zv901", id.displayName)
        assertNull(id.firmware)
        assertClean(fake, requests = 1)
    }

    @Test
    fun unknownModelReplyStops() {
        for (text in listOf("E3T ZV903", "E3T ZV902 ZV901", "")) {
            val fake = FakeGoggles(reads = listOf(identityReply(text)))
            assertTrue("known model" in stopped(fake))
            assertClean(fake, requests = 1)
        }
    }

    @Test
    fun silenceStopsAfterTheRetryLimit() {
        val fake = FakeGoggles()
        assertTrue("silent" in stopped(fake))
        // asked again every 2 s for 180 s (service_mode.py), and never more than 90 times
        assertClean(fake, requests = 90)
        assertEquals(List(89) { 2000L }, pauses)
        // held for one question at a time, as the PC program opens and closes at every try
        assertEquals(90, fake.claims.size)
        assertEquals(1, fake.mostClaimed)
    }

    /** The limit is the time, not only the count: slow reads do not make it longer than 180 s. */
    @Test
    fun silenceEndsAfterThreeMinutesAlsoWithSlowReads() {
        val fake = FakeGoggles(onRead = { now += 8000 })
        assertTrue("silent" in stopped(fake))
        assertClean(fake, requests = 18)
        assertEquals(180_000L, now)
    }

    @Test
    fun pulledCableReleasesAndCloses() {
        val fake = FakeGoggles(onRead = { throw java.io.IOException("cable pulled") })
        assertTrue("connection was lost" in stopped(fake))
        assertClean(fake, requests = 1)
    }

    /** Android's bulkTransfer returns -1 and does not throw; a part of the request is no request either. */
    @Test
    fun aWriteThatDidNotGoOutWholeEndsTheHandshake() {
        for (count in listOf(-1, 0, 5, 13)) {
            val fake = FakeGoggles(reads = listOf(identityReply("E3T ZV902")), takes = { count })
            assertTrue("connection was lost" in stopped(fake))
            assertClean(fake, requests = 1)
            assertEquals(0, fake.readCount) // and what is on the line is no answer to it
        }
        assertTrue(pauses.isEmpty())
    }

    @Test
    fun tinkerglassModeStopsBeforeAnyPacket() {
        for (bcd in listOf(0x0540, 0x0541, 0x0542)) {
            val fake = FakeGoggles(bcdDevice = bcd, reads = listOf(identityReply("E3T ZV902")))
            val reason = stopped(fake)
            assertTrue(reason, "tinkerglass" in reason && "%04X".format(bcd) in reason)
            assertClean(fake, requests = 0)
            assertTrue(fake.claims.isEmpty())
        }
    }

    // --- The reply: whole, valid, from the goggles, to our own request (hand_over.py says_goggles3).

    @Test
    fun anInvalidReplyIsNoReply() {
        val good = identityReply("E3T ZV902")
        for ((what, bytes) in mapOf(
            "packet checksum" to good.copyOf().also { it[it.size - 1] = 0 },
            "header checksum" to good.copyOf().also { it[3] = 0 },
            "sender" to identityReply("E3T ZV902", sender = 0x02),
            "receiver" to identityReply("E3T ZV902", to = 0x02),
            "sequence" to identityReply("E3T ZV902", seq = 1),
            "kind" to identityReply("E3T ZV902", id = 0x4F),
            "no response bit" to identityReply("E3T ZV902", flags = 0),
            "status" to identityReply("E3T ZV902", status = 0xE0),
            "no packet around it" to "E3T ZV902 01.00.1400".toByteArray(),
        )) {
            now = 0
            val fake = FakeGoggles(reads = listOf(bytes))
            assertTrue(what, "silent" in stopped(fake))
            assertClean(fake, requests = 90)
        }
    }

    @Test
    fun theReplyMayComeInPiecesAndBehindOtherMessages() {
        val good = identityReply("E3T ZV902 SIM")
        val other = Duml.makePkt(0x2A, 0x09, 0x43, byteArrayOf(1, 2), 0, 9, 0x3C)
        for (reads in listOf(
            listOf(good.copyOf(17), good.copyOfRange(17, good.size)),
            listOf(other, good),
            List(15) { other } + good,
            listOf(other + good.copyOf(3), good.copyOfRange(3, good.size) + other),
        )) {
            val fake = FakeGoggles(reads = reads)
            assertEquals("zv902", (hs().readIdentity(listOf(fake)) as G3IdentityResult.Identified).modelCode)
            assertClean(fake, requests = 1)
        }
        // goggles that talk all the time and never answer do not hold it for ever
        val chatty = FakeGoggles(reads = List(90 * 19) { other })
        assertTrue("silent" in stopped(chatty))
        assertClean(chatty, requests = 90)
        assertEquals(90 * 19, chatty.readCount) // 19 reads a question, then the next question
    }

    // --- One client per goggles: a held interface is never forced.

    @Test
    fun interfaceHeldByAnotherAppStops() {
        val fake = FakeGoggles(claimOk = false)
        assertTrue("another app" in stopped(fake))
        assertTrue(fake.written.isEmpty()) // never forced, nothing sent
        assertTrue(fake.closed)
    }

    // --- Which interface, and which devices are asked at all.

    @Test
    fun onlyTheDumlInterfaceIsTaken() {
        val storage = G3UsbInterface(2, 0x08, 0x06, 0x50, 0x02, 0x82)
        // the right endpoints on an interface of another class, subclass or protocol: not the one
        for (other in listOf(
            G3UsbInterface(4, 0x08, 0x43, 0x01, 0x04, 0x85), G3UsbInterface(4, 0xFF, 0x54, 0x01, 0x04, 0x85),
            G3UsbInterface(4, 0xFF, 0x43, 0x02, 0x04, 0x85), G3UsbInterface(4, 0xFF, 0x43, 0x01, 0x03, 0x84),
        )) {
            val fake = FakeGoggles(interfaces = listOf(storage, other))
            assertTrue("missing" in stopped(fake))
            assertClean(fake, requests = 0)
            assertTrue(fake.claims.isEmpty())
        }
    }

    /** The IN endpoint is part of the check: the right OUT endpoint beside another IN one is not the DUML interface. */
    @Test
    fun anInterfaceWithAnotherInEndpointIsNotTaken() {
        val fake = FakeGoggles(interfaces = listOf(G3UsbInterface(4, 0xFF, 0x43, 0x01, 0x04, 0x84)))
        assertTrue("missing" in stopped(fake))
        assertClean(fake, requests = 0)
        assertTrue(fake.claims.isEmpty())
    }

    /** goggles_usb.py detect(): with an ADB interface the goggles are in service mode, and nothing is asked. */
    @Test
    fun gogglesInServiceModeAreNotAsked() {
        val fake = FakeGoggles(interfaces = DUML + G3UsbInterface(2, 0xFF, 0x42, 0x01, 0x02, 0x82))
        assertTrue("service mode already" in stopped(fake))
        assertClean(fake, requests = 0)
        assertTrue(fake.claims.isEmpty())
    }

    /** goggles_usb.py open(): goggles whose name says another model are not opened on the Goggles 3 path. */
    @Test
    fun otherGogglesAreNotAsked() {
        for (name in listOf("Integra-TESTSERIAL", "Goggles2-TESTSERIAL", "N3-TESTSERIAL", "N3", "e3t-TESTSERIAL", "DJI Drone", "", "Goggles30-X")) {
            val fake = FakeGoggles(productName = name, reads = listOf(identityReply("E3T ZV902")))
            stopped(fake)
            assertTrue(name, fake.written.isEmpty() && fake.claims.isEmpty())
        }
        // the id is DJI's goggles, both halves of it
        assertTrue("no DJI device" in stopped(FakeGoggles(productId = 0x0021)))
        assertTrue("no DJI device" in stopped(FakeGoggles(vendorId = 0x2CA4)))
    }

    // --- The #10 bus-name pick the handshake starts from.

    @Test
    fun pickRefusesDronesAndDoubles() {
        fun refusal(vararg devices: G3UsbDevice) = (pickGoggles(devices.toList()) as GogglesPick.Refused).reason
        assertEquals(GogglesPickRefusal.NO_DJI_DEVICE, refusal())
        // a DJI drone shares 2ca3:0020 but its name is not one of the project's goggles
        assertEquals(GogglesPickRefusal.UNKNOWN_NAME, refusal(FakeGoggles(productName = "DJI Drone")))
        assertEquals(GogglesPickRefusal.OTHER_GOGGLES, refusal(FakeGoggles(productName = "Integra-BBB")))
        // two DJI goggles on the bus: never a guess
        val g3 = FakeGoggles(productName = "Goggles3-AAA")
        assertEquals(GogglesPickRefusal.TWO_DJI_GOGGLES, refusal(g3, FakeGoggles(productName = "Integra-BBB")))
        assertTrue(pickGoggles(listOf(g3)) is GogglesPick.Picked)
        // isKnownGoggles mirrors #10: the model tag is the whole name or followed by the serial dash
        assertTrue(isKnownGoggles("Goggles3-TESTSERIAL"))
        assertTrue(isKnownGoggles("N3"))
        assertTrue(!isKnownGoggles("DJI Drone"))
        assertTrue(!isKnownGoggles(""))
    }
}

/** The goggles' answer to the identity request, as a whole packet. */
private fun identityReply(text: String, seq: Int = 0x2700, sender: Int = 0x3C, to: Int = 0x2A, flags: Int = 0x80, status: Int = 0, id: Int = 0xFF) =
    Duml.makePkt(to, 0x00, id, byteArrayOf(status.toByte()) + text.toByteArray(), flags, seq, sender)

/** The #23 plan's two ports as Goggles 3 describe them: interface 1 and interface 4. */
private val DUML = listOf(
    G3UsbInterface(1, 0xFF, 0x43, 0x01, 0x01, 0x81),
    G3UsbInterface(4, 0xFF, 0x43, 0x01, 0x04, 0x85),
)

/**
 * The fake device of the JVM tests: the descriptors of a Goggles 3 and a script of what the reads bring (nothing once
 * it is used up). It records every byte written so the tests can assert what the gate let out.
 */
private class FakeGoggles(
    override val bcdDevice: Int = 0x0100,
    override val productName: String = "Goggles3-TESTSERIAL",
    override val vendorId: Int = DJI_VENDOR_ID,
    override val productId: Int = DJI_PRODUCT_ID,
    override val interfaces: List<G3UsbInterface> = DUML,
    reads: List<ByteArray> = emptyList(),
    private val claimOk: Boolean = true,
    private val takes: (Int) -> Int = { it },
    private val onRead: () -> Unit = {},
) : G3UsbDevice {
    private val script = ArrayDeque(reads)
    val claims = ArrayList<Int>()
    val releases = ArrayList<Int>()
    var mostClaimed = 0
    var readCount = 0
    var closed = false

    /** (endpoint, bytes) of every write. */
    val written = ArrayList<Pair<Int, ByteArray>>()

    override fun claimInterface(number: Int): Boolean {
        if (!claimOk) return false
        claims.add(number)
        mostClaimed = maxOf(mostClaimed, claims.size - releases.size)
        return true
    }

    override fun releaseInterface(number: Int) {
        releases.add(number)
    }

    override fun bulkOut(endpoint: Int, data: ByteArray): Int {
        written.add(endpoint to data)
        return takes(data.size)
    }

    override fun bulkIn(endpoint: Int, maxBytes: Int): ByteArray {
        assertEquals(0x85, endpoint)
        readCount++
        onRead()
        return script.removeFirstOrNull() ?: ByteArray(0)
    }

    override fun close() {
        closed = true
    }
}
