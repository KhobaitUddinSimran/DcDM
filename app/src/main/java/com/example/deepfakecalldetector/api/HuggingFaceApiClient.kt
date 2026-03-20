package com.example.deepfakecalldetector.api

import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Singleton client for the Hugging Face Space Deepfake Detection API.
 * 
 * This calls our custom Gradio Space running MelodyMachine/Deepfake-audio-detection-V2.
 * 
 * !! IMPORTANT !!
 * After deploying the HF Space, update the BASE_URL below with your Space URL:
 * Format: https://<your-username>-dcdm-deepfake-api.hf.space/
 */
object HuggingFaceApiClient {

    private const val TAG = "HFApiClient"
    
    // =====================================================
    // 🔧 CONFIGURE THIS: Your Hugging Face Space URL
    // After deploying, replace with your actual Space URL
    // =====================================================
    private var baseUrl: String = "https://YOUR_USERNAME-dcdm-deepfake-api.hf.space/"
    
    private val gson = Gson()
    
    private val loggingInterceptor = HttpLoggingInterceptor { message ->
        if (message.length < 1000) {
            Log.d(TAG, message)
        }
    }.apply {
        level = HttpLoggingInterceptor.Level.BODY
    }
    
    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(loggingInterceptor)
        .addInterceptor { chain ->
            val request = chain.request()
            Log.d(TAG, "Request to: ${request.url}")
            try {
                val response = chain.proceed(request)
                Log.d(TAG, "Response: ${response.code} from ${request.url}")
                response
            } catch (e: Exception) {
                Log.e(TAG, "Network error: ${e.javaClass.simpleName} - ${e.message}")
                throw e
            }
        }
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)   // Model inference can take time
        .writeTimeout(60, TimeUnit.SECONDS)   // Audio upload might be slow
        .retryOnConnectionFailure(true)
        .build()
    
    private var retrofit: Retrofit = buildRetrofit()
    private var apiService: HuggingFaceApiService = retrofit.create(HuggingFaceApiService::class.java)
    
    private fun buildRetrofit(): Retrofit {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }
    
    /**
     * Set the Hugging Face Space URL.
     * Call this during app initialization.
     * 
     * @param url Full URL of your HF Space (e.g., "https://username-dcdm-deepfake-api.hf.space/")
     */
    fun setSpaceUrl(url: String) {
        baseUrl = if (url.endsWith("/")) url else "$url/"
        retrofit = buildRetrofit()
        apiService = retrofit.create(HuggingFaceApiService::class.java)
        Log.d(TAG, "HF Space URL set to: $baseUrl")
    }
    
    /**
     * Get the current Space URL.
     */
    fun getSpaceUrl(): String = baseUrl
    
    /**
     * Check if the Space URL has been configured.
     */
    fun isConfigured(): Boolean {
        return !baseUrl.contains("YOUR_USERNAME")
    }
    
    /**
     * Submit audio file for deepfake prediction via HF Space.
     * 
     * Uses the Gradio /call/predict + SSE polling pattern:
     * 1. POST /call/predict with file data → get event_id
     * 2. GET /call/predict/{event_id} → SSE stream with result
     * 
     * Falls back to /api/predict if /call/predict is not available.
     * 
     * @param file Audio file (WAV preferred, 16kHz mono)
     * @return Result with prediction response or error
     */
    suspend fun predictDeepfake(file: File): Result<HuggingFacePredictionResponse> {
        if (!isConfigured()) {
            return Result.failure(Exception("HF Space URL not configured. Set your Space URL in DeepfakeCallDetectorApp."))
        }
        
        return try {
            Log.d(TAG, "Starting prediction for file: ${file.name} (${file.length()} bytes)")
            
            // Step 1: Upload the file
            val uploadedPath = uploadFile(file)
            if (uploadedPath == null) {
                return Result.failure(Exception("File upload failed"))
            }
            Log.d(TAG, "File uploaded to: $uploadedPath")
            
            // Step 2: Call predict with the uploaded file path
            val result = callPredictWithFile(uploadedPath)
            result
            
        } catch (e: Exception) {
            Log.e(TAG, "Prediction failed", e)
            Result.failure(e)
        }
    }
    
    /**
     * Upload a file to the Gradio Space.
     * Returns the server-side file path.
     */
    private suspend fun uploadFile(file: File): String? {
        return try {
            val mediaType = "audio/wav".toMediaTypeOrNull()
            val requestFile = file.asRequestBody(mediaType)
            val filePart = MultipartBody.Part.createFormData("files", file.name, requestFile)
            
            val response = apiService.uploadFile(filePart)
            
            if (response.isSuccessful && response.body() != null) {
                val paths = response.body()!!
                if (paths.isNotEmpty()) {
                    paths[0] // Return the first uploaded file path
                } else {
                    Log.e(TAG, "Upload returned empty paths")
                    null
                }
            } else {
                Log.e(TAG, "Upload failed: ${response.code()} - ${response.errorBody()?.string()}")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Upload error", e)
            null
        }
    }
    
    /**
     * Call /call/predict with uploaded file path and poll for results via SSE.
     */
    private suspend fun callPredictWithFile(filePath: String): Result<HuggingFacePredictionResponse> {
        return try {
            // Build the Gradio request with file reference
            val fileData = GradioFileData(path = filePath)
            val request = GradioPredictRequest(data = listOf(fileData))
            
            // Step 1: Initiate the call
            val callResponse = apiService.callPredict(request)
            
            if (!callResponse.isSuccessful || callResponse.body()?.event_id == null) {
                // Fallback: try /api/predict directly
                Log.w(TAG, "/call/predict failed, trying /api/predict fallback")
                return callApiPredict(filePath)
            }
            
            val eventId = callResponse.body()!!.event_id!!
            Log.d(TAG, "Prediction queued with event_id: $eventId")
            
            // Step 2: Poll for result via SSE
            val resultResponse = apiService.getCallResult(eventId)
            
            if (!resultResponse.isSuccessful || resultResponse.body() == null) {
                return Result.failure(Exception("Failed to get prediction result: ${resultResponse.code()}"))
            }
            
            // Parse SSE response
            val responseBody = resultResponse.body()!!
            val reader = BufferedReader(InputStreamReader(responseBody.byteStream()))
            var resultJson: String? = null
            
            reader.use {
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    if (line?.startsWith("data:") == true) {
                        val data = line!!.removePrefix("data:").trim()
                        if (data.isNotEmpty() && data != "[DONE]") {
                            resultJson = data
                        }
                    }
                }
            }
            
            if (resultJson == null) {
                return Result.failure(Exception("No result data in SSE response"))
            }
            
            // Parse the result - it's an array where first element is our prediction
            Log.d(TAG, "SSE result: $resultJson")
            val dataArray = gson.fromJson<List<Any>>(resultJson, object : TypeToken<List<Any>>() {}.type)
            
            if (dataArray.isNotEmpty()) {
                val predictionJson = gson.toJson(dataArray[0])
                val prediction = gson.fromJson(predictionJson, HuggingFacePredictionResponse::class.java)
                Log.d(TAG, "Prediction successful: ${prediction.predictionId}")
                Result.success(prediction)
            } else {
                Result.failure(Exception("Empty prediction result"))
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "callPredict error", e)
            // Fallback to /api/predict
            callApiPredict(filePath)
        }
    }
    
    /**
     * Fallback: Call /api/predict directly.
     */
    private suspend fun callApiPredict(filePath: String): Result<HuggingFacePredictionResponse> {
        return try {
            val fileData = GradioFileData(path = filePath)
            val request = GradioPredictRequest(data = listOf(fileData))
            
            val response = apiService.predict(request)
            
            if (response.isSuccessful && response.body() != null) {
                val gradioResponse = response.body()!!
                if (gradioResponse.data.isNotEmpty() && gradioResponse.data[0] != null) {
                    val predictionJson = gson.toJson(gradioResponse.data[0])
                    val prediction = gson.fromJson(predictionJson, HuggingFacePredictionResponse::class.java)
                    Log.d(TAG, "/api/predict successful: ${prediction.predictionId}")
                    Result.success(prediction)
                } else {
                    Result.failure(Exception("Empty prediction data"))
                }
            } else {
                val errorBody = response.errorBody()?.string() ?: "Unknown error"
                Log.e(TAG, "/api/predict error: ${response.code()} - $errorBody")
                Result.failure(Exception("API Error ${response.code()}: $errorBody"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "/api/predict failed", e)
            Result.failure(e)
        }
    }
}
