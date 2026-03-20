package com.example.deepfakecalldetector

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.example.deepfakecalldetector.audio.NotificationHelper
import com.example.deepfakecalldetector.ui.screens.LiveDetectionScreen
import com.example.deepfakecalldetector.ui.theme.DeepfakeCallDetectorTheme

class MainActivity : ComponentActivity() {

    // Permissions required for the app
    private val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.POST_NOTIFICATIONS
        )
    } else {
        arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG
        )
    }

    // Permission launcher
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.all { it.value }
        if (allGranted) {
            Toast.makeText(this, "All permissions granted", Toast.LENGTH_SHORT).show()
        } else {
            val deniedPermissions = permissions.filter { !it.value }.keys
            Toast.makeText(
                this,
                "Some permissions denied: ${deniedPermissions.joinToString()}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Create the notification channel
        NotificationHelper.createNotificationChannel(this)

        // Request permissions
        requestPermissionsIfNeeded()

        setContent {
            DeepfakeCallDetectorTheme {
                MainScreen()
            }
        }
    }

    private fun requestPermissionsIfNeeded() {
        val permissionsToRequest = requiredPermissions.filter { permission ->
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()

        if (permissionsToRequest.isNotEmpty()) {
            permissionLauncher.launch(permissionsToRequest)
        }
    }

    fun areAllPermissionsGranted(): Boolean {
        return requiredPermissions.all { permission ->
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
fun MainScreen() {
    // Remember navController to prevent recomposition issues
    val navController = rememberNavController()
    
    // Check if user is already logged in - only compute once
    val startDestination = remember {
        if (com.example.deepfakecalldetector.auth.AuthRepository.isLoggedIn) {
            "dashboard"
        } else {
            "welcome"
        }
    }

    // Stable navigation with optimized transitions
    NavHost(
        navController = navController, 
        startDestination = startDestination,
        enterTransition = { 
            fadeIn(animationSpec = tween(200)) + 
            slideInHorizontally(animationSpec = tween(200), initialOffsetX = { 50 }) 
        },
        exitTransition = { 
            fadeOut(animationSpec = tween(200)) + 
            slideOutHorizontally(animationSpec = tween(200), targetOffsetX = { -50 }) 
        },
        popEnterTransition = { 
            fadeIn(animationSpec = tween(200)) + 
            slideInHorizontally(animationSpec = tween(200), initialOffsetX = { -50 }) 
        },
        popExitTransition = { 
            fadeOut(animationSpec = tween(200)) + 
            slideOutHorizontally(animationSpec = tween(200), targetOffsetX = { 50 }) 
        }
    ) {
        composable("welcome") {
            WelcomeScreenContent { route -> 
                navController.navigate(route) {
                    // Prevent multiple back stack entries
                    launchSingleTop = true
                }
            }
        }
        composable("login") {
            LoginScreen(navController, userType = null)
        }
        composable("signup") {
            SignUpScreen(
                onSignUpComplete = { 
                    navController.navigate("dashboard") {
                        popUpTo("welcome") { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onNavigateToLogin = { 
                    navController.navigate("login") {
                        launchSingleTop = true
                    }
                }
            )
        }
        composable("forgotPassword") {
            ForgotPasswordScreens { navController.popBackStack() }
        }
        composable("dashboard") {
            DashboardScreen(
                onLogout = {
                    com.example.deepfakecalldetector.auth.AuthRepository.signOut()
                    navController.navigate("welcome") {
                        popUpTo("dashboard") { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onNavigateToLiveDetection = {
                    navController.navigate("liveDetection") {
                        launchSingleTop = true
                    }
                }
            )
        }
        composable("liveDetection") {
            LiveDetectionScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}


@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    DeepfakeCallDetectorTheme {
        MainScreen()
    }
}