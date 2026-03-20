package com.example.deepfakecalldetector

import android.app.Application
import android.util.Log
import com.example.deepfakecalldetector.api.HuggingFaceApiClient

/**
 * Application class for Deepfake Call Detector.
 * Initializes global configurations and API clients.
 */
class DeepfakeCallDetectorApp : Application() {

    companion object {
        private const val TAG = "DeepfakeCallDetectorApp"
    }

    override fun onCreate() {
        super.onCreate()
        
        // =====================================================
        // PRIMARY: HuggingFace Space (Wav2Vec2 Model - FREE)
        // Deploy the huggingface-space/ folder to HF Spaces,
        // then set your Space URL below.
        // =====================================================
        val hfSpaceUrl = BuildConfig.HF_SPACE_URL
        if (hfSpaceUrl.isNotEmpty()) {
            HuggingFaceApiClient.setSpaceUrl(hfSpaceUrl)
            Log.d(TAG, "HuggingFace API client initialized: $hfSpaceUrl")
        } else {
            Log.w(TAG, "HF_SPACE_URL not set - detection will use offline/demo mode")
        }
    }
}
