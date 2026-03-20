package com.example.deepfakecalldetector.audio

import android.content.Context
import android.util.Log
import com.example.deepfakecalldetector.api.DeepfakeDetectionRepository
import com.example.deepfakecalldetector.api.DeepfakeDetectionResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Processes audio data for deepfake detection.
 * Sends audio to HuggingFace Wav2Vec2 API and saves results to Firestore.
 * 
 * IMPORTANT: Call release() when done to prevent memory leaks.
 */
class AudioProcessor(
    private val context: Context,
    private val phoneNumber: String = "Unknown",
    private val onResult: (Boolean) -> Unit,
    private val externalScope: CoroutineScope? = null
) {
    
    companion object {
        private const val TAG = "AudioProcessor"
        private const val SAMPLE_RATE = 16000
    }
    
    private val detectionRepository = DeepfakeDetectionRepository(context)
    
    // Use external scope if provided (from Service), otherwise create owned scope
    private val processingScope = externalScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ownsScope = externalScope == null
    
    // Track if we've already saved a result for this call
    private var resultSaved = false

    fun processAudioData(audioData: ByteArray) {
        Log.d(TAG, "Received audio data chunk: ${audioData.size} bytes")

        processingScope.launch {
            // Send audio to HuggingFace API for deepfake detection
            val result = detectionRepository.analyzeAudio(
                audioBytes = audioData,
                phoneNumber = if (!resultSaved) phoneNumber else null, // Only save once
                sampleRate = SAMPLE_RATE
            )
            
            when (result) {
                is DeepfakeDetectionResult.Success -> {
                    Log.d(TAG, "Detection result: label=${result.label}, confidence=${result.confidence}")
                    Log.d(TAG, "Prediction ID: ${result.predictionId}")
                    
                    if (!resultSaved) {
                        resultSaved = true
                    }
                    
                    // Log segment details
                    result.segments.forEach { segment ->
                        Log.d(TAG, "Segment ${segment.index}: ${segment.start}-${segment.end}s = ${segment.result}")
                    }
                    
                    // Show notification
                    NotificationHelper.showNotification(context, result.isDeepfake)
                    
                    // Update UI
                    onResult(result.isDeepfake)
                }
                
                is DeepfakeDetectionResult.Error -> {
                    Log.e(TAG, "Detection API error: ${result.message}")
                    handleApiError()
                }
            }
        }
    }
    
    private fun handleApiError() {
        // On API error, still save the call as "In Progress" or handle gracefully
        if (!resultSaved) {
            resultSaved = true
            // Optionally notify user of API failure
            Log.w(TAG, "API error - call not analyzed")
        }
    }
    
    /**
     * Release resources and cancel any pending operations.
     * MUST be called when AudioProcessor is no longer needed.
     */
    fun release() {
        if (ownsScope) {
            processingScope.cancel()
            Log.d(TAG, "AudioProcessor scope cancelled")
        }
    }
}
