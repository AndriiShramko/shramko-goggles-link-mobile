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
 * requirements", issue #9). Android scales and pads the phone's screen into this frame.
 */
const val ENCODER_WIDTH = 1920
const val ENCODER_HEIGHT = 1080

/**
 * The Integra / Goggles 2 Virtual Flight route's hard frame cap, in bytes — the main
 * project's `MAX_FRAME_BYTES` in orchestrator/bridge_goggles2.py, never raised: a picture
 * over it left the goggles' screen black until they were switched off and on (issue #9).
 *
 * Nothing in the encoder keeps a picture under it. The PC program limits every picture with
 * a VBV buffer; Android has no key for one, and the bitrate below only bounds the average.
 * Whatever sends to an Integra has to look at every picture ([fitsIntegraFrameCap]) and
 * leave out one that is too large.
 */
const val INTEGRA_MAX_FRAME_BYTES = 56_000

/** Whether an access unit of [sizeBytes] bytes fits the Integra route's frame cap. */
fun fitsIntegraFrameCap(sizeBytes: Int): Boolean = sizeBytes <= INTEGRA_MAX_FRAME_BYTES

/**
 * The highest average bitrate (bits per second) at which [frameRate] pictures of
 * [INTEGRA_MAX_FRAME_BYTES] each fit into a second. It is a limit for the average only:
 * a keyframe is much larger than the pictures between keyframes and can go over the cap at
 * any bitrate.
 */
fun integraBitrateCeilingBps(frameRate: Int): Int =
    if (frameRate > 0) INTEGRA_MAX_FRAME_BYTES * 8 * frameRate else 0

/**
 * The bitrate the app asks the encoder for: the user's [desiredBps], clamped to the
 * Integra route's ceiling for [frameRate] (issue #9: "a bitrate setting with a ceiling").
 * It does not keep a single picture under the frame cap.
 */
fun clampIntegraBitrateBps(desiredBps: Int, frameRate: Int): Int {
    val ceiling = integraBitrateCeilingBps(frameRate)
    return if (ceiling > 0) minOf(desiredBps, ceiling) else desiredBps
}
