package com.gesturecontroller.app.vision

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class HandTrackerHelper(
    private val context: Context,
    private val onResult: (HandLandmarkerResult, Long) -> Unit,
    private val onError: (String) -> Unit
) {
    private var handLandmarker: HandLandmarker? = null
    private val inferenceExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    fun setup() {
        inferenceExecutor.execute {
            try {
                handLandmarker = createLandmarker(Delegate.GPU)
            } catch (e: Exception) {
                Log.w("HandTrackerHelper", "GPU delegate unavailable, falling back to CPU", e)
                try {
                    handLandmarker = createLandmarker(Delegate.CPU)
                } catch (cpuErr: Exception) {
                    onError(cpuErr.message ?: "Failed to initialize MediaPipe HandLandmarker")
                }
            }
        }
    }

    private fun createLandmarker(delegate: Delegate): HandLandmarker {
        val baseOptions = BaseOptions.builder()
            .setDelegate(delegate)
            .setModelAssetPath("hand_landmarker.task")
            .build()
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(1)
            .setMinHandDetectionConfidence(0.55f)
            .setMinHandPresenceConfidence(0.55f)
            .setMinTrackingConfidence(0.55f)
            .setResultListener { result, _ -> onResult(result, result.timestampMs()) }
            .setErrorListener { error -> onError(error.message ?: "MediaPipe runtime error") }
            .build()
        return HandLandmarker.createFromOptions(context, options)
    }

    fun detectAsync(imageProxy: ImageProxy) {
        val landmarker = handLandmarker
        if (landmarker == null) {
            imageProxy.close()
            return
        }
        try {
            val bitmap = imageProxy.toBitmap()
            val rotation = imageProxy.imageInfo.rotationDegrees
            imageProxy.close()
            val mpImage = BitmapImageBuilder(bitmap).build()
            val imageOptions = ImageProcessingOptions.builder()
                .setRotationDegrees(rotation)
                .build()
            val timestampMs = SystemClock.uptimeMillis()
            inferenceExecutor.execute {
                handLandmarker?.detectAsync(mpImage, imageOptions, timestampMs)
            }
        } catch (e: Exception) {
            imageProxy.close()
            Log.e("HandTrackerHelper", "Frame conversion error", e)
        }
    }

    fun close() {
        inferenceExecutor.execute {
            handLandmarker?.close()
            handLandmarker = null
        }
        inferenceExecutor.shutdown()
    }
}
