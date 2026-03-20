package com.example.deepfakecalldetector.audio

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class CallAccessibilityService : AccessibilityService() {

    // Service-scoped coroutine scope for lifecycle management
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var audioRecorder: AudioRecorder? = null
    private var audioProcessor: AudioProcessor? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.let {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                val className = event.className?.toString()
                Log.d("CallAccessibilityService", "Window changed: $className")

                // Detect dialer or call screens
                if (className?.contains("com.android.incallui") == true) {
                    Log.d("CallAccessibilityService", "Call screen detected!")
                    startAudioRecording()
                }
            }
        }
    }

    override fun onInterrupt() {
        Log.d("CallAccessibilityService", "Service interrupted.")
        stopAudioRecording()
    }

    private fun startAudioRecording() {
        val context = applicationContext
        
        // Create processor with service scope
        audioProcessor = AudioProcessor(
            context = context,
            phoneNumber = "Accessibility Call",
            onResult = { isDeepfake ->
                Log.d("CallAccessibilityService", "Deepfake result: $isDeepfake")
            },
            externalScope = serviceScope
        )
        
        // Create recorder with service scope
        audioRecorder = AudioRecorder(
            context = context,
            onAudioData = { audioData ->
                audioProcessor?.processAudioData(audioData)
            },
            externalScope = serviceScope
        )
        audioRecorder?.startRecording()
    }

    private fun stopAudioRecording() {
        audioRecorder?.stopRecording()
        audioRecorder = null
        audioProcessor?.release()
        audioProcessor = null
    }
    
    override fun onDestroy() {
        super.onDestroy()
        stopAudioRecording()
        serviceScope.cancel()
        Log.d("CallAccessibilityService", "Service destroyed, resources released")
    }
}
