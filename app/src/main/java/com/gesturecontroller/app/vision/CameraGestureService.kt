package com.gesturecontroller.app.vision

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.gesturecontroller.app.data.ControllerMode
import com.gesturecontroller.app.data.GestureBus
import com.gesturecontroller.app.data.GestureCommand
import com.gesturecontroller.app.engine.GestureClassifier
import com.gesturecontroller.app.ui.MainActivity
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraGestureService : LifecycleService() {
    companion object {
        const val ACTION_STOP = "com.gesturecontroller.app.STOP_CAMERA_SERVICE"
        private const val CHANNEL_ID = "gesture_controller_channel"
        private const val NOTIFICATION_ID = 1001
    }

    private lateinit var trackerHelper: HandTrackerHelper
    private val classifier = GestureClassifier()
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var lastAnalyzedMs = 0L
    private var consecutiveMissingFrames = 0

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> cameraProvider?.unbindAll()
                Intent.ACTION_USER_PRESENT -> startCamera()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundCompat(buildNotification())
        trackerHelper = HandTrackerHelper(
            context = this,
            onResult = { result, timestampMs ->
                val landmarksList = result.landmarks()
                if (landmarksList.isEmpty()) {
                    consecutiveMissingFrames++
                    if (consecutiveMissingFrames == 8) {
                        classifier.onHandLost()
                        GestureBus.emit(GestureCommand.HandLost)
                    }
                    return@HandTrackerHelper
                }
                consecutiveMissingFrames = 0
                classifier.process(
                    landmarks = landmarksList[0],
                    timestampMs = timestampMs,
                    settings = GestureBus.settings.value
                ).forEach(GestureBus::emit)
            },
            onError = { msg -> Log.e("CameraGestureService", msg) }
        )
        trackerHelper.setup()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
        GestureBus.setCameraServiceRunning(true)
        startCamera()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(480, 360),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                    val now = SystemClock.uptimeMillis()
                    val minIntervalMs =
                        if (classifier.mode == ControllerMode.STANDBY) 150L else 50L
                    if (now - lastAnalyzedMs < minIntervalMs) {
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    lastAnalyzedMs = now
                    trackerHelper.detectAsync(imageProxy)
                }
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (e: Exception) {
                Log.e("CameraGestureService", "Failed to bind front camera", e)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AirCursor Camera",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, CameraGestureService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("AirCursor Active")
            .setContentText("Hold Open Palm 1s to toggle Standby / Active")
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        cameraProvider?.unbindAll()
        trackerHelper.close()
        cameraExecutor.shutdown()
        GestureBus.setCameraServiceRunning(false)
        GestureBus.emit(GestureCommand.HandLost)
        super.onDestroy()
    }
}
