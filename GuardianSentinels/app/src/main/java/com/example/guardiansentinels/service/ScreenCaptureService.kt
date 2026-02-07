package com.example.guardiansentinels.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.guardiansentinels.BuildConfig
import com.example.guardiansentinels.R
import com.example.guardiansentinels.ai.CloudReasoningManager
import com.example.guardiansentinels.ai.LocalAnalysisManager
import com.example.guardiansentinels.ai.LocalAnalysisResult
import com.example.guardiansentinels.data.FirestoreManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.concurrent.TimeUnit

class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var commandListener: com.google.firebase.firestore.ListenerRegistration? = null


    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)

    private lateinit var analysisManager: LocalAnalysisManager
    private lateinit var cloudManager: CloudReasoningManager

    private val analysisBuffer = Collections.synchronizedList(mutableListOf<LocalAnalysisResult>())
    private var summaryIntervalMillis = TimeUnit.MINUTES.toMillis(1) // Domyślnie 1 minuta

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            super.onStop()
            Log.w(TAG, "MediaProjection stopped. Stopping service.")
            stopSelf()
        }
    }

    private val summaryRequestReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_GENERATE_SUMMARY_NOW) {
                Log.i(TAG, "On-demand summary request received. Generating now.")
                generateAndSendSummary()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        analysisManager = LocalAnalysisManager(this)
        cloudManager = CloudReasoningManager(BuildConfig.GEMINI_API_KEY)

        val filter = IntentFilter(ACTION_GENERATE_SUMMARY_NOW)
        // Use ContextCompat to correctly register the receiver for all Android versions
        ContextCompat.registerReceiver(this, summaryRequestReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // ALWAYS call startForeground first to satisfy the startForegroundService contract.
        // This prevents "ForegroundServiceDidNotStartInTimeException" if we exit early.
        startForegroundWithServiceType()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        summaryIntervalMillis = intent?.getLongExtra(EXTRA_SUMMARY_INTERVAL, TimeUnit.MINUTES.toMillis(1)) ?: TimeUnit.MINUTES.toMillis(1)
        Log.i(TAG, "Summary interval set to $summaryIntervalMillis ms.")

        if (resultCode == Activity.RESULT_OK && resultData != null) {
            setupMediaProjection(resultCode, resultData)
        } else {
            Log.e(TAG, "Failed to get valid screen capture data or service restarted without data. Stopping.")
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startForegroundWithServiceType() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(SERVICE_ID, createNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(SERVICE_ID, createNotification())
        }
    }

    private fun setupMediaProjection(resultCode: Int, data: Intent) {
        // If we represent a projection, existing one's callback might terminate the service.
        // Unregister it first to prevent accidental self-destruction on re-init.
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()

        val mediaProjectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = mediaProjectionManager.getMediaProjection(resultCode, data)
        mediaProjection?.registerCallback(projectionCallback, null)

        val metrics = resources.displayMetrics
        val width = metrics.widthPixels / 2
        val height = metrics.heightPixels / 2
        val density = metrics.densityDpi

        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay("GuardianDisplay", width, height, density, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader?.surface, null, null)

        startMonitoringLoops()
    }

    private fun startMonitoringLoops() {
        // Start listening for remote commands
        commandListener = FirestoreManager.listenForCommands { commandId ->
            Log.i(TAG, "Triggering summary from Firestore command: $commandId")
            generateAndSendSummary(commandId)
        }

        // Pętla do przechwytywania klatek
        serviceScope.launch {
            while (isActive) {
                captureAndProcessFrame()
                delay(10000) // Analiza co 10 sekund
            }
        }

        // Heartbeat Loop (Updates "last_seen" every 30s)
        serviceScope.launch {
            while (isActive) {
                FirestoreManager.updateHeartbeat()
                delay(30_000) // 30 seconds
            }
        }
        // Pętla do generowania podsumowań (tylko jeśli interwał jest ustawiony)
        if (summaryIntervalMillis > 0) {
            Log.i(TAG, "Starting periodic summary loop with interval: $summaryIntervalMillis ms")
            serviceScope.launch {
                while (isActive) {
                    delay(summaryIntervalMillis)
                    generateAndSendSummary()
                }
            }
        } else {
            Log.i(TAG, "Periodic summaries are disabled (Manual Only).")
        }
    }

    private suspend fun captureAndProcessFrame() {
        val image = imageReader?.acquireLatestImage() ?: return
        var bitmap: Bitmap? = null
        try {
            bitmap = imageToBitmap(image)
            val result = analysisManager.classifyEvent(bitmap)
            if (result.detectedText.isNotBlank()) {
                analysisBuffer.add(result)
                Log.d(TAG, "Analysis result added to buffer. Risk: ${result.riskScore}, Buffer size: ${analysisBuffer.size}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error during frame processing", e)
        } finally {
            bitmap?.recycle()
            image.close()
        }
    }

    private fun generateAndSendSummary(commandId: String? = null) {
        if (analysisBuffer.isEmpty()) {
            Log.i(TAG, "Analysis buffer is empty. Skipping summary generation.")
            return
        }

        val bufferCopy: List<LocalAnalysisResult>
        synchronized(analysisBuffer) {
            bufferCopy = ArrayList(analysisBuffer)
            analysisBuffer.clear()
        }

        Log.i(TAG, "Generating summary for ${bufferCopy.size} buffered events.")
        serviceScope.launch {
            val summary = cloudManager.summarizeActivity(bufferCopy)
            sendSummaryNotification(summary)

            val allKeywords = bufferCopy.flatMap { it.imageLabels }.distinct()
            val averageRisk = if (bufferCopy.isNotEmpty()) bufferCopy.map { it.riskScore.toDouble() }.average() else 0.0

            // Save to Firestore
            FirestoreManager.saveSummary(summary, allKeywords, averageRisk)

            // If triggered by a command, update the command document
            if (commandId != null) {
                FirestoreManager.updateCommandWithResult(commandId, summary)
            }
        }
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val planes = image.planes
        val buffer = planes[0].buffer
        val pixelStride = planes[0].pixelStride
        val rowStride = planes[0].rowStride
        val width = image.width
        val height = image.height
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + rowPadding / pixelStride
        val tempBitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        tempBitmap.copyPixelsFromBuffer(buffer)
        val croppedBitmap = Bitmap.createBitmap(tempBitmap, 0, 0, width, height)
        tempBitmap.recycle()
        return croppedBitmap
    }

    override fun onDestroy() {
        super.onDestroy()
        commandListener?.remove()
        unregisterReceiver(summaryRequestReceiver)
        serviceJob.cancel()
        virtualDisplay?.release()
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
    }

    private fun createNotificationChannel() {
        val serviceChannel = NotificationChannel(CHANNEL_ID, "Screen Capture Service Channel", NotificationManager.IMPORTANCE_DEFAULT)
        val summaryChannel = NotificationChannel(SUMMARY_CHANNEL_ID, "Activity Summaries", NotificationManager.IMPORTANCE_HIGH)
        getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(serviceChannel, summaryChannel))
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Guardian Sentinel Active")
            .setContentText("Monitoring screen for safety...")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .build()
    }

    private fun sendSummaryNotification(summary: String) {
        val notification = NotificationCompat.Builder(this, SUMMARY_CHANNEL_ID)
            .setContentTitle("Guardian Sentinel: Activity Digest")
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        getSystemService(NotificationManager::class.java).notify(SUMMARY_NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "ScreenCaptureChannel"
        const val SUMMARY_CHANNEL_ID = "ActivitySummaryChannel"
        const val SERVICE_ID = 1
        const val SUMMARY_NOTIFICATION_ID = 2
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_SUMMARY_INTERVAL = "summary_interval"
        const val ACTION_GENERATE_SUMMARY_NOW = "com.example.guardiansentinels.ACTION_GENERATE_SUMMARY_NOW"
        private const val TAG = "ScreenCaptureService"
    }
}
