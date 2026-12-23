/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * One test per send rule of docs/tasks/g3-duml-kotlin.md points 3, 4 and 5. Each test is shown
 * failing when its rule is removed from DumlGate (the PR describes how that was checked).
 */
package org.shramko.goggleslink.duml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DumlGateTest {
    private fun hex(s: String): ByteArray =
        if (s.isEmpty()) ByteArray(0) else s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    // Point 5: the tinkglass check is pure logic - bcdDevice 0x0540 refuses before the first packet.
    @Test
    fun tinkglassModeRefusesBeforeTheFirstPacket() {
        val tinkglass = DumlGate(DumlGate.TINKGLASS_MODE_BCD)
        assertTrue(tinkglass.tinkglassMode)
        assertTrue(tinkglass.decide(Duml.identityPkt()) is Verdict.Refuse)
        // A device that is not in tinkglass' USB mode is not stopped by this rule.
        assertTrue(DumlGate(0x0100).decide(Duml.identityPkt()) is Verdict.Send)
    }

    // Point 3, rule 1: a device not yet identified as zv902 gets only the identity request 00/ff.
    @Test
    fun beforeZv902OnlyTheIdentityRequestIsAllowed() {
        val gate = DumlGate(0x0100)
        assertTrue(gate.decide(Duml.identityPkt()) is Verdict.Send)
        // another command id (the enable packet) is refused before a zv902 reply ...
        assertTrue(gate.decide(Duml.adbEnablePkt()) is Verdict.Refuse)
        // ... as is a handshake packet ...
        assertTrue(gate.decide(Duml.enablePlan().handshake[0]) is Verdict.Refuse)
        // ... and an identity-kind packet aimed at another target.
        val wrongTarget = Duml.makePkt(Duml.WMS, 0x00, 0xFF, hex("00"), 0x40, 0x2700)
        assertTrue(gate.decide(wrongTarget) is Verdict.Refuse)
    }

    // Point 3, rule 2: after a zv902 reply only the handshake and the single 0x07/0x64 enable go out.
    @Test
    fun afterZv902OnlyTheHandshakeAndEnableAreAllowed() {
        val gate = DumlGate(0x0100)
        gate.noteIdentityReply("zv902")
        assertTrue(gate.identifiedAsZv902)
        val plan = Duml.enablePlan()
        assertTrue(gate.decide(plan.enable) is Verdict.Send)
        for (hs in plan.handshake) assertTrue(gate.decide(hs) is Verdict.Send)
        // another command id is refused even after identification ...
        val otherCmdId = Duml.makePkt(Duml.WMS, Duml.CMDSET_WMS, 0x65, hex("01"), 0x40, 0x2712)
        assertTrue(gate.decide(otherCmdId) is Verdict.Refuse)
        // ... and so is the identity request itself (it is not part of the plan).
        assertTrue(gate.decide(Duml.identityPkt()) is Verdict.Refuse)
    }

    // Point 3, rule 3: partial packets and bytes that do not parse are refused, in either state.
    @Test
    fun partialAndUnparseablePacketsAreRefused() {
        val gate = DumlGate(0x0100)
        assertTrue(gate.decide(hex("550e")) is Verdict.Refuse)
        assertTrue(gate.decide(ByteArray(16) { 0xAA.toByte() }) is Verdict.Refuse)
        gate.noteIdentityReply("zv902")
        assertTrue(gate.decide(hex("550e")) is Verdict.Refuse)
    }

    // Point 4: the developer-only 0x60-0x6F scan is not ported - no packet with cmd_set 0x07 and a
    // cmd_id from 0x60 to 0x6F other than 0x64 is built by the named builders, and the gate refuses
    // any that the generic builder makes, before and after identification.
    @Test
    fun noPublicFunctionBuildsOtherWmsScanPackets() {
        assertEquals(0x07 to 0x64, Duml.pktKind(Duml.adbEnablePkt()))
        val plan = Duml.enablePlan()
        for (p in plan.handshake + plan.enable) {
            val kind = Duml.pktKind(p)!!
            if (kind.first == Duml.CMDSET_WMS) assertEquals(0x64, kind.second)
        }
        for (identified in listOf(false, true)) {
            val gate = DumlGate(0x0100)
            if (identified) gate.noteIdentityReply("zv902")
            for (cmdId in 0x60..0x6F) {
                if (cmdId == 0x64) continue
                val pkt = Duml.makePkt(Duml.WMS, Duml.CMDSET_WMS, cmdId, hex("01"), 0x40, 0x2712)
                assertEquals(Duml.CMDSET_WMS to cmdId, Duml.pktKind(pkt))
                assertTrue(
                    "the gate must reject 0x07/%02X".format(cmdId),
                    gate.decide(pkt) is Verdict.Refuse,
                )
            }
        }
    }
}