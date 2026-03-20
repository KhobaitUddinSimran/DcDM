package com.example.deepfakecalldetector.api

/**
 * Segment-level prediction result.
 * Each segment represents a chunk of audio analyzed independently.
 */
data class SegmentResult(
    val index: Int,
    val start: Double,
    val end: Double,
    val confidence: Double,
    val result: String // "bonafide" or "spoofed"
)

/**
 * Standard result classification constants used across the app.
 */
object DetectionLabel {
    const val BONAFIDE = "bonafide"                    // Authentic/real audio
    const val SPOOFED = "spoofed"                      // Deepfake/synthetic audio
    const val PARTIALLY_SPOOFED = "partially_spoofed"  // Mixed content
}

/**
 * Extension to check if a segment is spoofed.
 */
fun SegmentResult.isSpoofed(): Boolean {
    return result == DetectionLabel.SPOOFED
}

/**
 * Extension to format segment time range.
 */
fun SegmentResult.getTimeRange(): String {
    return "${start.toInt()}s - ${end.toInt()}s"
}
