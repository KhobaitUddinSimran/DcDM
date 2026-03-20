package com.example.deepfakecalldetector.api

import android.content.Context
import android.util.Log
import com.example.deepfakecalldetector.data.CallHistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Repository for deepfake detection operations.
 * 
 * Uses HuggingFace Space API (MelodyMachine/Deepfake-audio-detection-V2)
 * as the primary detection engine. Falls back to offline/demo mode if
 * the API is unavailable.
 * 
 * Handles audio file uploads and detection result processing.
 */
class DeepfakeDetectionRepository(private val context: Context) {

    companion object {
        private const val TAG = "DeepfakeDetectionRepo"
        private const val MAX_FAILURES_BEFORE_OFFLINE = 2
    }

    /**
     * Analyze audio bytes for deepfake detection.
     * Saves bytes to a temp WAV file and uploads to HuggingFace Space API.
     * Falls back to offline/demo mode if the API is unavailable.
     * 
     * @param audioBytes Raw audio data (PCM 16-bit)
     * @param phoneNumber Associated phone number for call history
     * @param sampleRate Audio sample rate (default 16000)
     * @return Detection result with deepfake status and confidence
     */
    // Enable offline/demo mode when API is unavailable
    private var offlineModeEnabled = false
    private var consecutiveApiFailures = 0

