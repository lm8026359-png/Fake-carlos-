package com.venice.fakelag

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.venice.fakelag.net.Engine

class MainActivity : AppCompatActivity() {

    private lateinit var toggle: MaterialSwitch
    private lateinit var overlay: MaterialSwitch
    private lateinit var dur: SeekBar
    private lateinit var durTxt: TextView
    private lateinit var delay: SeekBar
    private lateinit var loss: SeekBar

    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) startService(Intent(this, LagVpnService::class.java))
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContentView(R.layout.activity_main)

        toggle = findViewById(R.id.toggle)
        overlay = findViewById(R.id.overlay)
        dur = findViewById(R.id.dur)
        durTxt = findViewById(R.id.durTxt)
        delay = findViewById(R.id.delay)
        loss = findViewById(R.id.loss)

        val radio = findViewById<RadioGroup>(R.id.dir)
        radio.check(
            when (Prefs.dir(this)) {
                Engine.Dir.UP -> R.id.up
                Engine.Dir.DOWN -> R.id.down
                else -> R.id.both
            }
        )
        radio.setOnCheckedChangeListener { _, id ->
            Prefs.setDir(this, when (id) {
                R.id.up -> Engine.Dir.UP
                R.id.down -> Engine.Dir.DOWN
                else -> Engine.Dir.BOTH
            })
            LagVpnService.instance?.applySettings()
        }

        dur.max = 5000; dur.progress = Prefs.duration(this)
        durTxt.text = "${Prefs.duration(this)} ms"
        dur.setOnSeekBarChangeListener(onSeek { v ->
            Prefs.setDuration(this, v); durTxt.text = "$v ms"
        })

        delay.max = 1000; delay.progress = Prefs.delay(this)
        delay.setOnSeekBarChangeListener(onSeek { Prefs.setDelay(this, it) })

        loss.max = 100; loss.progress = Prefs.loss(this)
        loss.setOnSeekBarChangeListener(onSeek { Prefs.setLoss(this, it) })

        toggle.isChecked = LagVpnService.active
        toggle.setOnCheckedChangeListener { _, on ->
            if (on) {
                val p = VpnService.prepare(this)
                if (p != null) consent.launch(p)
                else startService(Intent(this, LagVpnService::class.java))
            } else stopService(Intent(this, LagVpnService::class.java))
        }

        overlay.isChecked = Settings.canDrawOverlays(this)
        overlay.setOnCheckedChangeListener { _, on ->
            if (on && !Settings.canDrawOverlays(this)) {
                overlay.isChecked = false
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } else if (on) {
                OverlayService.start(this)
            } else {
                OverlayService.stop(this)
            }
        }

        findViewById<MaterialButton>(R.id.test).setOnClickListener {
            if (!LagVpnService.active) toast("Activá el túnel primero") else LagVpnService.instance?.trigger()
        }
    }

    private fun onSeek(block: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) = block(p)
        override fun onStartTrackingTouch(sb: SeekBar?) {}
        override fun onStopTrackingTouch(sb: SeekBar?) {
            LagVpnService.instance?.applySettings()
        }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    override fun onResume() {
        super.onResume()
        toggle.isChecked = LagVpnService.active
        overlay.isChecked = OverlayService.running && Settings.canDrawOverlays(this)
    }
}
