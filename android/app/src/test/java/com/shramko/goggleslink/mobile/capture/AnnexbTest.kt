/* Shramko Goggles Link for Android: the Annex-B stream logic unit tests (AGPL-3.0-or-later). */
package com.shramko.goggleslink.mobile.capture

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The H.264 Annex-B logic of issue #9, tested on the JVM with hand-built byte streams —
 * no phone and no goggles, as the task asks. The AUD the app inserts, the slice counting
 * and the access-unit cuts are covered here.
 */
class AnnexbTest {

    // A NAL unit behind a 4-byte start code, as the parameter sets and the AUD are written.
    private fun nal4(header: Int, vararg payload: Int): ByteArray =
        byteArrayOf(0, 0, 0, 1, header.toByte()) + payload.map { it.toByte() }.toByteArray()

    // A NAL unit behind a 3-byte start code, as the slices and the IDR are written.
    private fun nal3(header: Int, vararg payload: Int): ByteArray =
        byteArrayOf(0, 0, 1, header.toByte()) + payload.map { it.toByte() }.toByteArray()

    private val sps = nal4(0x67, 0x64, 0x00, 0x0b)
    private val pps = nal4(0x68, 0xef, 0x0f)
    private val idr = nal3(0x65, 0x88)
    private val slice = nal3(0x41, 0x9a)

    @Test
    fun `the AUD is the bytes the issue names`() {
        assertArrayEquals(byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x09, 0xF0.toByte()), AUD)
    }

    @Test
    fun `nalType reads the low 5 bits of the header byte`() {
        assertEquals(NAL_AUD, nalType(0x09))
        assertEquals(NAL_SPS, nalType(0x67))
        assertEquals(NAL_PPS, nalType(0x68))
        assertEquals(NAL_IDR, nalType(0x65))
        assertEquals(NAL_SLICE_NON_IDR, nalType(0x41))
    }

    @Test
    fun `nalTypes lists the types in stream order, 3- and 4-byte start codes alike`() {
        val stream = AUD + sps + pps + idr
        assertEquals(listOf(NAL_AUD, NAL_SPS, NAL_PPS, NAL_IDR), nalTypes(stream))
    }

    @Test
    fun `countSlices counts only the slice NALs of a picture`() {
        // A keyframe access unit holds SPS, PPS and one IDR: one slice, not three NALs.
        assertEquals(1, countSlices(sps + pps + idr))
        // A picture the encoder split into two slices is counted as two.
        assertEquals(2, countSlices(slice + slice))
        // Parameter sets alone are not slices.
        assertEquals(0, countSlices(sps + pps))
    }

    @Test
    fun `withAud puts the AUD in front of the access unit`() {
        val au = withAud(idr)
        assertTrue(startsWithAud(au))
        assertArrayEquals(AUD + idr, au)
    }

    @Test
    fun `startsWithAud is false without the AUD`() {
        assertFalse(startsWithAud(sps + pps + idr))
        assertFalse(startsWithAud(ByteArray(0)))
    }

    @Test
    fun `recordStream puts one AUD before every access unit`() {
        val stream = recordStream(listOf(sps + pps + idr, slice, slice + slice))
        val units = splitRecordedAccessUnits(stream)
        assertEquals(3, units.size)
        for (au in units) {
            assertTrue("every access unit starts with the AUD", startsWithAud(au))
        }
        // The pictures keep their slices: 1, 1 and 2.
        assertEquals(listOf(1, 1, 2), units.map { countSlices(it) })
    }

    @Test
    fun `splitRecordedAccessUnits cuts a recorded stream at its AUDs`() {
        val stream = recordStream(listOf(idr, slice, slice))
        assertEquals(3, splitRecordedAccessUnits(stream).size)
    }

    @Test
    fun `multiSliceAccessUnits finds the pictures the phone split into slices`() {
        // The first picture is one slice, the second the phone split into two: only the
        // second breaks the goggles' one-slice-per-picture rule and is reported.
        val stream = recordStream(listOf(idr, slice + slice))
        val multi = multiSliceAccessUnits(stream)
        assertEquals(1, multi.size)
        assertEquals(2, countSlices(multi[0]))
    }

    @Test
    fun `a stream of single-slice pictures reports nothing`() {
        val stream = recordStream(listOf(sps + pps + idr, slice, slice))
        assertTrue(multiSliceAccessUnits(stream).isEmpty())
    }

    @Test
    fun `a clean recording meets every byte-level rule`() {
        // The app inserts the AUD, the keyframe carries its SPS and PPS, one slice each.
        val stream = recordStream(listOf(sps + pps + idr, slice))
        assertTrue(unmetRuleNumbers(stream).isEmpty())
    }

    @Test
    fun `a picture split into slices reports the one-slice rule broken`() {
        // A clean keyframe plus a picture the phone split into two slices: only the
        // one-slice rule (6) is broken, so the report carries just that number.
        val stream = recordStream(listOf(sps + pps + idr, slice + slice))
        assertEquals(listOf(NAL_RULE_ONE_SLICE), unmetRuleNumbers(stream))
    }

    @Test
    fun `a keyframe without its parameter sets reports the SPS-PPS rule broken`() {
        // An IDR alone: the encoder did not prepend SPS and PPS, so rule 4 is broken.
        val stream = recordStream(listOf(idr))
        assertEquals(listOf(NAL_RULE_SPS_PPS), unmetRuleNumbers(stream))
    }

    @Test
    fun `parameter sets in a buffer of their own go into the next picture`() {
        // Android's encoder hands SPS and PPS over first, alone. Behind an AUD of their own
        // they would be a picture with no slice and break rule 6 on every phone.
        val stream = recordedPicture(sps + pps, idr) + recordedPicture(null, slice)
        assertArrayEquals(AUD + sps + pps + idr + AUD + slice, stream)
        assertTrue(unmetRuleNumbers(stream).isEmpty())
        assertEquals(listOf(NAL_RULE_ONE_SLICE), unmetRuleNumbers(AUD + sps + pps + AUD + sps + pps + idr))
    }

    @Test
    fun `parameter sets the picture already carries are not written twice`() {
        assertArrayEquals(AUD + sps + pps + idr, recordedPicture(sps + pps, sps + pps + idr))
    }

    @Test
    fun `an AUD the encoder wrote itself is not doubled`() {
        assertArrayEquals(AUD + sps + pps + idr, recordedPicture(null, AUD + sps + pps + idr))
        // The same with a 3-byte start code behind the encoder's AUD, and with separate parameter sets.
        assertArrayEquals(AUD + slice, recordedPicture(null, AUD + slice))
        assertArrayEquals(AUD + sps + pps + idr, recordedPicture(sps + pps, AUD + idr))
    }
}
