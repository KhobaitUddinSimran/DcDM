package com.example.deepfakecalldetector.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.*

/**
 * Data class representing a call detection record.
 */
data class CallRecord(
    val id: String = "",
    val phoneNumber: String = "",
    val status: String = "In Progress", // "In Progress", "Verified", "Suspected Deepfake"
    val timestamp: Long = System.currentTimeMillis(),
    val date: String = "",
    val isDeepfake: Boolean = false,
    val userId: String = ""
) {
    // No-arg constructor for Firestore deserialization
    constructor() : this("", "", "In Progress", 0L, "", false, "")
    
    companion object {
        const val STATUS_IN_PROGRESS = "In Progress"
        const val STATUS_VERIFIED = "Verified"
        const val STATUS_SUSPECTED_DEEPFAKE = "Suspected Deepfake"
    }
}

/**
 * Repository for managing call detection history in Firebase Firestore.
 */
object CallHistoryRepository {
    
    private const val TAG = "CallHistoryRepository"
    private const val COLLECTION_CALLS = "call_history"
    
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    
    /**
     * Get the current user's ID, or null if not logged in.
     */
    private val currentUserId: String?
        get() = auth.currentUser?.uid
    
    /**
     * Save a new call record when a call starts.
     * Returns the document ID of the created record.
     */
    suspend fun startCallRecord(phoneNumber: String): String? {
        val userId = currentUserId ?: run {
            Log.e(TAG, "User not logged in, cannot save call record")
            return null
        }
        
        return try {
            val record = CallRecord(
                phoneNumber = phoneNumber,
                status = CallRecord.STATUS_IN_PROGRESS,
                timestamp = System.currentTimeMillis(),
                date = dateFormat.format(Date()),
                isDeepfake = false,
                userId = userId
            )
            
            val docRef = firestore.collection(COLLECTION_CALLS).add(record).await()
            Log.d(TAG, "Call record created with ID: ${docRef.id}")
            docRef.id
        } catch (e: Exception) {
            Log.e(TAG, "Error creating call record: ${e.message}")
            null
        }
    }
    
    /**
     * Update a call record with the detection result.
     */
    suspend fun updateCallResult(documentId: String, isDeepfake: Boolean): Boolean {
        return try {
            val status = if (isDeepfake) {
                CallRecord.STATUS_SUSPECTED_DEEPFAKE
            } else {
                CallRecord.STATUS_VERIFIED
            }
            
            firestore.collection(COLLECTION_CALLS)
                .document(documentId)
                .update(
                    mapOf(
                        "status" to status,
                        "isDeepfake" to isDeepfake
                    )
                ).await()
            
            Log.d(TAG, "Call record updated: $documentId -> $status")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error updating call record: ${e.message}")
            false
        }
    }
    
    /**
     * Save a complete call record (for immediate results).
     */
    suspend fun saveCallRecord(phoneNumber: String, isDeepfake: Boolean): Boolean {
        val userId = currentUserId ?: run {
            Log.e(TAG, "User not logged in, cannot save call record")
            return false
        }
        
        return try {
            val status = if (isDeepfake) {
                CallRecord.STATUS_SUSPECTED_DEEPFAKE
            } else {
                CallRecord.STATUS_VERIFIED
            }
            
            val record = CallRecord(
                phoneNumber = phoneNumber,
                status = status,
                timestamp = System.currentTimeMillis(),
                date = dateFormat.format(Date()),
                isDeepfake = isDeepfake,
                userId = userId
            )
            
            firestore.collection(COLLECTION_CALLS).add(record).await()
            Log.d(TAG, "Call record saved: $phoneNumber -> $status")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error saving call record: ${e.message}")
            false
        }
    }
    
    /**
     * Get all call records for the current user as a Flow (real-time updates).
     */
    fun getCallHistoryFlow(): Flow<List<CallRecord>> = callbackFlow {
        val userId = currentUserId
        
        if (userId == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        
        val listenerRegistration = firestore.collection(COLLECTION_CALLS)
            .whereEqualTo("userId", userId)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(50) // Limit results
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Error listening to call history: ${error.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                
                val records = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(CallRecord::class.java)?.copy(id = doc.id)
                } ?: emptyList()
                
                Log.d(TAG, "Received ${records.size} call records")
                trySend(records)
            }
        
        awaitClose {
            listenerRegistration.remove()
        }
    }
    
    /**
     * Get all call records for the current user (one-time fetch).
     */
    suspend fun getCallHistory(): List<CallRecord> {
        val userId = currentUserId ?: return emptyList()
        
        return try {
            val snapshot = firestore.collection(COLLECTION_CALLS)
                .whereEqualTo("userId", userId)
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .get()
                .await()
            
            snapshot.documents.mapNotNull { doc ->
                doc.toObject(CallRecord::class.java)?.copy(id = doc.id)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching call history: ${e.message}")
            emptyList()
        }
    }
    
    /**
     * Delete a call record.
     */
    suspend fun deleteCallRecord(documentId: String): Boolean {
        return try {
            firestore.collection(COLLECTION_CALLS)
                .document(documentId)
                .delete()
                .await()
            Log.d(TAG, "Call record deleted: $documentId")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting call record: ${e.message}")
            false
        }
    }
    
    /**
     * Get count of suspected deepfake calls.
     */
    suspend fun getDeepfakeCount(): Int {
        val userId = currentUserId ?: return 0
        
        return try {
            val snapshot = firestore.collection(COLLECTION_CALLS)
                .whereEqualTo("userId", userId)
                .whereEqualTo("isDeepfake", true)
                .get()
                .await()
            snapshot.size()
        } catch (e: Exception) {
            Log.e(TAG, "Error counting deepfakes: ${e.message}")
            0
        }
    }
}
