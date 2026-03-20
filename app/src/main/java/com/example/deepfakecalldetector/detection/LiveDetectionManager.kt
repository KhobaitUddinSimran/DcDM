package com.example.deepfakecalldetector.detection

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.app.ActivityCompat
import com.example.deepfakecalldetector.api.DeepfakeDetectionRepository
import com.example.deepfakecalldetector.api.DeepfakeDetectionResult
import com.example.deepfakecalldetector.data.CallHistoryRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Detection states for the Live Detection feature.
 */
sealed class DetectionState {
    object Idle : DetectionState()
    object Listening : DetectionState()
    object Analyzing : DetectionState()
    data class Result(
        val isDeepfake: Boolean,
        val confidence: Float = 0f,
        val label: String = "",
        val predictionId: String = ""
    ) : DetectionState()
    data class Error(val message: String) : DetectionState()
}

/**
 * Manages live audio detection for deepfake analysis.
 * Captures audio from the microphone and sends it to the HuggingFace Wav2Vec2 API.
 */
class LiveDetectionManager(private val context: Context) {
    
    companion object {
        private const val TAG = "LiveDetectionManager"
        private const val SAMPLE_RATE = 16000
        private const val ANALYSIS_DURATION_MS = 5000 // 5 seconds of audio for analysis
    }
    
    private val detectionRepository = DeepfakeDetectionRepository(context)
    
    private var audioRecord: AudioRecord? = null
    private var isListening = false
    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listeningJob: Job? = null
    
    private val _detectionState = MutableStateFlow<DetectionState>(DetectionState.Idle)
    val detectionState: StateFlow<DetectionState> = _detectionState.asStateFlow()
    
    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()
    
    private val _elapsedTime = MutableStateFlow(0)
    val elapsedTime: StateFlow<Int> = _elapsedTime.asStateFlow()
    
    /**
     * Start listening and analyzing audio in real-time.
     */
    fun startListening() {
        if (isListening) {
            Log.w(TAG, "Already listening")
            return
        }
        
        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            _detectionState.value = DetectionState.Error("Microphone permission not granted")
            return
        }
        
