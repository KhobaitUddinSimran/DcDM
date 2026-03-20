package com.example.deepfakecalldetector.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Records audio from device microphone for deepfake detection.
 * Uses proper coroutine lifecycle management to prevent memory leaks.
 * 
 * @param context Android context
 * @param onAudioData Callback for audio data chunks
 * @param externalScope Optional external CoroutineScope for lifecycle management
 */
class AudioRecorder(
    private val context: Context, 
    private val onAudioData: (ByteArray) -> Unit,
    externalScope: CoroutineScope? = null
) {

    companion object {
        private const val TAG = "AudioRecorder"
        const val SAMPLE_RATE = 16000 // 16 kHz is standard for speech analysis
        private const val CHUNK_DURATION_MS = 3000 // Send audio chunks every 3 seconds
    }

    private var audioRecord: AudioRecord? = null
    private val isRecording = AtomicBoolean(false)
    
    // Use external scope if provided (from Service), otherwise create owned scope
    private val ownedScope = externalScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ownsScope = externalScope == null
    private var recordingJob: Job? = null

    fun startRecording() {
        if (isRecording.get()) {
            Log.w(TAG, "Already recording")
            return
        }

        val bufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.e(TAG, "RECORD_AUDIO permission not granted")
            return
        }

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize")
                return
            }

            audioRecord?.startRecording()
            isRecording.set(true)
            Log.d(TAG, "Recording started")

            // Calculate buffer size for chunk duration
            val chunkBufferSize = (SAMPLE_RATE * 2 * CHUNK_DURATION_MS) / 1000 // 2 bytes per sample (16-bit)
            
            recordingJob = ownedScope.launch {
                val chunkBuffer = ByteArray(chunkBufferSize)
                var bytesRead = 0

                try {
                    while (isActive && isRecording.get()) {
                        val buffer = ByteArray(bufferSize)
                        val read = audioRecord?.read(buffer, 0, buffer.size) ?: 0

                        if (read > 0) {
                            // Accumulate data into chunk buffer
                            val remainingSpace = chunkBufferSize - bytesRead
                            val bytesToCopy = minOf(read, remainingSpace)
                            
                            System.arraycopy(buffer, 0, chunkBuffer, bytesRead, bytesToCopy)
                            bytesRead += bytesToCopy

                            // When chunk buffer is full, send it for processing
                            if (bytesRead >= chunkBufferSize) {
                                onAudioData(chunkBuffer.copyOf())
                                bytesRead = 0
                                Log.d(TAG, "Audio chunk sent for processing: ${chunkBuffer.size} bytes")
                            }
                        }
                        
                        // Yield to prevent tight loop
                        yield()
                    }
                } catch (e: CancellationException) {
                    Log.d(TAG, "Recording job cancelled")
                    throw e // Re-throw for proper cancellation handling
                } catch (e: Exception) {
                    Log.e(TAG, "Error during recording: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error starting recording: ${e.message}")
            stopRecording()
        }
    }

    fun stopRecording() {
        isRecording.set(false)
        recordingJob?.cancel()
        recordingJob = null
        
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping recording: ${e.message}")
        }
        
        audioRecord = null
        Log.d(TAG, "Recording stopped")
    }

    /**
     * Release all resources. MUST be called when AudioRecorder is no longer needed.
     */
    fun release() {
        stopRecording()
        if (ownsScope) {
            ownedScope.cancel()
            Log.d(TAG, "AudioRecorder scope cancelled")
        }
    }
    
    /**
     * Check if currently recording.
     */
    fun isCurrentlyRecording(): Boolean = isRecording.get()
}
