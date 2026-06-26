package com.stormer.volumebooster

import android.content.Context

/** Simple persisted settings shared between the UI and the service. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("booster", Context.MODE_PRIVATE)

    var boost: Int
        get() = sp.getInt("boost", 600)
        set(v) = sp.edit().putInt("boost", v).apply()

    var bass: Int
        get() = sp.getInt("bass", 0)
        set(v) = sp.edit().putInt("bass", v).apply()

    var virtualizer: Int
        get() = sp.getInt("virt", 0)
        set(v) = sp.edit().putInt("virt", v).apply()

    var reverb: Short
        get() = sp.getInt("reverb", 0).toShort()
        set(v) = sp.edit().putInt("reverb", v.toInt()).apply()

    var eqPreset: Int
        get() = sp.getInt("eqPreset", 0)
        set(v) = sp.edit().putInt("eqPreset", v).apply()

    var eqPresetActive: Boolean
        get() = sp.getBoolean("eqPresetActive", true)
        set(v) = sp.edit().putBoolean("eqPresetActive", v).apply()

    var eqBands: IntArray
        get() = IntArray(AudioEngine.EQ_BANDS) { i -> sp.getInt("eqBand$i", 50) }
        set(v) = sp.edit().apply { v.forEachIndexed { i, p -> putInt("eqBand$i", p) } }.apply()

    fun setEqBand(i: Int, percent: Int) = sp.edit().putInt("eqBand$i", percent).apply()
}
