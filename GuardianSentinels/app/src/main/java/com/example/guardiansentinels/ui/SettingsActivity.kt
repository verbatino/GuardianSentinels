package com.example.guardiansentinels.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.guardiansentinels.R
import com.example.guardiansentinels.service.ScreenCaptureService
import java.util.concurrent.TimeUnit

class SettingsActivity : AppCompatActivity() {

    private lateinit var rgSummaryInterval: RadioGroup
    private lateinit var btnApplySettings: Button
    private lateinit var btnGenerateSummaryNow: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        rgSummaryInterval = findViewById(R.id.rgSummaryInterval)
        btnApplySettings = findViewById(R.id.btnApplySettings)
        btnGenerateSummaryNow = findViewById(R.id.btnGenerateSummaryNow)

        btnApplySettings.setOnClickListener {
            applySettingsAndFinish()
        }

        btnGenerateSummaryNow.setOnClickListener {
            Log.d("SettingsActivity", "'Generate Now' button clicked. Sending explicit broadcast.")
            val intent = Intent(ScreenCaptureService.ACTION_GENERATE_SUMMARY_NOW)
            intent.setPackage(packageName)
            sendBroadcast(intent)
            Toast.makeText(this, "Summary generation requested!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applySettingsAndFinish() {
        val selectedInterval = getSelectedIntervalMillis()
        val resultIntent = Intent().apply {
            putExtra(EXTRA_INTERVAL, selectedInterval)
        }
        setResult(Activity.RESULT_OK, resultIntent)
        Toast.makeText(this, "Settings applied! Restarting monitoring...", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun getSelectedIntervalMillis(): Long {
        return when (rgSummaryInterval.checkedRadioButtonId) {
            R.id.rb30s -> TimeUnit.SECONDS.toMillis(30)
            R.id.rb1m -> TimeUnit.MINUTES.toMillis(1)
            R.id.rb5m -> TimeUnit.MINUTES.toMillis(5)
            R.id.rbManual -> -1L // Special value for manual only
            else -> -1L // Default to manual
        }
    }

    companion object {
        const val EXTRA_INTERVAL = "extra_interval"
    }
}
