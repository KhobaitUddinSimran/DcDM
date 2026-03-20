package com.example.deepfakecalldetector

import android.util.Base64

/**
 * Request model for deepfake detection API.
 * Audio data is encoded as Base64 string for proper JSON transmission.
 */
data class AudioRequest(
    val audioData: String, // Base64 encoded audio data
    val sampleRate: Int = 16000,
    val format: String = "pcm_16bit"
) {
    companion object {
        /**
         * Create an AudioRequest from raw audio bytes.
         * Converts ByteArray to Base64 encoded string.
         */
        fun fromBytes(audioBytes: ByteArray): AudioRequest {
            val base64Audio = Base64.encodeToString(audioBytes, Base64.NO_WRAP)
            return AudioRequest(audioData = base64Audio)
        }
    }
}
