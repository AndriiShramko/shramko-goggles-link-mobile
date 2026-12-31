/* Shramko Goggles Link for Android: the encoder rules unit tests (AGPL-3.0-or-later). */
package com.shramko.goggleslink.mobile.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The encoder rules of issue #9, tested on the JVM — no phone and no goggles, as the task
 * asks. The Integra route's frame cap and the bitrate ceiling are covered here.
 */
class EncoderRulesTest {

    @Test
    fun `the Integra frame cap is the main project's 56000 bytes`() {
        assertEquals(56_000, INTEGRA_MAX_FRAME_BYTES)
    }

    @Test
    fun `a frame at the cap fits and one byte over does not`() {
        assertTrue(fitsIntegraFrameCap(INTEGRA_MAX_FRAME_BYTES))
        assertTrue(fitsIntegraFrameCap(0))
        assertFalse(fitsIntegraFrameCap(INTEGRA_MAX_FRAME_BYTES + 1))
    }

    @Test
    fun `the bitrate ceiling is the frame cap times the frame rate`() {
        // 56000 bytes * 8 bits * 30 frames = 13 440 000 bits per second.
        assertEquals(13_440_000, integraBitrateCeilingBps(30))
        assertEquals(0, integraBitrateCeilingBps(0))
    }

    @Test
    fun `a bitrate under the ceiling is kept and one over is clamped to it`() {
        // The user's 8 Mbit/s setting is under the 30 fps ceiling, so it is kept.
        assertEquals(8_000_000, clampIntegraBitrateBps(8_000_000, 30))
        // A 20 Mbit/s setting is over the ceiling, so it is clamped down to it.
        assertEquals(13_440_000, clampIntegraBitrateBps(20_000_000, 30))
    }
}
