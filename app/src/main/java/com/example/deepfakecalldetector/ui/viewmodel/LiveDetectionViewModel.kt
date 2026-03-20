package com.example.deepfakecalldetector.ui.viewmodel

import android.app.Application
import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.deepfakecalldetector.api.DeepfakeDetectionRepository
import com.example.deepfakecalldetector.api.DeepfakeDetectionResult
import com.example.deepfakecalldetector.api.SegmentResult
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
        val predictionId: String = "",
        val segments: List<SegmentResult> = emptyList()
    ) : DetectionState()
    data class Error(val message: String) : DetectionState()
}

/**
 * ViewModel for Live Detection screen.
 * Uses viewModelScope for proper lifecycle-aware coroutine management.
 * Automatically cancels all coroutines when ViewModel is cleared.
 */
class LiveDetectionViewModel(application: Application) : AndroidViewModel(application) {
    
    companion object {
        private const val TAG = "LiveDetectionViewModel"
        private const val SAMPLE_RATE = 16000
        private const val ANALYSIS_DURATION_MS = 3000 // 3 seconds for faster real-time detection
    }
    
    private val context = application.applicationContext
    private val detectionRepository = DeepfakeDetectionRepository(context)
    
    private var audioRecord: AudioRecord? = null
    private var isListening = false
    private var listeningJob: Job? = null
    
    // UI State flows
    private val _detectionState = MutableStateFlow<DetectionState>(DetectionState.Idle)
    val detectionState: StateFlow<DetectionState> = _detectionState.asStateFlow()
    
    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()
    
    private val _elapsedTime = MutableStateFlow(0)
    val elapsedTime: StateFlow<Int> = _elapsedTime.asStateFlow()
    
    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()
    
    /**
     * Start listening and analyzing audio in real-time.
     * Uses viewModelScope for automatic cancellation.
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
            
            // Use viewModelScope for lifecycle-aware coroutine
            listeningJob = viewModelScope.launch(Dispatchers.IO) {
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
        
        try {
            while (isListening && currentCoroutineContext().isActive) {
                val buffer = ByteArray(bufferSize)
                val bytesRead = audioRecord?.read(buffer, 0, buffer.size) ?: 0
                
                if (bytesRead > 0) {
                    // Calculate audio level for visualization (on Default dispatcher for UI)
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
                        _isProcessing.value = true
                        
                        analyzeAudio(analysisBuffer.copyOf())
                        
                        // Reset for next chunk
                        bytesCollected = 0
                        startTime = System.currentTimeMillis()
                        _elapsedTime.value = 0
                        
                        // Minimal delay before next analysis for continuous monitoring
                        delay(100)
                        
                        if (isListening) {
                            _detectionState.value = DetectionState.Listening
                        }
                        _isProcessing.value = false
                    }
                }
                
                // Yield to prevent blocking
                yield()
                delay(10)
            }
        } catch (e: CancellationException) {
            Log.d(TAG, "Capture cancelled")
            throw e // Re-throw to properly cancel
        } catch (e: Exception) {
            Log.e(TAG, "Capture error: ${e.message}")
            _detectionState.value = DetectionState.Error(e.message ?: "Unknown error")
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
        return (rms / 32768f).coerceIn(0f, 1f)
    }
    
    private suspend fun analyzeAudio(audioData: ByteArray) {
        Log.d(TAG, "Analyzing ${audioData.size} bytes of audio via HuggingFace API")
        
        val result = detectionRepository.analyzeAudio(
            audioBytes = audioData,
            phoneNumber = "Live Detection",
            sampleRate = SAMPLE_RATE
        )
        
        when (result) {
            is DeepfakeDetectionResult.Success -> {
                Log.d(TAG, "Analysis result: label=${result.label}, confidence=${result.confidence}")
                
                _detectionState.value = DetectionState.Result(
                    isDeepfake = result.isDeepfake,
                    confidence = result.confidence,
                    label = result.label,
                    predictionId = result.predictionId,
                    segments = result.segments
                )
                
                // Show result briefly (1.5 seconds), then continue listening for faster feedback
                delay(1500)
                if (isListening) {
                    _detectionState.value = DetectionState.Listening
                }
            }
            
            is DeepfakeDetectionResult.Error -> {
                Log.e(TAG, "API error: ${result.message}")
                // Don't stop listening on API error, just show briefly and continue
                _detectionState.value = DetectionState.Error(result.message)
                delay(1000)
                if (isListening) {
                    _detectionState.value = DetectionState.Listening
                }
            }
        }
    }
    
    /**
     * Stop listening and release audio resources.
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
        _isProcessing.value = false
        
        Log.d(TAG, "Stopped listening")
    }
    
    /**
     * Run a test detection with simulated data.
     */
    fun runTestDetection(simulateDeepfake: Boolean) {
        viewModelScope.launch {
            _detectionState.value = DetectionState.Listening
            
            // Simulate listening
            for (i in 1..5) {
                _elapsedTime.value = i
                _audioLevel.value = (0.2f + kotlin.random.Random.nextFloat() * 0.6f)
                delay(1000)
            }
            
            _detectionState.value = DetectionState.Analyzing
            _isProcessing.value = true
            delay(2000)
            
            // Show result
            _detectionState.value = DetectionState.Result(
                isDeepfake = simulateDeepfake,
                confidence = if (simulateDeepfake) 0.87f else 0.12f,
                label = if (simulateDeepfake) "spoofed" else "bonafide"
            )
            _isProcessing.value = false
            
            // Save test result
            CallHistoryRepository.saveCallRecord("Test Mode", simulateDeepfake)
            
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
     * Called when ViewModel is cleared - automatically cancels all coroutines.
     */
    override fun onCleared() {
        super.onCleared()
        stopListening()
        Log.d(TAG, "ViewModel cleared, resources released")
    }
}
