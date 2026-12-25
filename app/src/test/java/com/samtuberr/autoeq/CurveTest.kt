package com.samtuberr.autoeq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CurveTest {
    private val curve = Curve(true, listOf(6f, 3f, 0f, -2f, 0f, 4f, 5f))

    @Test fun encodeRoundTrips() = assertEquals(curve, Curve.decode(curve.encode()))

    @Test fun badTextIsRejected() {
        listOf(null, "", "true", "true;1,2", "true;1,2,3,4,5,6,x", "true;NaN,0,0,0,0,0,0")
            .forEach { assertNull(it, Curve.decode(it)) }
    }

    @Test fun decodeClampsGain() =
        assertEquals(MAX_GAIN_DB, Curve.decode("true;99,0,0,0,0,0,0")!!.gains[0], 0f)

    @Test fun preampCancelsLargestBoost() {
        assertEquals(-6f, curve.preampDb, 0f)
        assertEquals(0f, Curve(true, List(7) { -3f }).preampDb, 0f)
    }

    @Test fun gainMatchesAtCentresAndInterpolatesBetween() {
        BAND_CENTERS.forEachIndexed { i, hz -> assertEquals(curve.gains[i], curve.gainAt(hz), 1e-4f) }
        assertEquals(4.5f, curve.gainAt(kotlin.math.sqrt(60f * 150f)), 1e-3f)
        assertEquals(6f, curve.gainAt(20f), 0f)
        assertEquals(5f, curve.gainAt(20_000f), 0f)
    }

    @Test fun spotifyStartsOnDeathMetal() =
        assertEquals(Curve(true, PRESETS.getValue("Death metal")), defaultCurve(SoundContext.SPOTIFY))

    @Test fun presetsFitTheBandsAndRange() = PRESETS.values.forEach { gains ->
        assertEquals(BAND_CENTERS.size, gains.size)
        assert(gains.all { it in -MAX_GAIN_DB..MAX_GAIN_DB })
    }
}
