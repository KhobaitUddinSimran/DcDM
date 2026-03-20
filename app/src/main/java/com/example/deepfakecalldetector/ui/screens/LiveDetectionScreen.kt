package com.example.deepfakecalldetector.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.deepfakecalldetector.ui.viewmodel.DetectionState
import com.example.deepfakecalldetector.ui.viewmodel.LiveDetectionViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveDetectionScreen(
    onNavigateBack: () -> Unit,
    viewModel: LiveDetectionViewModel = viewModel()
) {
    // Collect state from ViewModel (lifecycle-aware)
    val detectionState by viewModel.detectionState.collectAsState()
    val audioLevel by viewModel.audioLevel.collectAsState()
    val elapsedTime by viewModel.elapsedTime.collectAsState()
    
    // No need for DisposableEffect - ViewModel handles cleanup in onCleared()
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Live Detection") },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.stopListening()
                        onNavigateBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            
            // Instructions Card
            InstructionCard()
            
            Spacer(modifier = Modifier.height(8.dp))
            
            // Main Detection Area
            DetectionStatusArea(
                detectionState = detectionState,
                audioLevel = audioLevel,
                elapsedTime = elapsedTime
            )
            
            Spacer(modifier = Modifier.weight(1f))
            
            // Control Button
            ControlButtonsSection(
                detectionState = detectionState,
                onStartClick = { viewModel.startListening() },
                onStopClick = { viewModel.stopListening() }
            )
            
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun InstructionCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "How to Use",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "1. Put your phone on speaker during a call\n" +
                "2. Tap 'Start Detection' to begin analyzing\n" +
                "3. Get real-time deepfake detection results\n" +
                "4. Stay protected while on the call",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun DetectionStatusArea(
    detectionState: DetectionState,
    audioLevel: Float,
    elapsedTime: Int
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    
    val isActive = detectionState is DetectionState.Listening || 
                   detectionState is DetectionState.Analyzing
    
    val backgroundColor by animateColorAsState(
        targetValue = when (detectionState) {
            is DetectionState.Idle -> MaterialTheme.colorScheme.surfaceVariant
            is DetectionState.Listening -> Color(0xFF2196F3) // Blue
            is DetectionState.Analyzing -> Color(0xFFFF9800) // Orange
            is DetectionState.Result -> if (detectionState.isDeepfake) Color(0xFFF44336) else Color(0xFF4CAF50)
            is DetectionState.Error -> Color(0xFFF44336)
        },
        animationSpec = tween(500),
        label = "bgColor"
    )
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Status Circle
        Box(
            modifier = Modifier
                .size(180.dp)
                .scale(if (isActive) pulseScale else 1f)
                .clip(CircleShape)
                .background(backgroundColor),
            contentAlignment = Alignment.Center
        ) {
            when (detectionState) {
                is DetectionState.Idle -> {
                    Icon(
                        Icons.Default.MicOff,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = Color.White
                    )
                }
                is DetectionState.Listening -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = Color.White
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "${elapsedTime}s / 3s",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                is DetectionState.Analyzing -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(64.dp),
                        color = Color.White,
                        strokeWidth = 4.dp
                    )
                }
                is DetectionState.Result -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            if (detectionState.isDeepfake) Icons.Default.Warning else Icons.Default.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = Color.White
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            if (detectionState.isDeepfake) "FAKE" else "REAL",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                is DetectionState.Error -> {
                    Icon(
                        Icons.Default.Error,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = Color.White
                    )
                }
            }
        }
        
        // Status Text
        Text(
            text = when (detectionState) {
                is DetectionState.Idle -> "Ready to start"
                is DetectionState.Listening -> "Listening..."
                is DetectionState.Analyzing -> "Analyzing audio..."
                is DetectionState.Result -> {
                    val offlineNote = if (detectionState.predictionId.startsWith("offline")) " (Demo)" else ""
                    if (detectionState.isDeepfake) "⚠️ Deepfake Detected!$offlineNote" 
                    else "✓ Voice appears authentic$offlineNote"
                }
                is DetectionState.Error -> {
                    if (detectionState.message.contains("offline", ignoreCase = true) ||
                        detectionState.message.contains("timeout", ignoreCase = true)) {
                        "⚠️ API unavailable - Demo mode"
                    } else {
                        "Error: ${detectionState.message}"
                    }
                }
            },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
        
        // Audio Level Indicator
        if (isActive) {
            AudioLevelIndicator(level = audioLevel)
        }
    }
}

@Composable
private fun AudioLevelIndicator(level: Float) {
    val barCount = 20
    val animatedLevel by animateFloatAsState(
        targetValue = level,
        animationSpec = tween(50),
        label = "audioLevel"
    )
    
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .padding(horizontal = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(barCount) { index ->
            val threshold = index.toFloat() / barCount
            val isActive = animatedLevel > threshold
            val barHeight = if (isActive) {
                ((animatedLevel - threshold) * 2).coerceIn(0.3f, 1f)
            } else {
                0.3f
            }
            
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(barHeight)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (isActive) {
                            when {
                                index < barCount * 0.6 -> Color(0xFF4CAF50)
                                index < barCount * 0.8 -> Color(0xFFFF9800)
                                else -> Color(0xFFF44336)
                            }
                        } else {
                            Color.Gray.copy(alpha = 0.3f)
                        }
                    )
            )
        }
    }
}

@Composable
private fun ControlButtonsSection(
    detectionState: DetectionState,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit
) {
    val isActive = detectionState is DetectionState.Listening || 
                   detectionState is DetectionState.Analyzing
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Main Start/Stop Button
        Button(
            onClick = if (isActive) onStopClick else onStartClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            enabled = detectionState !is DetectionState.Analyzing,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isActive) Color(0xFFF44336) else MaterialTheme.colorScheme.primary
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(
                if (isActive) Icons.Default.Stop else Icons.Default.Mic,
                contentDescription = null,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                if (isActive) "Stop Detection" else "Start Detection",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }
        
        // Status hint
        if (isActive) {
            Text(
                "Continuously analyzing audio...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
