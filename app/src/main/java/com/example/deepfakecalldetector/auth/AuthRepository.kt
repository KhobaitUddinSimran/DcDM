package com.example.deepfakecalldetector.auth

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.tasks.await

/**
 * Repository for handling Firebase Authentication operations.
 */
object AuthRepository {

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()

    /**
     * Get the currently signed-in user, or null if not signed in.
     */
    val currentUser: FirebaseUser?
        get() = auth.currentUser

    /**
     * Check if a user is currently signed in.
     */
    val isLoggedIn: Boolean
        get() = auth.currentUser != null
    
    /**
     * Get the display name of the current user.
     */
    val displayName: String?
        get() = auth.currentUser?.displayName

    /**
     * Sign up a new user with email, password, and username.
     * @return Result with FirebaseUser on success, or exception on failure.
     */
    suspend fun signUp(email: String, password: String, username: String = ""): Result<FirebaseUser> {
        return try {
            val result = auth.createUserWithEmailAndPassword(email, password).await()
            result.user?.let { user ->
                // Update the user profile with the username
                if (username.isNotBlank()) {
                    val profileUpdates = userProfileChangeRequest {
                        displayName = username
                    }
                    user.updateProfile(profileUpdates).await()
                }
                Result.success(user)
            } ?: Result.failure(Exception("User creation failed"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Sign in an existing user with email and password.
     * @return Result with FirebaseUser on success, or exception on failure.
     */
    suspend fun signIn(email: String, password: String): Result<FirebaseUser> {
        return try {
            val result = auth.signInWithEmailAndPassword(email, password).await()
            result.user?.let {
                Result.success(it)
            } ?: Result.failure(Exception("Sign in failed"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Send a password reset email to the given email address.
     * @return Result with Unit on success, or exception on failure.
     */
    suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        return try {
            auth.sendPasswordResetEmail(email).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Sign out the current user.
     */
    fun signOut() {
        auth.signOut()
    }

    /**
     * Get a user-friendly error message from Firebase Auth exceptions.
     */
    fun getErrorMessage(exception: Throwable): String {
        return when {
            exception.message?.contains("email address is badly formatted") == true ->
                "Please enter a valid email address"
            exception.message?.contains("password is invalid") == true ->
                "Incorrect password"
            exception.message?.contains("no user record") == true ->
                "No account found with this email"
            exception.message?.contains("email address is already in use") == true ->
                "An account already exists with this email"
            exception.message?.contains("password should be at least 6 characters") == true ->
                "Password must be at least 6 characters"
            exception.message?.contains("network error") == true ->
                "Network error. Please check your connection"
            else -> exception.message ?: "An error occurred"
        }
    }
}
