package com.example.deepfakecalldetector.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.annotation.RequiresApi
import com.example.deepfakecalldetector.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Foreground Service for recording and analyzing audio during calls.
 * Uses proper lifecycle management for coroutines to prevent memory leaks.
 */
class AudioRecordingService : Service() {

    companion object {
        private const val TAG = "AudioRecordingService"
        const val ACTION_DEEPFAKE_DETECTED = "com.example.deepfakecalldetector.DEEPFAKE_DETECTED"
        const val ACTION_ANALYSIS_STARTED = "com.example.deepfakecalldetector.ANALYSIS_STARTED"
    }

    // Service-scoped CoroutineScope - cancelled when service is destroyed
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    
    private var audioRecorder: AudioRecorder? = null
    private var audioProcessor: AudioProcessor? = null
    private var phoneNumber: String = "Unknown"

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            createNotificationChannel()
        }
        startForeground(1, createNotification())
        Log.d(TAG, "Service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        phoneNumber = intent?.getStringExtra("phone_number") ?: "Unknown"
        Log.d(TAG, "Recording started for: $phoneNumber")
        
        // Broadcast that analysis has started
        broadcastAnalysisStarted()

        startAudioRecording()

        return START_STICKY
    }
    
    private fun broadcastAnalysisStarted() {
        val intent = Intent(ACTION_ANALYSIS_STARTED).apply {
            putExtra("phoneNumber", phoneNumber)
            setPackage(packageName)
        }
        sendBroadcast(intent)
        Log.d(TAG, "Broadcast sent: Analysis started for $phoneNumber")
    }

    private fun startAudioRecording() {
        // Pass service scope to AudioProcessor for lifecycle management
        audioProcessor = AudioProcessor(
            context = applicationContext, 
            phoneNumber = phoneNumber,
            onResult = { isDeepfake ->
                Log.d(TAG, "Deepfake detection result: $isDeepfake")
                broadcastDeepfakeResult(isDeepfake)
            },
            externalScope = serviceScope
        )

        // Pass service scope to AudioRecorder for lifecycle management
        audioRecorder = AudioRecorder(
            context = applicationContext,
            onAudioData = { audioData ->
                audioProcessor?.processAudioData(audioData)
            },
            externalScope = serviceScope
        )
        audioRecorder?.startRecording()
    }

    private fun broadcastDeepfakeResult(isDeepfake: Boolean) {
        val intent = Intent(ACTION_DEEPFAKE_DETECTED).apply {
            putExtra("isDeepfake", isDeepfake)
            putExtra("phoneNumber", phoneNumber)
            setPackage(packageName) // Explicit broadcast for security
        }
        sendBroadcast(intent)
        Log.d(TAG, "Broadcast sent: isDeepfake=$isDeepfake")
    }

    override fun onDestroy() {
        super.onDestroy()
        
        // Stop recording first
        audioRecorder?.stopRecording()
        audioRecorder = null
        
        // Release processor
        audioProcessor?.release()
        audioProcessor = null
        
        // Cancel all coroutines in service scope
        serviceScope.cancel()
        
        Log.d(TAG, "Service destroyed, all resources released")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @RequiresApi(Build.VERSION_CODES.O)
    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            "AudioServiceChannel",
            "Audio Service Channel",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }

    private fun createNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, "AudioServiceChannel")
                .setContentTitle("Recording Call")
                .setContentText("Analyzing audio for deepfake detection...")
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Recording Call")
                .setContentText("Analyzing audio for deepfake detection...")
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                .build()
        }
    }
}