        val bufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        
        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize * 2
            )
            
            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                _detectionState.value = DetectionState.Error("Failed to initialize audio recorder")
                return
            }
            
            audioRecord?.startRecording()
            isListening = true
            _detectionState.value = DetectionState.Listening
            _elapsedTime.value = 0
            
            Log.d(TAG, "Started listening")
            
            // Start capturing audio
            listeningJob = coroutineScope.launch {
                captureAndAnalyze(bufferSize)
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Error starting recording: ${e.message}")
            _detectionState.value = DetectionState.Error("Failed to start: ${e.message}")
            stopListening()
        }
    }
    
    private suspend fun captureAndAnalyze(bufferSize: Int) {
        val analysisBufferSize = (SAMPLE_RATE * 2 * ANALYSIS_DURATION_MS) / 1000
        val analysisBuffer = ByteArray(analysisBufferSize)
        var bytesCollected = 0
        var startTime = System.currentTimeMillis()
        
        while (isListening) {
            val buffer = ByteArray(bufferSize)
            val bytesRead = audioRecord?.read(buffer, 0, buffer.size) ?: 0
            
            if (bytesRead > 0) {
                // Calculate audio level for visualization
                val level = calculateAudioLevel(buffer, bytesRead)
                _audioLevel.value = level
                
                // Update elapsed time
                _elapsedTime.value = ((System.currentTimeMillis() - startTime) / 1000).toInt()
                
                // Accumulate audio data
                val remainingSpace = analysisBufferSize - bytesCollected
                val bytesToCopy = minOf(bytesRead, remainingSpace)
                
                if (bytesToCopy > 0) {
                    System.arraycopy(buffer, 0, analysisBuffer, bytesCollected, bytesToCopy)
                    bytesCollected += bytesToCopy
                }
                
                // When we have enough audio, analyze it
                if (bytesCollected >= analysisBufferSize) {
                    _detectionState.value = DetectionState.Analyzing
                    analyzeAudio(analysisBuffer.copyOf())
                    
                    // Reset for next chunk
                    bytesCollected = 0
                    startTime = System.currentTimeMillis()
                    _elapsedTime.value = 0
                    
                    // Small delay before next analysis
                    delay(500)
                    
                    if (isListening) {
                        _detectionState.value = DetectionState.Listening
                    }
                }
            }
            
            delay(10) // Small delay to prevent tight loop
        }
    }
    
    private fun calculateAudioLevel(buffer: ByteArray, size: Int): Float {
        var sum = 0.0
        for (i in 0 until size step 2) {
            if (i + 1 < size) {
                val sample = (buffer[i].toInt() and 0xFF) or (buffer[i + 1].toInt() shl 8)
                sum += sample * sample
            }
        }
        val rms = kotlin.math.sqrt(sum / (size / 2)).toFloat()
        // Normalize to 0-1 range
        return (rms / 32768f).coerceIn(0f, 1f)
    }
    
    private fun analyzeAudio(audioData: ByteArray) {
        Log.d(TAG, "Analyzing ${audioData.size} bytes of audio via HuggingFace API")
        
        coroutineScope.launch {
            val result = detectionRepository.analyzeAudio(
                audioBytes = audioData,
                phoneNumber = "Live Detection",
                sampleRate = SAMPLE_RATE
            )
            
            when (result) {
                is DeepfakeDetectionResult.Success -> {
                    Log.d(TAG, "Analysis result: label=${result.label}, confidence=${result.confidence}")
                    Log.d(TAG, "Prediction ID: ${result.predictionId}")
                    
                    _detectionState.value = DetectionState.Result(
                        isDeepfake = result.isDeepfake,
                        confidence = result.confidence,
                        label = result.label,
                        predictionId = result.predictionId
                    )
                    
                    // Show result for a moment, then continue listening
                    delay(3000)
                    if (isListening) {
                        _detectionState.value = DetectionState.Listening
                    }
                }
                
                is DeepfakeDetectionResult.Error -> {
                    Log.e(TAG, "API error: ${result.message}")
                    if (isListening) {
                        _detectionState.value = DetectionState.Listening
                    }
                }
            }
        }
    }
    
    /**
     * Stop listening and release resources.
     */
    fun stopListening() {
        isListening = false
        listeningJob?.cancel()
        listeningJob = null
        
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping audio: ${e.message}")
        }
        audioRecord = null
        
        _detectionState.value = DetectionState.Idle
        _audioLevel.value = 0f
        _elapsedTime.value = 0
        
        Log.d(TAG, "Stopped listening")
    }
    
    /**
     * Run a test detection with simulated data.
     */
    fun runTestDetection(simulateDeepfake: Boolean) {
        coroutineScope.launch {
            _detectionState.value = DetectionState.Listening
            
            // Simulate listening
            for (i in 1..5) {
                _elapsedTime.value = i
                _audioLevel.value = (0.2f + kotlin.random.Random.nextFloat() * 0.6f)
                delay(1000)
            }
            
            _detectionState.value = DetectionState.Analyzing
            delay(2000)
            
            // Show result
            _detectionState.value = DetectionState.Result(simulateDeepfake, if (simulateDeepfake) 0.87f else 0.12f)
            
            // Save test result
            try {
                CallHistoryRepository.saveCallRecord("Test Mode", simulateDeepfake)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save test result: ${e.message}")
            }

            // Reset after showing result
            delay(5000)
            _detectionState.value = DetectionState.Idle
            _audioLevel.value = 0f
            _elapsedTime.value = 0
        }
    }
    
    /**
     * Check if currently listening.
     */
    fun isCurrentlyListening(): Boolean = isListening
    
    /**
     * Clean up resources.
     */
    fun release() {
        stopListening()
        coroutineScope.cancel()
    }
}
