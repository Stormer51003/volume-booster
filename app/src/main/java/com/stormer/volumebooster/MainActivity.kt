package com.stormer.volumebooster

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.stormer.volumebooster.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: Prefs

    private val notifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* proceed regardless; notification just won't show if denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Diagnostic: show last crash instead of dying silently
        val crashFile = java.io.File(filesDir, "last_crash.txt")
        if (crashFile.exists()) {
            val text = crashFile.readText(); crashFile.delete()
            val tv = TextView(this).apply {
                setText(text); setTextColor(0xFFFF5555.toInt())
                setBackgroundColor(0xFF0A1628.toInt()); setPadding(32, 64, 32, 32)
                textSize = 11f; setTextIsSelectable(true)
            }
            setContentView(ScrollView(this).apply { addView(tv) })
            return
        }

        try {
            binding = ActivityMainBinding.inflate(layoutInflater)
            setContentView(binding.root)
            prefs = Prefs(this)
            requestNotifPermission()
            setupUI()
            reflectServiceState()
        } catch (e: Exception) {
            val sw = java.io.StringWriter(); e.printStackTrace(java.io.PrintWriter(sw))
            val tv = TextView(this).apply {
                setText("Startup error:\n\n$sw"); setTextColor(0xFFFF5555.toInt())
                setBackgroundColor(0xFF0A1628.toInt()); setPadding(32, 64, 32, 32)
                textSize = 11f; setTextIsSelectable(true)
            }
            setContentView(ScrollView(this).apply { addView(tv) })
        }
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) reflectServiceState()
    }

    private fun setupUI() {
        // Master ON/OFF
        binding.btnPower.setOnClickListener {
            if (BoosterService.running) {
                BoosterService.stop(this)
                binding.btnPower.postDelayed({ reflectServiceState() }, 300)
            } else {
                BoosterService.start(this)
                binding.btnPower.postDelayed({ reflectServiceState() }, 300)
            }
        }

        // Loudness boost (0..2000 mB)
        binding.seekBoost.max = AudioEngine.MAX_BOOST_MB
        binding.seekBoost.progress = prefs.boost
        binding.tvBoostVal.text = "${prefs.boost} mB"
        binding.seekBoost.onProgress { v ->
            binding.tvBoostVal.text = "$v mB"
            prefs.boost = v
            BoosterService.refresh(this)
        }

        // Bass
        binding.seekBass.max = 1000
        binding.seekBass.progress = prefs.bass
        binding.tvBassVal.text = "${prefs.bass}"
        binding.seekBass.onProgress { v ->
            binding.tvBassVal.text = "$v"; prefs.bass = v; BoosterService.refresh(this)
        }

        // Virtualizer
        binding.seekVirt.max = 1000
        binding.seekVirt.progress = prefs.virtualizer
        binding.tvVirtVal.text = "${prefs.virtualizer}"
        binding.seekVirt.onProgress { v ->
            binding.tvVirtVal.text = "$v"; prefs.virtualizer = v; BoosterService.refresh(this)
        }

        // EQ preset spinner
        binding.spinnerPreset.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, EqPreset.entries.map { it.label }
        )
        binding.spinnerPreset.setSelection(prefs.eqPreset)
        binding.spinnerPreset.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                prefs.eqPreset = pos
                prefs.eqPresetActive = true
                // reflect preset onto the band sliders
                val preset = EqPreset.entries[pos]
                val sliders = eqSliders()
                preset.percents.forEachIndexed { i, pct -> if (i < sliders.size) sliders[i].progress = pct }
                BoosterService.refresh(this@MainActivity)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        // EQ band sliders
        val sliders = eqSliders()
        val saved = prefs.eqBands
        sliders.forEachIndexed { i, sb ->
            sb.max = 100
            sb.progress = saved.getOrElse(i) { 50 }
            sb.onProgress { v ->
                prefs.setEqBand(i, v)
                prefs.eqPresetActive = false   // manual override
                BoosterService.refresh(this)
            }
        }

        // Reverb spinner
        binding.spinnerReverb.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, ReverbOptions.list.map { it.first }
        )
        binding.spinnerReverb.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                prefs.reverb = ReverbOptions.list[pos].second
                BoosterService.refresh(this@MainActivity)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun eqSliders() = listOf(
        binding.seekEq0, binding.seekEq1, binding.seekEq2, binding.seekEq3, binding.seekEq4
    )

    private fun reflectServiceState() {
        val on = BoosterService.running
        binding.btnPower.text = if (on) "BOOST IS ON" else "BOOST IS OFF"
        binding.btnPower.setBackgroundColor(if (on) 0xFF00AEEF.toInt() else 0xFF1A2A3A.toInt())
        binding.btnPower.setTextColor(if (on) 0xFF0A1628.toInt() else 0xFF00AEEF.toInt())
        binding.tvStatus.text = if (on)
            "Boosting all system audio in the background"
        else
            "Tap to start. Works on the native player and most apps."
    }

    private fun requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

fun SeekBar.onProgress(block: (Int) -> Unit) {
    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) { if (fromUser) block(p) }
        override fun onStartTrackingTouch(sb: SeekBar) {}
        override fun onStopTrackingTouch(sb: SeekBar) {}
    })
}
