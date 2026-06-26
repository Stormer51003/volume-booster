package com.stormer.volumebooster

import android.media.audiofx.*
import android.util.Log

/**
 * Holds all audio effects attached to the GLOBAL output mix (audio session 0).
 * Every single call is wrapped so a device that rejects an effect can never
 * crash the app — the effect just silently stays inactive.
 *
 * Session 0 = the global output mix. This is how system-wide booster/EQ apps
 * work. It applies to most media playback (including the stock player) but not
 * to DRM-protected streams, and a few manufacturer ROMs disable it.
 */
class AudioEngine {

    companion object {
        private const val TAG = "AudioEngine"
        private const val GLOBAL_SESSION = 0
        const val MAX_BOOST_MB = 2000      // LoudnessEnhancer target gain ceiling we expose
        const val EQ_BANDS = 5
    }

    private var loudness: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null
    private var bass: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null

    var initialized = false
        private set

    // Cached EQ capabilities
    private var eqMinLevel = -1500
    private var eqMaxLevel = 1500
    private var eqNumBands = EQ_BANDS

    fun init() {
        release()
        loudness    = safeCreate("LoudnessEnhancer") { LoudnessEnhancer(GLOBAL_SESSION).apply { enabled = true } }
        equalizer   = safeCreate("Equalizer")        { Equalizer(0, GLOBAL_SESSION).apply { enabled = true } }
        bass        = safeCreate("BassBoost")         { BassBoost(0, GLOBAL_SESSION).apply { enabled = true } }
        virtualizer = safeCreate("Virtualizer")       { Virtualizer(0, GLOBAL_SESSION).apply { enabled = true } }
        reverb      = safeCreate("PresetReverb")      { PresetReverb(0, GLOBAL_SESSION).apply { enabled = false } }

        equalizer?.let {
            runCatching {
                val range = it.bandLevelRange
                eqMinLevel = range[0].toInt()
                eqMaxLevel = range[1].toInt()
                eqNumBands = it.numberOfBands.toInt()
            }
        }
        initialized = true
    }

    private fun <T> safeCreate(name: String, block: () -> T): T? = try {
        block()
    } catch (e: Throwable) {
        Log.w(TAG, "Could not create $name on this device: ${e.message}")
        null
    }

    // ── Setters — all guarded ────────────────────────────────────────────────
    fun setBoost(gainMb: Int) = runCatching {
        loudness?.setTargetGain(gainMb.coerceIn(0, MAX_BOOST_MB))
    }.onFailure { Log.w(TAG, "setBoost failed: ${it.message}") }

    fun setBass(strength0to1000: Int) = runCatching {
        val s = strength0to1000.coerceIn(0, 1000).toShort()
        bass?.takeIf { it.strengthSupported }?.setStrength(s)
    }.onFailure { Log.w(TAG, "setBass failed: ${it.message}") }

    fun setVirtualizer(strength0to1000: Int) = runCatching {
        val s = strength0to1000.coerceIn(0, 1000).toShort()
        virtualizer?.takeIf { it.strengthSupported }?.setStrength(s)
    }.onFailure { Log.w(TAG, "setVirtualizer failed: ${it.message}") }

    fun setReverb(preset: Short) = runCatching {
        reverb?.apply {
            if (preset == PresetReverb.PRESET_NONE) {
                enabled = false
            } else {
                this.preset = preset
                enabled = true
            }
        }
    }.onFailure { Log.w(TAG, "setReverb failed: ${it.message}") }

    /** level is a 0..100 slider value; mapped onto the device's real band range. */
    fun setEqBandPercent(band: Int, percent: Int) = runCatching {
        val eq = equalizer ?: return@runCatching
        if (band >= eqNumBands) return@runCatching
        // percent 0..100 → eqMin..eqMax, with 50 = flat (0)
        val clamped = percent.coerceIn(0, 100)
        val level = if (clamped >= 50) {
            (eqMaxLevel * (clamped - 50) / 50)
        } else {
            (eqMinLevel * (50 - clamped) / 50)
        }
        eq.setBandLevel(band.toShort(), level.coerceIn(eqMinLevel, eqMaxLevel).toShort())
    }.onFailure { Log.w(TAG, "setEqBand failed: ${it.message}") }

    fun applyEqPreset(levels: IntArray) = runCatching {
        val eq = equalizer ?: return@runCatching
        val n = minOf(eqNumBands, levels.size)
        for (i in 0 until n) {
            eq.setBandLevel(i.toShort(), levels[i].coerceIn(eqMinLevel, eqMaxLevel).toShort())
        }
    }.onFailure { Log.w(TAG, "applyEqPreset failed: ${it.message}") }

    fun bandFrequencyLabels(): List<String> {
        val eq = equalizer ?: return listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
        return runCatching {
            (0 until eqNumBands).map { b ->
                val hz = eq.getCenterFreq(b.toShort()) / 1000
                if (hz >= 1000) "${hz / 1000}kHz" else "${hz}Hz"
            }
        }.getOrDefault(listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz"))
    }

    fun release() {
        runCatching { loudness?.release() }
        runCatching { equalizer?.release() }
        runCatching { bass?.release() }
        runCatching { virtualizer?.release() }
        runCatching { reverb?.release() }
        loudness = null; equalizer = null; bass = null; virtualizer = null; reverb = null
        initialized = false
    }
}

/** EQ presets as percent values (0..100, 50 = flat) for the 5 standard bands. */
enum class EqPreset(val label: String, val percents: IntArray) {
    FLAT("Flat",            intArrayOf(50, 50, 50, 50, 50)),
    MOVIE("Movie",          intArrayOf(65, 55, 50, 60, 70)),
    DIALOGUE("Dialogue",    intArrayOf(40, 50, 75, 70, 50)),
    BASS("Bass Boost",      intArrayOf(85, 70, 50, 45, 45)),
    TREBLE("Treble Boost",  intArrayOf(45, 48, 50, 70, 85)),
    ROCK("Rock",            intArrayOf(70, 58, 45, 60, 70)),
    NIGHT("Night Mode",     intArrayOf(35, 45, 70, 60, 40));
}

object ReverbOptions {
    val list = listOf(
        "None"        to PresetReverb.PRESET_NONE,
        "Small Room"  to PresetReverb.PRESET_SMALLROOM,
        "Medium Room" to PresetReverb.PRESET_MEDIUMROOM,
        "Large Room"  to PresetReverb.PRESET_LARGEROOM,
        "Medium Hall" to PresetReverb.PRESET_MEDIUMHALL,
        "Large Hall"  to PresetReverb.PRESET_LARGEHALL,
        "Plate"       to PresetReverb.PRESET_PLATE
    )
}
