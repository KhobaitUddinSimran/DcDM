package com.example.deepfakecalldetector.api

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

/**
 * Retrofit service interface for the Hugging Face Gradio Space API.
 * 
 * Gradio exposes a REST API at /api/predict for each interface.
 * Audio files are uploaded via the /upload endpoint first, then the
 * file path is passed to /api/predict.
 * 
 * Flow:
 * 1. Upload file to /upload → get file path
 * 2. Call /api/predict with the file path → get detection result
 */
interface HuggingFaceApiService {

    /**
     * Upload an audio file to the Gradio Space.
     * Returns a list of uploaded file metadata.
     */
    @Multipart
    @POST("upload")
    suspend fun uploadFile(
        @Part file: MultipartBody.Part
    ): Response<List<String>>

    /**
     * Call the Gradio predict endpoint with uploaded file path.
     * 
     * Request body format:
     * {
     *   "data": [{"path": "/tmp/uploaded_file.wav", "meta": {"_type": "gradio.FileData"}}]
     * }
     */
    @POST("api/predict")
    suspend fun predict(
        @Body request: GradioPredictRequest
    ): Response<GradioPredictResponse>

    /**
     * Alternative: Direct call using the Gradio call API.
     * Some Spaces use /call/predict + /call/predict/{hash} pattern.
     */
    @POST("call/predict")
    suspend fun callPredict(
        @Body request: GradioPredictRequest
    ): Response<GradioCallResponse>

    /**
     * Get result from a queued call.
     */
    @GET("call/predict/{hash}")
    @Streaming
    suspend fun getCallResult(
        @Path("hash") hash: String
    ): Response<okhttp3.ResponseBody>
}

/**
 * Request body for Gradio /api/predict endpoint.
 */
data class GradioPredictRequest(
    val data: List<Any>
)

/**
 * File data format for Gradio API.
 */
data class GradioFileData(
    val path: String,
    val meta: GradioFileMeta = GradioFileMeta()
)

data class GradioFileMeta(
    val _type: String = "gradio.FileData"
)

/**
 * Response from Gradio /api/predict endpoint.
 * data[0] = detection result JSON, data[1] = display text
 */
data class GradioPredictResponse(
    val data: List<Any?>
)

/**
 * Response from Gradio /call/predict endpoint.
 * Returns an event hash that can be used to poll for results.
 */
data class GradioCallResponse(
    val event_id: String?
)
