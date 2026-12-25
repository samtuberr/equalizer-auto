package com.samtuberr.autoeq

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer

/** One equalizer attached to one audio session (0 = the whole output mix). */
class EqEffect private constructor(
    val name: String,
    private val effect: AudioEffect,
    private val setCurve: (Curve) -> Unit,
) {
    /** False if another equalizer app has taken priority over us. */
    val hasControl: Boolean get() = runCatching { effect.hasControl() }.getOrDefault(false)

    /** Throws if the platform rejects the change. */
    fun apply(curve: Curve?) {
        if (curve != null && curve.enabled) {
            setCurve(curve)
            check(effect.setEnabled(true) == AudioEffect.SUCCESS) { "$name could not be enabled" }
        } else {
            effect.setEnabled(false)
        }
    }

    fun release() { runCatching { effect.release() } }

    companion object {
        private const val PRIORITY = 100

        /** DynamicsProcessing when the phone has it, otherwise the classic Equalizer. */
        fun attach(session: Int): Result<EqEffect> =
            runCatching { dynamics(session) }.recoverCatching { first ->
                runCatching { classic(session) }.getOrElse { it.addSuppressed(first); throw it }
            }

        private fun dynamics(session: Int): EqEffect {
            val bands = BAND_CENTERS.size
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, true, bands, false, 0, false, 0, true,
            ).build()
            val dp = DynamicsProcessing(PRIORITY, session, config)
            return EqEffect("DynamicsProcessing", dp) { curve ->
                dp.setInputGainAllChannelsTo(curve.preampDb)
                for (i in 0 until bands) {
                    // A band is defined by its upper edge: the geometric mean of two centres.
                    val edge = if (i == bands - 1) 20_000f
                    else kotlin.math.sqrt(BAND_CENTERS[i] * BAND_CENTERS[i + 1])
                    dp.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, edge, curve.gains[i]))
                }
            }
        }

        private fun classic(session: Int): EqEffect {
            val eq = Equalizer(PRIORITY, session)
            val (min, max) = eq.bandLevelRange.let { it[0].toInt() to it[1].toInt() }
            return EqEffect("Equalizer", eq) { curve ->
                for (b in 0 until eq.numberOfBands) {
                    val hz = eq.getCenterFreq(b.toShort()) / 1000f // reported in milliHz
                    val db = curve.gainAt(hz) + curve.preampDb
                    eq.setBandLevel(b.toShort(), (db * 100).toInt().coerceIn(min, max).toShort())
                }
            }
        }
    }
}
