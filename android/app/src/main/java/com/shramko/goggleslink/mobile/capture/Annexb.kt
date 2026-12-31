/* Shramko Goggles Link for Android: the H.264 Annex-B stream logic (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile.capture

import java.io.ByteArrayOutputStream

/**
 * The H.264 Annex-B byte-stream logic of issue #9 (stage M2.3), as pure Kotlin with no
 * Android types, so it is tested on the JVM like the goggles pick (#10).
 *
 * The NAL splitting follows the main project's `eyepiece-pc/annexb.py` (Shramko Goggles
 * Link, AGPL-3.0-or-later, itself adapted from Ammaar-Alam/goggles-bridge
 * goggles_bridge/annexb.py, GPL-3.0): a stream is a run of NAL units, each behind a start
 * code, and an access unit is cut at the next access unit delimiter (AUD, NAL type 9).
 * No code is copied verbatim; the rule is re-written from the Annex-B description.
 */

/** The NAL unit types the goggles' rules read — the low 5 bits of the NAL header byte. */
const val NAL_SLICE_NON_IDR = 1
const val NAL_IDR = 5
const val NAL_SEI = 6
const val NAL_SPS = 7
const val NAL_PPS = 8
const val NAL_AUD = 9

/**
 * The access unit delimiter the app puts in front of every access unit (issue #9): a
 * 4-byte start code, the NAL header byte `0x09` (nal_unit_type 9) and the payload byte
 * the issue names. Android's encoder does not promise an AUD, so the app inserts one
 * itself; the checker (`tools/check_h264.py`, rule 3) accepts any NAL of type 9 here.
 */
val AUD: ByteArray = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x09, 0xF0.toByte())

/** The NAL unit type of a NAL header byte: its low 5 bits. */
fun nalType(headerByte: Byte): Int = headerByte.toInt() and 0x1F

/**
 * The offset of the NAL header byte behind each start code in [data] — a 4-byte start
 * code `00 00 00 01` or a 3-byte one `00 00 01`, as the main project's annexb.py finds
 * them. The header byte is the one right after the start code.
 */
fun nalHeaderOffsets(data: ByteArray): List<Int> {
    val headers = mutableListOf<Int>()
    var i = 0
    while (i + 2 < data.size) {
        if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
            when {
                data[i + 2] == 1.toByte() -> {
                    headers.add(i + 3)          // 3-byte start code 00 00 01
                    i += 3
                    continue
                }
                i + 3 < data.size && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> {
                    headers.add(i + 4)          // 4-byte start code 00 00 00 01
                    i += 4
                    continue
                }
            }
        }
        i++
    }
    return headers
}

/**
 * The NAL unit types in an Annex-B byte stream, in order — the main project's annexb.py
 * `nal_types`. Each start code's header byte gives one type.
 */
fun nalTypes(data: ByteArray): List<Int> =
    nalHeaderOffsets(data).mapNotNull { if (it < data.size) nalType(data[it]) else null }

/**
 * The number of slice NAL units (types 1..5) in one access unit — the main project's
 * annexb.py `vcl_count`. The goggles' rule is one slice per picture; Android has no
 * encoder key for one slice per frame, so the app counts the slices and reports the
 * pictures that break the rule rather than preventing them (issue #9).
 */
fun countSlices(accessUnit: ByteArray): Int = nalTypes(accessUnit).count { it in 1..5 }

/** Whether [accessUnit] starts with the AUD the app inserts (NAL type 9). */
fun startsWithAud(accessUnit: ByteArray): Boolean =
    accessUnit.size >= AUD.size && accessUnit.copyOfRange(0, AUD.size).contentEquals(AUD)

/**
 * One access unit with the AUD ([AUD]) in front of it. The app encodes with MediaCodec
 * and writes this for every picture, because Android does not promise an AUD (issue #9).
 */
fun withAud(accessUnit: ByteArray): ByteArray = AUD + accessUnit

/**
 * One picture as it goes into the recording: exactly one AUD, then the encoder's SPS and
 * PPS when it handed them over in a buffer of their own ([parameterSets]) and the picture
 * does not carry them, then the picture. Written on their own behind an AUD, the parameter
 * sets would count as a picture with no slice, and every phone would be told that its
 * encoder breaks the one-slice rule. An AUD the encoder already wrote is replaced, not
 * doubled, for the same reason.
 */
