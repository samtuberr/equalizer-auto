package com.samtuberr.autoeq

import android.content.Context
import android.content.SharedPreferences

class Settings(context: Context) {
    val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("autoeq", Context.MODE_PRIVATE)

    /** Whether the user wants the watcher running, including after a reboot. */
    var running: Boolean
        get() = prefs.getBoolean("running", false)
        set(v) = prefs.edit().putBoolean("running", v).apply()

    /** false: one effect on the whole output mix. true: attach to sessions that apps announce. */
    var perSession: Boolean
        get() = prefs.getBoolean(KEY_PER_SESSION, false)
        set(v) = prefs.edit().putBoolean(KEY_PER_SESSION, v).apply()

    fun curve(context: SoundContext): Curve =
        Curve.decode(prefs.getString("curve_${context.name}", null)) ?: defaultCurve(context)

    fun setCurve(context: SoundContext, curve: Curve) =
        prefs.edit().putString("curve_${context.name}", curve.encode()).apply()

    companion object { const val KEY_PER_SESSION = "perSession" }
}
