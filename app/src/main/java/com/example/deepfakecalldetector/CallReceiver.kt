package com.example.deepfakecalldetector

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.deepfakecalldetector.audio.AudioRecordingService

/**
 * BroadcastReceiver to detect incoming and outgoing phone calls.
 * Starts the AudioRecordingService when a call is active.
 */
class CallReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "CallReceiver"
        private var lastState = TelephonyManager.CALL_STATE_IDLE
        private var isIncoming = false
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
            val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

            val state = when (stateStr) {
                TelephonyManager.EXTRA_STATE_IDLE -> TelephonyManager.CALL_STATE_IDLE
                TelephonyManager.EXTRA_STATE_OFFHOOK -> TelephonyManager.CALL_STATE_OFFHOOK
                TelephonyManager.EXTRA_STATE_RINGING -> TelephonyManager.CALL_STATE_RINGING
                else -> TelephonyManager.CALL_STATE_IDLE
            }

            onCallStateChanged(context, state, number)
        }
    }

    private fun onCallStateChanged(context: Context, state: Int, number: String?) {
        if (lastState == state) {
            // No change
            return
        }

        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                // Incoming call started ringing
                isIncoming = true
                Log.d(TAG, "Incoming call from: $number")
            }

            TelephonyManager.CALL_STATE_OFFHOOK -> {
                // Call answered (either incoming or outgoing)
                if (lastState == TelephonyManager.CALL_STATE_RINGING) {
                    // Incoming call answered
                    Log.d(TAG, "Incoming call answered")
                } else {
                    // Outgoing call started
                    isIncoming = false
                    Log.d(TAG, "Outgoing call started to: $number")
                }
                // Start recording service
                startRecordingService(context, number)
            }

            TelephonyManager.CALL_STATE_IDLE -> {
                // Call ended
                when (lastState) {
                    TelephonyManager.CALL_STATE_RINGING -> {
                        // Missed call
                        Log.d(TAG, "Missed call from: $number")
                    }
                    TelephonyManager.CALL_STATE_OFFHOOK -> {
                        // Call ended
                        Log.d(TAG, "Call ended")
                        stopRecordingService(context)
                    }
                }
            }
        }

        lastState = state
    }

    private fun startRecordingService(context: Context, phoneNumber: String?) {
        Log.d(TAG, "Starting AudioRecordingService")
        val serviceIntent = Intent(context, AudioRecordingService::class.java).apply {
            putExtra("phone_number", phoneNumber ?: "Unknown")
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }

    private fun stopRecordingService(context: Context) {
        Log.d(TAG, "Stopping AudioRecordingService")
        val serviceIntent = Intent(context, AudioRecordingService::class.java)
        context.stopService(serviceIntent)
    }
}
