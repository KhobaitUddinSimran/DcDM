package com.example.deepfakecalldetector

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.example.deepfakecalldetector.audio.AudioRecordingService
import com.example.deepfakecalldetector.auth.AuthRepository
import com.example.deepfakecalldetector.data.CallHistoryRepository
import com.example.deepfakecalldetector.data.CallRecord
import com.example.deepfakecalldetector.ui.viewmodel.DashboardViewModel

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onLogout: () -> Unit = {},
    onNavigateToLiveDetection: () -> Unit = {},
    viewModel: DashboardViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    var isDeepfake by remember { mutableStateOf(false) }
    var lastDetectedPhone by remember { mutableStateOf("") }
    var showNotificationInfo by remember { mutableStateOf(false) }
    
    // Collect UI state from ViewModel
    val uiState by viewModel.uiState.collectAsState()

    // BroadcastReceiver to update UI on deepfake detection
    val deepfakeReceiver = remember {
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                isDeepfake = intent.getBooleanExtra("isDeepfake", false)
                lastDetectedPhone = intent.getStringExtra("phoneNumber") ?: ""
            }
        }
    }

    // Properly manage BroadcastReceiver lifecycle
    DisposableEffect(lifecycleOwner) {
        val filter = IntentFilter(AudioRecordingService.ACTION_DEEPFAKE_DETECTED)
        context.registerReceiver(deepfakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        
        onDispose {
            try {
                context.unregisterReceiver(deepfakeReceiver)
            } catch (e: Exception) {
                // Receiver might already be unregistered
            }
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            DrawerContent(
                userName = uiState.userName,
                onCloseDrawer = { coroutineScope.launch { drawerState.close() } },
                onLogout = {
                    coroutineScope.launch { drawerState.close() }
                    viewModel.signOut()
                    onLogout()
                }
            )
        }
    ) {
        Scaffold(
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = onNavigateToLiveDetection,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Live Detection")
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Live Detection")
                }
            }
        ) { scaffoldPadding ->
            Column(Modifier.fillMaxSize().padding(scaffoldPadding)) {
            TopAppBar(
                title = { Text("Dashboard") },
                navigationIcon = {
                    IconButton(onClick = { coroutineScope.launch { drawerState.open() } }) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu")
                    }
                },
                actions = {
                    IconButton(onClick = { showNotificationInfo = true }) {
                        Icon(Icons.Default.Notifications, contentDescription = "Notifications")
                    }
                }
            )
            
            // Notification info dialog
            if (showNotificationInfo) {
                AlertDialog(
                    onDismissRequest = { showNotificationInfo = false },
                    title = { Text("Notifications") },
                    text = { 
                        Text("You will receive notifications when a deepfake is detected during a call. Make sure notifications are enabled in your device settings.")
                    },
                    confirmButton = {
                        TextButton(onClick = { showNotificationInfo = false }) {
                            Text("OK")
                        }
                    }
                )
            }

            val tabs = listOf("Recent", "Suspected")
            val selectedTab = uiState.selectedTab

            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { viewModel.selectTab(index) },
                        text = { Text(title) }
                    )
                }
            }

            // Show loading indicator
            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                val filteredRecords = viewModel.getFilteredRecords()

            if (filteredRecords.isEmpty()) {
                // Empty state
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = "No calls detected",
                            modifier = Modifier.size(64.dp),
                            tint = Color.LightGray
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (selectedTab == 1) "No suspected deepfakes detected" else "No calls recorded yet",
                            color = Color.Gray,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "When a call is detected, it will appear here",
                            color = Color.LightGray,
                            fontSize = 14.sp
                        )
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(filteredRecords) { record ->
                        CallRecordCard(record)
                    }
                }
            }
            }
        }
        }
    }
}

@Composable
fun DrawerContent(
    userName: String,
    onCloseDrawer: () -> Unit,
    onLogout: () -> Unit
) {
    ModalDrawerSheet(
        modifier = Modifier.width(280.dp)
    ) {
        Column(
            Modifier
                .fillMaxHeight()
                .padding(16.dp)
        ) {
            // User info header
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F5F5)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Welcome",
                        fontSize = 14.sp,
                        color = Color.Gray
                    )
                    Text(
                        text = userName,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                text = "Menu",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            
            DrawerItem("Settings", Icons.Default.Settings) { onCloseDrawer() }
            
            Spacer(modifier = Modifier.weight(1f))
            
            // Version info
            Text(
                text = "Version 1.0.0",
                fontSize = 12.sp,
                color = Color.Gray,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            
            HorizontalDivider()
            Spacer(modifier = Modifier.height(8.dp))
            
            DrawerItem("Logout", Icons.AutoMirrored.Filled.ExitToApp) { onLogout() }
        }
    }
}

@Composable
fun DrawerItem(title: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .background(
                color = Color.Transparent,
                shape = RoundedCornerShape(8.dp)
            )
            .padding(vertical = 12.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon, 
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
fun CallRecordCard(record: CallRecord) {
    val cardColor = when (record.status) {
        CallRecord.STATUS_SUSPECTED_DEEPFAKE -> Color(0xFFFFE0E0) // Light Red
        else -> Color.White
    }

    val statusColor = when (record.status) {
        CallRecord.STATUS_IN_PROGRESS -> Color(0xFFB3CFFF) // Light Blue
        CallRecord.STATUS_VERIFIED -> Color(0xFFBFFFB3) // Light Green
        CallRecord.STATUS_SUSPECTED_DEEPFAKE -> Color(0xFFFFB3B3) // Red
        else -> Color.LightGray
    }
    
    val statusIcon = when (record.status) {
        CallRecord.STATUS_IN_PROGRESS -> Icons.Default.Refresh
        CallRecord.STATUS_VERIFIED -> Icons.Default.CheckCircle
        CallRecord.STATUS_SUSPECTED_DEEPFAKE -> Icons.Default.Warning
        else -> Icons.Default.Phone
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp)
            .shadow(2.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor)
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Status icon
                Icon(
                    imageVector = statusIcon,
                    contentDescription = record.status,
                    tint = when (record.status) {
                        CallRecord.STATUS_IN_PROGRESS -> Color(0xFF1565C0)
                        CallRecord.STATUS_VERIFIED -> Color(0xFF2E7D32)
                        CallRecord.STATUS_SUSPECTED_DEEPFAKE -> Color(0xFFC62828)
                        else -> Color.Gray
                    },
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = record.phoneNumber, 
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    StatusBadge(status = record.status, color = statusColor)
                }
            }
            Text(
                text = record.date, 
                color = Color.Gray,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun StatusBadge(status: String, color: Color) {
    // Determine text color based on background brightness
    val textColor = when (status) {
        CallRecord.STATUS_IN_PROGRESS -> Color(0xFF1565C0) // Dark Blue
        CallRecord.STATUS_VERIFIED -> Color(0xFF2E7D32) // Dark Green
        CallRecord.STATUS_SUSPECTED_DEEPFAKE -> Color(0xFFC62828) // Dark Red
        else -> Color.DarkGray
    }
    
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(top = 4.dp)
            .background(color, shape = RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text = status, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Preview(showBackground = true)
@Composable
fun DashboardScreenPreview() {
    DashboardScreen()
}