fun recordedPicture(parameterSets: ByteArray?, accessUnit: ByteArray): ByteArray {
    val headers = nalHeaderOffsets(accessUnit)
    var from = 0
    if (nalTypes(accessUnit).firstOrNull() == NAL_AUD && headers.size > 1) {
        val next = headers[1]
        from = if (accessUnit[next - 4] == 0.toByte()) next - 4 else next - 3
    }
    val picture = accessUnit.copyOfRange(from, accessUnit.size)
    val missing = if (parameterSets != null && NAL_SPS !in nalTypes(picture)) parameterSets else ByteArray(0)
    return AUD + missing + picture
}

/**
 * The recorded stream: every access unit the encoder handed over, each with the AUD the
 * app inserts in front of it (issue #9). The checker's rule 3 — every access unit starts
 * with an AUD — then holds for the whole file.
 */
fun recordStream(accessUnits: List<ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    for (au in accessUnits) {
        out.write(AUD)
        out.write(au)
    }
    return out.toByteArray()
}

/**
 * The access units of a stream the app recorded with [recordStream], cut at its AUDs —
 * each cut is one picture, because the app put one AUD in front of each. The app inspects
 * every one of them to report the rules a phone's encoder does not meet (issue #9).
 */
fun splitRecordedAccessUnits(stream: ByteArray): List<ByteArray> {
    val audOffsets = nalHeaderOffsets(stream).filter { nalType(stream[it]) == NAL_AUD }
    if (audOffsets.isEmpty()) return emptyList()
    val units = mutableListOf<ByteArray>()
    for (idx in audOffsets.indices) {
        val from = maxOf(0, audOffsets[idx] - 4)   // the 4-byte start code in front of the AUD
        val to = if (idx + 1 < audOffsets.size) maxOf(0, audOffsets[idx + 1] - 4) else stream.size
        if (to > from) units.add(stream.copyOfRange(from, to))
    }
    return units
}

/**
 * The access units of a recorded stream that hold more than one slice — the pictures that
 * break the goggles' "one slice per picture" rule. Android has no encoder key for one
 * slice per frame, so the app reports these on the Connect screen and in the PR rather
 * than silently sending them (issue #9).
 */
fun multiSliceAccessUnits(stream: ByteArray): List<ByteArray> =
    splitRecordedAccessUnits(stream).filter { countSlices(it) > 1 }

/**
 * The rule numbers a recorded stream breaks, checked from its bytes alone — the same
 * numbers `tools/check_h264.py` uses: 3 (every access unit starts with an AUD), 4 (every
 * keyframe carries its SPS and PPS) and 6 (one slice per picture). The app reports these
 * after a test recording, because Android has no encoder key for one slice per frame and
 * does not promise an AUD, and a phone whose encoder does not prepend SPS+PPS to keyframes
 * breaks rule 4 too (issue #9). Rules 2 and 5 (the exact size, the reference frames and
 * the B-frames) need the checker's ffprobe, so they are checked on a computer, not here.
 */
fun unmetRuleNumbers(stream: ByteArray): List<Int> {
    val units = splitRecordedAccessUnits(stream)
    if (units.isEmpty()) return listOf(NAL_RULE_AUD)
    val unmet = sortedSetOf<Int>()
    for (au in units) {
        if (!startsWithAud(au)) unmet.add(NAL_RULE_AUD)
        val types = nalTypes(au)
        if (NAL_IDR in types && !(NAL_SPS in types && NAL_PPS in types)) unmet.add(NAL_RULE_SPS_PPS)
        if (types.count { it in 1..5 } != 1) unmet.add(NAL_RULE_ONE_SLICE)
    }
    return unmet.toList()
}

/** The rule numbers [unmetRuleNumbers] reports, as `tools/check_h264.py` numbers them. */
const val NAL_RULE_AUD = 3
const val NAL_RULE_SPS_PPS = 4
const val NAL_RULE_ONE_SLICE = 6