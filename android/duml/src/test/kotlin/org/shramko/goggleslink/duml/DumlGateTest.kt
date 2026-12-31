/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * One test per send rule of docs/tasks/g3-duml-kotlin.md points 3, 4 and 5, and per rule of the main project's
 * goggles_usb.py that stands behind them (detect, enable, _classify). Each test fails when its rule is removed
 * from DumlGate. No device, no USB: the goggles' answers are the byte arrays built here.
 */
package org.shramko.goggleslink.duml

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DumlGateTest {
    private fun hex(s: String): ByteArray =
        if (s.isEmpty()) ByteArray(0) else s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** The goggles' answer to the identity request: from 28/1 to us, our sequence, response bit, status 00, a text. */
    private fun reply(text: String, seq: Int = 0x2700, sender: Int = 0x3C, to: Int = 0x2A, flags: Int = 0x80, status: Int = 0, id: Int = 0xFF) =
        Duml.makePkt(to, 0x00, id, byteArrayOf(status.toByte()) + text.toByteArray(), flags, seq, sender)

    /** The handshake's answer as the main project's tests have it. */
    private fun answer(id: String) = "<dji id=\"$id\" formal=\"01.00.1400\"></dji>".toByteArray()

    private fun identified(text: String = "E3T ZV902 SIM") = DumlGate(0x0100).also { it.noteIdentityReply(reply(text)) }

    private fun DumlGate.sends(packet: ByteArray): Boolean = decide(packet) is Verdict.Send

    private fun DumlGate.reason(packet: ByteArray): String = (decide(packet) as Verdict.Refuse).reason

    private val plan = Duml.enablePlan()

    // Point 5: the tinkerglass check is pure logic - its three bcdDevice values refuse before the first packet.
    @Test
    fun tinkerglassModeRefusesBeforeTheFirstPacket() {
        for (bcd in listOf(0x0540, 0x0541, 0x0542)) {
            val gate = DumlGate(bcd)
            assertTrue(gate.tinkerglassMode)
            gate.noteIdentityReply(reply("E3T ZV902"))
            for (packet in plan.handshake + plan.enable + Duml.identityPkt()) assertFalse(gate.sends(packet))
            val text = gate.reason(Duml.identityPkt())
            assertTrue(text, "tinkerglass" in text && "%04X".format(bcd) in text && "%" !in text)
        }
        // A device that is not in tinkerglass' USB mode is not stopped by this rule: the two values beside it, too.
        for (bcd in listOf(0x0100, 0x053F, 0x0543)) assertTrue(DumlGate(bcd).sends(Duml.identityPkt()))
    }

    // Point 3, rule 1: a device not yet identified as zv902 gets the bytes of the identity request, nothing else.
    @Test
    fun beforeZv902OnlyTheIdentityRequestIsAllowed() {
        val gate = DumlGate(0x0100)
        val request = Duml.identityPkt()
        assertArrayEquals(hex("550e04662a3c00274000ff004d1f"), (gate.decide(request) as Verdict.Send).packet)
        // another command id (the enable packet) is refused before a zv902 reply, as is every handshake packet ...
        for (packet in plan.handshake + plan.enable) assertFalse(gate.sends(packet))
        // ... and an identity-kind packet aimed at another target.
        assertFalse(gate.sends(Duml.makePkt(Duml.WMS, 0x00, 0xFF, hex("00"), 0x40, 0x2700)))
        // A second packet behind the request, in front of it, or the whole plan: this was service mode for any goggles.
        assertFalse(gate.sends(request + plan.enable))
        assertFalse(gate.sends(plan.enable + request))
        assertFalse(gate.sends(request + plan.handshake.reduce { a, b -> a + b } + plan.enable))
        assertFalse(gate.sends(request + request))
        // Any other byte: checksums, flags, sender, payload, sequence, length, cut or with a tail.
        for (at in request.indices) {
            for (bit in 0..7) {
                val other = request.copyOf().also { it[at] = (it[at].toInt() xor (1 shl bit)).toByte() }
                assertFalse("byte $at bit $bit", gate.sends(other))
                val body = other.copyOfRange(4, 12)
                if (at in 4..11) assertFalse("byte $at bit $bit, checksums fit", gate.sends(Duml.frame(body)))
            }
        }
        for (size in 0 until request.size) assertFalse(gate.sends(request.copyOf(size)))
        assertFalse(gate.sends(request + hex("00")))
        assertFalse(gate.sends(ByteArray(300) { 0x77 }.also { it[5] = 0x3C; it[9] = 0; it[10] = -1 }))
    }

    // hand_over.py says_goggles3: only a whole, valid answer to this very request that says "E3T ZV902" opens.
    @Test
    fun onlyAGoggles3ReplyOpensTheHandshake() {
        assertEquals("zv902", DumlGate(0x0100).noteIdentityReply(reply("E3T ZV902")))
        assertTrue(identified("E3T ZV902").sends(plan.handshake[0]))
        assertTrue(identified("E3T ZV902\u0000x").sends(plan.handshake[0]))
        for ((text, code) in listOf(
            "E3T ZV901 SIM" to "zv901", "E3T ZV900" to "zv900", "DJI ZV300 N3" to "zv300", "WM260" to null, "" to null,
            "E3T ZV902 ZV901" to null, "e3t zv902" to null, "xx E3T ZV902" to null, "E3T ZV9021" to null,
        )) {
            val gate = DumlGate(0x0100)
            assertEquals(text, code, gate.noteIdentityReply(reply(text)))
            assertFalse(text, gate.identifiedAsZv902)
            for (packet in plan.handshake + plan.enable) assertFalse(text, gate.sends(packet))
        }
        val good = reply("E3T ZV902")
        for ((what, bytes) in mapOf(
            "nothing" to ByteArray(0), "no packet around it" to "E3T ZV902".toByteArray(), "cut" to good.copyOf(good.size - 1),
            "packet checksum" to good.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() },
            "header checksum" to good.copyOf(good.size - 2).let { head ->
                head[3] = (head[3] + 1).toByte() // and a packet checksum that fits: only the header's is wrong
                val crc = Duml.crc16(head)
                head + byteArrayOf(crc.toByte(), (crc shr 8).toByte())
            },
            "sender" to reply("E3T ZV902", sender = 0x1C), "receiver" to reply("E3T ZV902", to = 0x02),
            "sequence" to reply("E3T ZV902", seq = 0x2701), "no response bit" to reply("E3T ZV902", flags = 0),
            "status" to reply("E3T ZV902", status = 1), "command" to reply("E3T ZV902", id = 0x4F),
        )) {
            val gate = DumlGate(0x0100)
            assertNull(what, gate.noteIdentityReply(bytes))
            assertFalse(what, gate.sends(plan.handshake[0]))
        }
        // behind another message of the goggles it still counts
        assertEquals("zv902", DumlGate(0x0100).noteIdentityReply(Duml.makePkt(0x2A, 9, 0x43, hex("0102"), 0, 9, 0x3C) + good))
    }

    // goggles_usb.py _classify: what was said before proves nothing about now.
    @Test
    fun aLaterReplyOfAnotherModelClosesTheGateAgain() {
        for (later in listOf(reply("E3T ZV901"), reply("WM260"), ByteArray(0))) {
            val gate = identified()
            for (packet in plan.handshake) assertTrue(gate.sends(packet))
            assertTrue(gate.noteHandshakeReply(answer("E3T_ZV902")))
            gate.noteIdentityReply(later)
            assertFalse(gate.identifiedAsZv902)
            for (packet in plan.handshake + plan.enable) assertFalse(gate.sends(packet))
            assertFalse(gate.noteHandshakeReply(answer("E3T_ZV902")))
            assertTrue(gate.sends(Duml.identityPkt()))
        }
    }

    // Point 3, rule 2, and goggles_usb.py enable(): the handshake in its order, then the one enable packet, once, and
    // only after the </dji> answer that names a Goggles 3.
    @Test
    fun theEnablePacketWaitsForTheHandshakesAnswer() {
        val gate = identified()
        assertFalse(gate.sends(plan.enable))
        assertFalse(gate.noteHandshakeReply(answer("E3T_ZV902"))) // nothing was asked yet
        assertFalse(gate.sends(plan.enable))
        for (packet in plan.handshake) assertTrue(gate.sends(packet))
        assertFalse(gate.sends(plan.enable)) // all 28 went out, no answer yet
        assertFalse(gate.noteHandshakeReply("<dji id=\"E3T_ZV902\"".toByteArray())) // not whole yet
        assertFalse(gate.sends(plan.enable))
        assertTrue(gate.noteHandshakeReply(answer("E3T_ZV902")))
        assertTrue(gate.sends(plan.enable))
        for (again in 1..1000) assertFalse(gate.sends(plan.enable))
        // the PC program stops the handshake at the answer: one packet and the answer are enough
        val early = identified()
        assertTrue(early.sends(plan.handshake[0]))
        assertTrue(early.noteHandshakeReply(answer("E3T_ZV902")))
        assertTrue(early.sends(plan.enable))
    }

    /** One enable per handshake: the same answer given again opens nothing. */
    @Test
    fun theSameAnswerDoesNotOpenTheEnableTwice() {
        val gate = identified()
        for (packet in plan.handshake) assertTrue(gate.sends(packet))
        assertTrue(gate.noteHandshakeReply(answer("E3T_ZV902")))
        assertTrue(gate.sends(plan.enable))
        for (again in 1..1000) {
            assertFalse(gate.noteHandshakeReply(answer("E3T_ZV902")))
            assertFalse(gate.sends(plan.enable))
        }
        for (packet in plan.handshake) assertTrue(gate.sends(packet))
        assertTrue(gate.noteHandshakeReply(answer("E3T_ZV902")))
        assertTrue(gate.sends(plan.enable))
    }

    /** An enable that is open and not yet sent does not outlive a new identity answer or a handshake begun again. */
    @Test
    fun aNewStartClosesAnOpenEnable() {
        for ((what, start) in listOf<Pair<String, (DumlGate) -> Unit>>(
            "a new identity answer" to { it.noteIdentityReply(reply("E3T ZV902 SIM")); Unit },
            "a handshake begun again" to { assertTrue(it.sends(plan.handshake[0])) },
        )) {
            val gate = identified()
            assertTrue(gate.sends(plan.handshake[0]))
            assertTrue(gate.noteHandshakeReply(answer("E3T_ZV902")))
            start(gate)
            assertFalse(what, gate.sends(plan.enable))
        }
    }

    /** decide is one step under the gate's lock: a second thread waits while somebody holds it. */
    @Test
    fun decideWaitsForTheGatesLock() {
        val gate = identified()
        val other = Thread { gate.decide(plan.handshake[0]) }
        synchronized(gate) {
            other.start()
            while (other.isAlive && other.state != Thread.State.BLOCKED) Thread.yield()
            assertEquals(Thread.State.BLOCKED, other.state)
        }
        other.join()
    }

    // goggles_usb.py enable(): "handshake names another model - service mode refused".
    @Test
    fun aHandshakeAnswerOfAnotherModelClosesTheGate() {
        for (other in listOf(answer("E3T_ZV901"), answer("E3T_ZV902 ZV901"), answer("WM260"), "<dji></dji>".toByteArray(), "</dji> zv902".toByteArray())) {
            val gate = identified()
            assertTrue(gate.sends(plan.handshake[0]))
            assertFalse(gate.noteHandshakeReply(other))
            for (packet in plan.handshake + plan.enable) assertFalse(gate.sends(packet))
        }
    }

    // goggles_usb.py _handshake: packet by packet in the order of the plan, or from the start again.
    @Test
    fun theHandshakeGoesOutInItsOrder() {
        val gate = identified()
        assertFalse(gate.sends(plan.handshake[1]))
        assertTrue(gate.sends(plan.handshake[0]))
        assertFalse(gate.sends(plan.handshake[2]))
        assertTrue(gate.sends(plan.handshake[1]))
        assertFalse(gate.sends(plan.handshake[1]))
        for (round in 1..2) for (packet in plan.handshake) assertTrue(gate.sends(packet))
    }

    // Exactly the plan's bytes: the same command with another payload, sequence, flag or target is another packet.
    @Test
    fun afterZv902OnlyThePlansBytesAreAllowed() {
        val gate = identified()
        for (packet in plan.handshake) {
            for (at in packet.indices) {
                val other = packet.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }
                assertFalse(gate.sends(other))
                if (at in 4 until packet.size - 2) {
                    val framed = Duml.frame(other.copyOfRange(4, other.size - 2))
                    if (plan.handshake.none { it.contentEquals(framed) }) assertFalse(gate.sends(framed))
                }
            }
            assertFalse(gate.sends(packet + plan.enable))
            assertTrue(gate.sends(packet))
        }
        assertTrue(gate.noteHandshakeReply(answer("E3T_ZV902")))
        for (other in listOf(
            Duml.makePkt(Duml.WMS, 0x07, 0x64, hex("00"), 0x40, 0x2711), Duml.makePkt(Duml.WMS, 0x07, 0x64, hex("01"), 0x40, 0x2712),
            Duml.makePkt(Duml.WMS, 0x07, 0x64, hex("01"), 0x00, 0x2711), Duml.makePkt(0x3C, 0x07, 0x64, hex("01"), 0x40, 0x2711),
            Duml.makePkt(Duml.WMS, 0x07, 0x65, hex("01"), 0x40, 0x2712), plan.enable + plan.enable,
        )) {
            assertFalse(gate.sends(other))
        }
        // ... and so is the identity request itself (it is not part of the plan).
        assertFalse(gate.sends(Duml.identityPkt()))
        assertTrue(gate.sends(plan.enable))
    }

    // Point 3, rule 3: partial packets and bytes that do not parse are refused, in either state.
    @Test
    fun partialAndUnparseablePacketsAreRefused() {
        for (gate in listOf(DumlGate(0x0100), identified())) {
            assertFalse(gate.sends(ByteArray(0)))
            assertFalse(gate.sends(hex("550e")))
            assertFalse(gate.sends(ByteArray(16) { 0xAA.toByte() }))
        }
    }

    // Point 4: the developer-only 0x60-0x6F scan is not ported - no packet with cmd_set 0x07 and a
    // cmd_id from 0x60 to 0x6F other than 0x64 is built by the named builders, and the gate refuses
    // any that the generic builder makes, before and after identification.
    @Test
    fun noPublicFunctionBuildsOtherWmsScanPackets() {
        assertEquals(0x07 to 0x64, Duml.pktKind(Duml.adbEnablePkt()))
        for (p in plan.handshake + plan.enable) {
            val kind = Duml.pktKind(p)!!
            if (kind.first == Duml.CMDSET_WMS) assertEquals(0x64, kind.second)
        }
        for (gate in listOf(DumlGate(0x0100), identified())) {
            for (cmdId in 0x60..0x6F) {
                if (cmdId == 0x64) continue
                val pkt = Duml.makePkt(Duml.WMS, Duml.CMDSET_WMS, cmdId, hex("01"), 0x40, 0x2712)
                assertEquals(Duml.CMDSET_WMS to cmdId, Duml.pktKind(pkt))
                assertFalse("the gate must reject 0x07/%02X".format(cmdId), gate.sends(pkt))
            }
        }
    }

    // The refusal texts name the packet that was refused.
    @Test
    fun theRefusalSaysWhatItRefused() {
        for (gate in listOf(DumlGate(0x0100), identified())) {
            val text = gate.reason(Duml.makePkt(Duml.WMS, 0x07, 0x65, hex("01"), 0x40, 0x2712))
            assertTrue(text, "cmd_set 07 cmd_id 65" in text && "%" !in text)
        }
    }

    // A verdict is about the bytes that were looked at: nobody can swap them for others afterwards.
    @Test
    fun theVerdictHoldsACopy() {
        val mine = Duml.identityPkt()
        val verdict = DumlGate(0x0100).decide(mine) as Verdict.Send
        plan.enable.copyInto(mine)
        plan.enable.copyInto(verdict.packet)
        assertArrayEquals(Duml.identityPkt(), verdict.packet)
    }

    // duml.py asserts the known enable packet at import; here the object that builds every packet does not load.
    @Test
    fun theSelfCheckRefusesAnyOtherEnablePacket() {
        Duml.selfCheck(hex("550e04662a1b112740076401349d"))
        for (at in 0 until 14) {
            val other = Duml.adbEnablePkt().also { it[at] = (it[at].toInt() xor 1).toByte() }
            assertThrows(IllegalArgumentException::class.java) { Duml.selfCheck(other) }
        }
    }
}