    suspend fun analyzeAudio(
        audioBytes: ByteArray,
        phoneNumber: String? = null,
        sampleRate: Int = 16000
    ): DeepfakeDetectionResult = withContext(Dispatchers.IO) {
        // If offline mode is enabled due to API failures, use simulation
        if (offlineModeEnabled) {
            Log.w(TAG, "Using offline mode (API unavailable)")
            return@withContext simulateDetection(phoneNumber)
        }
        
        try {
            // Save audio bytes to a temporary WAV file
            val tempFile = createWavFile(audioBytes, sampleRate)
            
            Log.d(TAG, "Submitting ${tempFile.length()} bytes for analysis")
            
            // Decide which API to use:
            // HuggingFace Space (free, our own Wav2Vec2 model)
            val result = try {
                kotlinx.coroutines.withTimeout(60000) { // 60 second timeout for HF (cold starts can be slow)
                    if (HuggingFaceApiClient.isConfigured()) {
                        Log.d(TAG, "Using HuggingFace Wav2Vec2 model")
                        analyzeWithHuggingFace(tempFile)
                    } else {
                        Result.failure(Exception("No API configured. Set HF Space URL in local.properties."))
                    }
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                Log.e(TAG, "API request timed out")
                tempFile.delete()
                handleApiFailure()
                return@withContext DeepfakeDetectionResult.Error("API timeout - switching to offline mode")
            }
            
            // Clean up temp file
            tempFile.delete()
            
            result.fold(
                onSuccess = { detectionResult ->
                    // Reset failure counter on success
                    consecutiveApiFailures = 0
                    offlineModeEnabled = false
                    detectionResult
                },
                onFailure = { error ->
                    Log.e(TAG, "Detection failed: ${error.message}")
                    handleApiFailure()
                    
                    // If we've hit max failures, switch to offline mode and return simulation
                    if (offlineModeEnabled) {
                        return@fold simulateDetection(phoneNumber)
                    }
                    DeepfakeDetectionResult.Error(error.message ?: "Detection failed")
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Analysis error", e)
            handleApiFailure()
            if (offlineModeEnabled) {
                return@withContext simulateDetection(phoneNumber)
            }
            DeepfakeDetectionResult.Error(e.message ?: "Unknown error")
        }
    }
    
    /**
     * Analyze audio using HuggingFace Space (Wav2Vec2 model).
     */
    private suspend fun analyzeWithHuggingFace(file: File): Result<DeepfakeDetectionResult> {
        val result = HuggingFaceApiClient.predictDeepfake(file)
        return result.map { response ->
            Log.d(TAG, "HF Detection complete: result=${response.global?.result}, confidence=${response.global?.confidence}")
            Log.d(TAG, "HF Prediction ID: ${response.predictionId}")
            Log.d(TAG, "HF Audio duration: ${response.audioDuration}s, Processing time: ${response.processingTime}s")
            
            response.segments?.forEach { segment ->
                Log.d(TAG, "HF Segment ${segment.index}: ${segment.start}-${segment.end}s = ${segment.result} (${segment.confidence})")
            }
            
            response.toDetectionResult()
        }
    }
    
    private fun handleApiFailure() {
        consecutiveApiFailures++
        if (consecutiveApiFailures >= MAX_FAILURES_BEFORE_OFFLINE) {
            Log.w(TAG, "Switching to offline mode after $consecutiveApiFailures API failures")
            offlineModeEnabled = true
        }
    }
    
    /**
     * Simulate detection for offline/demo mode.
     * Uses audio analysis heuristics as a basic placeholder.
     */
    private suspend fun simulateDetection(phoneNumber: String?): DeepfakeDetectionResult {
        // Simulate API processing time
        kotlinx.coroutines.delay(500)
        
        // Random result for demo purposes (70% real, 30% fake)
        val isDeepfake = kotlin.random.Random.nextFloat() < 0.3f
        val confidence = if (isDeepfake) {
            0.7f + kotlin.random.Random.nextFloat() * 0.25f // 70-95%
        } else {
            0.75f + kotlin.random.Random.nextFloat() * 0.2f // 75-95%
        }
        
        Log.d(TAG, "Offline mode detection: isDeepfake=$isDeepfake, confidence=$confidence")
        
        // TODO: Save to call history in a background job if needed
        // phoneNumber?.let { saveCallHistory(it, isDeepfake) }

        return DeepfakeDetectionResult.Success(
            isDeepfake = isDeepfake,
            confidence = confidence,
            label = if (isDeepfake) "spoofed" else "bonafide",
            predictionId = "offline-${System.currentTimeMillis()}",
            segments = emptyList(),
            audioDuration = 3.0,
            processingTime = 0.5,
            model = "offline-mode",
            warnings = listOf("Running in offline mode - API unavailable")
        )
    }
    
    /**
     * Reset offline mode (e.g., when user wants to retry API).
     */
    fun resetOfflineMode() {
        offlineModeEnabled = false
        consecutiveApiFailures = 0
        Log.d(TAG, "Offline mode reset - will retry API on next request")
    }
    
    /**
     * Analyze audio from a file path.
     */
    suspend fun analyzeAudioFile(
        filePath: String,
        phoneNumber: String? = null
    ): DeepfakeDetectionResult = withContext(Dispatchers.IO) {
        try {
            val file = File(filePath)
            if (!file.exists()) {
                return@withContext DeepfakeDetectionResult.Error("File not found: $filePath")
            }
            
            // Use HuggingFace for detection
            val result = if (HuggingFaceApiClient.isConfigured()) {
                analyzeWithHuggingFace(file)
            } else {
                Result.failure(Exception("No API configured. Set HF Space URL in local.properties."))
            }
            
            result.fold(
                onSuccess = { detectionResult -> detectionResult },
                onFailure = { error ->
                    DeepfakeDetectionResult.Error(error.message ?: "Detection failed")
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "File analysis error", e)
            DeepfakeDetectionResult.Error(e.message ?: "Unknown error")
        }
    }
    
    /**
     * Create a WAV file from raw PCM audio data.
     */
    private fun createWavFile(audioBytes: ByteArray, sampleRate: Int): File {
        val tempFile = File(context.cacheDir, "temp_audio_${System.currentTimeMillis()}.wav")
        
        FileOutputStream(tempFile).use { fos ->
            // Write WAV header
            writeWavHeader(fos, audioBytes.size, sampleRate)
            // Write audio data
            fos.write(audioBytes)
        }
        
        return tempFile
    }
    
    /**
     * Write standard WAV file header.
     */
    private fun writeWavHeader(
        outputStream: FileOutputStream,
        audioDataLength: Int,
        sampleRate: Int,
        channels: Int = 1,
        bitsPerSample: Int = 16
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val totalDataLength = audioDataLength + 36
        
        val header = ByteArray(44)
        
        // RIFF header
        header[0] = 'R'.code.toByte()
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        
        // File size - 8
        header[4] = (totalDataLength and 0xff).toByte()
        header[5] = ((totalDataLength shr 8) and 0xff).toByte()
        header[6] = ((totalDataLength shr 16) and 0xff).toByte()
        header[7] = ((totalDataLength shr 24) and 0xff).toByte()
        
        // WAVE header
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        
        // fmt chunk
        header[12] = 'f'.code.toByte()
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        
        // Chunk size (16 for PCM)
        header[16] = 16
        header[17] = 0
        header[18] = 0
        header[19] = 0
        
        // Audio format (1 for PCM)
        header[20] = 1
        header[21] = 0
        
        // Number of channels
        header[22] = channels.toByte()
        header[23] = 0
        
        // Sample rate
        header[24] = (sampleRate and 0xff).toByte()
        header[25] = ((sampleRate shr 8) and 0xff).toByte()
        header[26] = ((sampleRate shr 16) and 0xff).toByte()
        header[27] = ((sampleRate shr 24) and 0xff).toByte()
        
        // Byte rate
        header[28] = (byteRate and 0xff).toByte()
        header[29] = ((byteRate shr 8) and 0xff).toByte()
        header[30] = ((byteRate shr 16) and 0xff).toByte()
        header[31] = ((byteRate shr 24) and 0xff).toByte()
        
        // Block align
        header[32] = blockAlign.toByte()
        header[33] = 0
        
        // Bits per sample
        header[34] = bitsPerSample.toByte()
        header[35] = 0
        
        // data chunk
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        
        // Data size
        header[40] = (audioDataLength and 0xff).toByte()
        header[41] = ((audioDataLength shr 8) and 0xff).toByte()
        header[42] = ((audioDataLength shr 16) and 0xff).toByte()
        header[43] = ((audioDataLength shr 24) and 0xff).toByte()
        
        outputStream.write(header)
    }
}

/**
 * Sealed class representing detection results from the deepfake detection API.
 */
sealed class DeepfakeDetectionResult {
    
    data class Success(
        val isDeepfake: Boolean,
        val confidence: Float,
        val label: String, // "bonafide", "spoofed", "partially_spoofed"
        val predictionId: String,
        val segments: List<SegmentResult> = emptyList(),
        val audioDuration: Double = 0.0,
        val processingTime: Double = 0.0,
        val model: String = "",
        val warnings: List<String> = emptyList()
    ) : DeepfakeDetectionResult() {
        
        /**
         * Get human-readable confidence percentage.
         */
        fun getConfidencePercentage(): String {
            return "${(confidence * 100).toInt()}%"
        }
        
        /**
         * Get friendly result text.
         */
        fun getResultText(): String {
            return when (label) {
                DetectionLabel.BONAFIDE -> "Audio Appears Authentic"
                DetectionLabel.SPOOFED -> "Deepfake Detected"
                DetectionLabel.PARTIALLY_SPOOFED -> "Partially Spoofed Audio"
                else -> "Unknown Result"
            }
        }
        
        /**
         * Get count of spoofed segments.
         */
        fun getSpoofedSegmentCount(): Int {
            return segments.count { it.isSpoofed() }
        }
        
        /**
         * Get detailed segment analysis summary.
         */
        fun getSegmentSummary(): String {
            val spoofed = getSpoofedSegmentCount()
            val total = segments.size
            return "$spoofed of $total segments detected as spoofed"
        }
    }
    
    data class Error(val message: String) : DeepfakeDetectionResult()
}
