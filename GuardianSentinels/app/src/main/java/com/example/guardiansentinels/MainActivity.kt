package com.example.guardiansentinels

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.guardiansentinels.service.ScreenCaptureService
import com.example.guardiansentinels.ui.SettingsActivity

class MainActivity : AppCompatActivity() {

    private lateinit var tvMonitoringStatus: TextView
    private lateinit var btnGoToSettings: Button

    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val interval = result.data?.getLongExtra(SettingsActivity.EXTRA_INTERVAL, -1L) ?: -1L
            // Restart the service with the new interval
            // We need to re-request screen capture permission
            startScreenCapture(interval)
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
        if (isGranted) {
            startScreenCapture(-1L) // Start with manual mode by default
        } else {
            Toast.makeText(this, "Notification permission is required for alerts.", Toast.LENGTH_LONG).show()
        }
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            tvMonitoringStatus.text = "Monitoring Active"
            val interval = result.data?.getLongExtra(EXTRA_INTERVAL_FOR_LAUNCHER, -1L) ?: -1L
            startScreenCaptureService(result.resultCode, result.data!!, interval)
        } else {
            tvMonitoringStatus.text = "Monitoring Inactive: Permission Denied"
            Toast.makeText(this, "Screen Capture permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMonitoringStatus = findViewById(R.id.tvMonitoringStatus)
        btnGoToSettings = findViewById(R.id.btnGoToSettings)

        btnGoToSettings.setOnClickListener {
            val intent = Intent(this, SettingsActivity::class.java)
            settingsLauncher.launch(intent)
        }

        checkPermissionsAndStart()
    }

    private fun checkPermissionsAndStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        startScreenCapture(-1L) // Start with manual mode by default
    }

    private fun startScreenCapture(interval: Long) {
        val mediaProjectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val intent = mediaProjectionManager.createScreenCaptureIntent().apply {
            putExtra(EXTRA_INTERVAL_FOR_LAUNCHER, interval)
        }
        screenCaptureLauncher.launch(intent)
    }

    private fun startScreenCaptureService(resultCode: Int, data: Intent, summaryInterval: Long) {
        val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            putExtra(ScreenCaptureService.EXTRA_SUMMARY_INTERVAL, summaryInterval)
        }
        startForegroundService(serviceIntent)
    }

    companion object {
        const val EXTRA_INTERVAL_FOR_LAUNCHER = "interval_for_launcher"
    }
}
