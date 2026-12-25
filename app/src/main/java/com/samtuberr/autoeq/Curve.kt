package com.samtuberr.autoeq

import kotlin.math.ln

/** Centre frequencies, in Hz, of the sliders shown to the user. */
val BAND_CENTERS = floatArrayOf(60f, 150f, 400f, 1000f, 2400f, 6000f, 14000f)

const val MAX_GAIN_DB = 12f

data class Curve(val enabled: Boolean, val gains: List<Float>) {
    init { require(gains.size == BAND_CENTERS.size) }

    /** Cut applied before the bands so that boosted bands do not clip. */
    val preampDb: Float get() = -maxOf(0f, gains.max())

    /** Gain at any frequency, interpolated on a log scale; the ends are held flat. */
    fun gainAt(hz: Float): Float {
        if (hz <= BAND_CENTERS.first()) return gains.first()
        if (hz >= BAND_CENTERS.last()) return gains.last()
        val hi = BAND_CENTERS.indexOfFirst { it >= hz }
        val lo = hi - 1
        val t = ln(hz / BAND_CENTERS[lo]) / ln(BAND_CENTERS[hi] / BAND_CENTERS[lo])
        return gains[lo] + (gains[hi] - gains[lo]) * t
    }

    fun encode(): String = "$enabled;" + gains.joinToString(",")

    companion object {
        fun decode(text: String?): Curve? = runCatching {
            val (on, gains) = text!!.split(";")
            val values = gains.split(",").map { it.toFloat() }
            require(values.all { it.isFinite() })
            Curve(on.toBooleanStrict(), values.map { it.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB) })
        }.getOrNull()
    }
}

val PRESETS: Map<String, List<Float>> = linkedMapOf(
    "Flat" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f),
    // Kick weight, scooped low-mid mud, then guitar bite and kick-drum click.
    "Death metal" to listOf(5f, 2f, -4f, -2f, 3f, 5f, 2f),
    "Bass" to listOf(7f, 5f, 1f, 0f, 0f, 1f, 2f),
    "Voice" to listOf(-8f, -4f, 0f, 3f, 5f, 2f, -3f),
    "Treble" to listOf(-1f, 0f, 0f, 0f, 2f, 5f, 6f),
    "V-shape" to listOf(6f, 3f, -1f, -2f, 0f, 4f, 5f),
)

fun defaultCurve(context: SoundContext) = Curve(
    enabled = true,
    gains = PRESETS.getValue(
        when (context) {
            SoundContext.CALL -> "Voice"
            SoundContext.SPOTIFY -> "Death metal"
            SoundContext.MEDIA -> "Flat"
        }
    ),
)
