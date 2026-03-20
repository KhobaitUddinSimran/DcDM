package com.example.deepfakecalldetector.api

import com.google.gson.annotations.SerializedName

/**
 * ============================================================
 * Hugging Face Space API Response Models
 * For: MelodyMachine/Deepfake-audio-detection-V2 (Wav2Vec2)
 * ============================================================
 *
 * The Gradio API returns a wrapper with a "data" array.
 * data[0] = JSON result, data[1] = display text
 */

/**
 * Wrapper for Gradio API response.
 * Gradio endpoints return { "data": [...] }
 */
data class GradioApiResponse(
    val data: List<Any?>
)

/**
 * The actual prediction result from our HF Space.
 * This matches the JSON returned by our app.py's detect_deepfake().
 */
data class HuggingFacePredictionResponse(
    @SerializedName("prediction_id") val predictionId: String,
    val global: HFGlobalResult?,
    val segments: List<HFSegmentResult>?,
    val model: String?,
    @SerializedName("audio_duration") val audioDuration: Double?,
    @SerializedName("processing_time") val processingTime: Double?,
    val warnings: List<String>?,
    val error: String? = null
)

/**
 * Global prediction result from HF model.
 */
data class HFGlobalResult(
    val result: String,         // "bonafide" or "spoofed"
    val confidence: Double,     // 0.0 - 1.0
    @SerializedName("all_probabilities") val allProbabilities: Map<String, Double>?
)

/**
 * Segment-level prediction from HF model.
 */
data class HFSegmentResult(
    val index: Int,
    val start: Double,
    val end: Double,
    val result: String,
    val confidence: Double
)

/**
 * Extension to check if HF result indicates deepfake.
 */
fun HFGlobalResult.isDeepfake(): Boolean {
    return result.lowercase() in listOf("spoofed", "spoof", "fake", "1")
}

/**
 * Extension to convert HFSegmentResult to the existing SegmentResult format.
 * This allows seamless integration with existing UI code.
 */
fun HFSegmentResult.toSegmentResult(): SegmentResult {
    return SegmentResult(
        index = this.index,
        start = this.start,
        end = this.end,
        confidence = this.confidence,
        result = this.result
    )
}

/**
 * Extension to convert the full HF response to existing format used by the app.
 * This bridges the HF model output to the existing DeepfakeDetectionResult.
 */
fun HuggingFacePredictionResponse.toDetectionResult(): DeepfakeDetectionResult {
    // Check for API errors
    if (error != null) {
        return DeepfakeDetectionResult.Error(error)
    }
    
    val globalResult = global ?: return DeepfakeDetectionResult.Error("No prediction result")
    
    val isDeepfake = globalResult.isDeepfake()
    val label = globalResult.result
    
    return DeepfakeDetectionResult.Success(
        isDeepfake = isDeepfake,
        confidence = globalResult.confidence.toFloat(),
        label = label,
        predictionId = predictionId,
        segments = segments?.map { it.toSegmentResult() } ?: emptyList(),
        audioDuration = audioDuration ?: 0.0,
        processingTime = processingTime ?: 0.0,
        model = model ?: "wav2vec2-deepfake-v2",
        warnings = warnings ?: emptyList()
    )
}
