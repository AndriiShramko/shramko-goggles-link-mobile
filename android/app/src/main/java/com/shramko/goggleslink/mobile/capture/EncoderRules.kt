/* Shramko Goggles Link for Android: the encoder rules of issue #9 (AGPL-3.0-or-later).
 * Part of the Shramko Goggles Link family; independent project, not made or endorsed by DJI. */
package com.shramko.goggleslink.mobile.capture

/**
 * The encoder rules of issue #9 (stage M2.3) that are pure numbers, with no Android types,
 * so they are tested on the JVM like the rest of the capture logic: the fixed 1920x1080
 * output the goggles' panel needs and the Integra route's frame cap.
 */

/**
 * The encoder's fixed output size: the goggles' panel has no scaler, so the stream is
 * always exactly 1920x1080 (the main project's docs/ARCHITECTURE.md "Encoder
 * requirements", issue #9). The phone's screen is scaled or padded into this frame.
 */
const val ENCODER_WIDTH = 1920
const val ENCODER_HEIGHT = 1080

/**
 * The Integra / Goggles 2 Virtual Flight route's hard frame cap, in bytes — the main
 * project's `MAX_FRAME_BYTES` in orchestrator/bridge_goggles2.py, never raised: a frame
 * over it left the goggles' screen black until a power cycle (issue #9).
 */
const val INTEGRA_MAX_FRAME_BYTES = 56_000

/**
 * The VBV buffer size in bits that keeps one frame under [INTEGRA_MAX_FRAME_BYTES] — the
 * main project's `MAX_VBV_BITS` (`MAX_FRAME_BYTES * 8`, issue #9). This is what keeps even
 * a keyframe under the cap; the bitrate ceiling below only bounds the average.
 */
const val INTEGRA_VBV_BITS = INTEGRA_MAX_FRAME_BYTES * 8

/** Whether an access unit of [sizeBytes] bytes fits the Integra route's frame cap. */
fun fitsIntegraFrameCap(sizeBytes: Int): Boolean = sizeBytes <= INTEGRA_MAX_FRAME_BYTES

/**
 * The bitrate ceiling (bits per second) for [frameRate] frames per second on the Integra
 * route: no frame may exceed [INTEGRA_MAX_FRAME_BYTES] bytes, so the average bitrate may
 * not exceed the cap times the frame rate. The encoder is also given the VBV buffer
 * [INTEGRA_VBV_BITS], which is what keeps even a keyframe under the cap.
 */
fun integraBitrateCeilingBps(frameRate: Int): Int =
    if (frameRate > 0) INTEGRA_MAX_FRAME_BYTES * 8 * frameRate else 0

/**
 * The bitrate the app asks the encoder for: the user's [desiredBps], clamped to the
 * Integra route's ceiling for [frameRate] so the average stays under the frame cap
 * (issue #9: "a bitrate setting with a ceiling").
 */
fun clampIntegraBitrateBps(desiredBps: Int, frameRate: Int): Int {
    val ceiling = integraBitrateCeilingBps(frameRate)
    return if (ceiling > 0) minOf(desiredBps, ceiling) else desiredBps
}

/** Where the phone's screen is drawn inside the encoder's fixed 1920x1080 frame. */
data class ScreenFit(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * Fit a [srcWidth]x[srcHeight] phone screen into the encoder's fixed [ENCODER_WIDTH]x
 * [ENCODER_HEIGHT] frame, centred and preserving its aspect ratio; the leftover is padded
 * (issue #9: "scale or pad the phone screen"). A 16:9 screen fills the frame exactly; a
 * taller or wider screen is pillar- or letter-boxed so nothing is stretched.
 */
fun fitScreenToEncoder(srcWidth: Int, srcHeight: Int): ScreenFit {
    require(srcWidth > 0 && srcHeight > 0) { "the screen must have a size" }
    val scale = minOf(ENCODER_WIDTH.toFloat() / srcWidth, ENCODER_HEIGHT.toFloat() / srcHeight)
    val w = (srcWidth * scale).toInt()
    val h = (srcHeight * scale).toInt()
    return ScreenFit(
        left = (ENCODER_WIDTH - w) / 2,
        top = (ENCODER_HEIGHT - h) / 2,
        width = w,
        height = h,
    )
}