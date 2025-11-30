package com.example.axiom.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.accompanist.permissions.*

@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PermissionsOnboardingScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    
    // Required permissions
    val cameraPermission = rememberPermissionState(Manifest.permission.CAMERA)
    val locationPermission = rememberPermissionState(Manifest.permission.ACCESS_FINE_LOCATION)
    val smsPermission = rememberPermissionState(Manifest.permission.SEND_SMS)
    val audioPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO)
    
    var currentStep by remember { mutableStateOf(0) }
    
    val permissions = listOf(
        PermissionItem(
            title = "Camera Access",
            description = "Required for continuous face verification in the background. Axiom will periodically check if you're the authorized user.",
            icon = Icons.Filled.CameraAlt,
            permissionState = cameraPermission,
            isDangerous = false
        ),
        PermissionItem(
            title = "Location Access",
            description = "Used to include your device's GPS coordinates in emergency alerts sent to your trusted contact.",
            icon = Icons.Filled.LocationOn,
            permissionState = locationPermission,
            isDangerous = false
        ),
        PermissionItem(
            title = "SMS Access",
            description = "Allows Axiom to send silent emergency alerts to your trusted contact when unauthorized access is detected.",
            icon = Icons.Filled.Message,
            permissionState = smsPermission,
            isDangerous = false
        ),
        PermissionItem(
            title = "Microphone Access",
            description = "Enables voice-activated recovery. Only you can unlock the device during lockdown mode using your secret code word.",
            icon = Icons.Filled.Mic,
            permissionState = audioPermission,
            isDangerous = false
        ),
        PermissionItem(
            title = "Display Over Other Apps",
            description = "Allows Axiom to show a full-screen lockdown overlay that prevents unauthorized users from accessing your apps.",
            icon = Icons.Filled.Layers,
            permissionState = null,
            isDangerous = true,
            specialPermissionCheck = { canDrawOverlays(context) }
        ),
        PermissionItem(
            title = "Accessibility Service",
            description = "Monitors which apps are being opened. If an unauthorized user tries to access a sensitive app, lockdown mode is triggered.",
            icon = Icons.Filled.Accessibility,
            permissionState = null,
            isDangerous = true,
            specialPermissionCheck = { isAccessibilityServiceEnabled(context) }
        )
    )
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Setup Permissions") },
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
                .padding(16.dp)
        ) {
            // Progress indicator
            LinearProgressIndicator(
                progress = { (currentStep + 1) / permissions.size.toFloat() },
                modifier = Modifier.fillMaxWidth()
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                "Step ${currentStep + 1} of ${permissions.size}",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            
            Spacer(modifier = Modifier.height(24.dp))
            
            if (currentStep < permissions.size) {
                PermissionStepCard(
                    permission = permissions[currentStep],
                    onGranted = {
                        if (currentStep < permissions.size - 1) {
                            currentStep++
                        } else {
                            onComplete()
                        }
                    },
                    onSkip = {
                        if (currentStep < permissions.size - 1) {
                            currentStep++
                        } else {
                            onComplete()
                        }
                    }
                )
            }
            
            Spacer(modifier = Modifier.weight(1f))
            
            // Navigation buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (currentStep > 0) {
                    TextButton(onClick = { currentStep-- }) {
                        Icon(Icons.Filled.ArrowBack, null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Back")
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
                
                TextButton(onClick = onComplete) {
                    Text("Complete Setup")
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(Icons.Filled.Check, null)
                }
            }
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun PermissionStepCard(
    permission: PermissionItem,
    onGranted: () -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    
    var isGranted by remember {
        mutableStateOf(
            permission.permissionState?.status?.isGranted ?: 
            permission.specialPermissionCheck?.invoke() ?: false
        )
    }
    
    LaunchedEffect(permission.permissionState?.status) {
        isGranted = permission.permissionState?.status?.isGranted ?: 
                   permission.specialPermissionCheck?.invoke() ?: false
    }
    
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isGranted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = permission.icon,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = if (isGranted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                }
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = permission.title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            
            Spacer(modifier = Modifier.height(12.dp))
            
            Text(
                text = permission.description,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            
            Spacer(modifier = Modifier.height(24.dp))
            
            if (isGranted) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Permission Granted",
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                
                Button(
                    onClick = onGranted,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Continue")
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(Icons.Filled.ArrowForward, null)
                }
            } else {
                Button(
                    onClick = {
                        if (permission.isDangerous) {
                            // Special permissions require settings navigation
                            when (permission.title) {
                                "Display Over Other Apps" -> {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                    context.startActivity(intent)
                                }
                                "Accessibility Service" -> {
                                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    context.startActivity(intent)
                                }
                            }
                        } else {
                            // Normal permissions
                            permission.permissionState?.launchPermissionRequest()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Security, null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Grant Permission")
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Skip for Now")
                }
                
                if (!permission.isDangerous && 
                    permission.permissionState?.status is PermissionStatus.Denied) {
                    val deniedStatus = permission.permissionState.status as PermissionStatus.Denied
                    if (deniedStatus.shouldShowRationale) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "⚠️ This permission is important for Axiom to protect your device",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

data class PermissionItem(
    val title: String,
    val description: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val permissionState: PermissionState?,
    val isDangerous: Boolean,
    val specialPermissionCheck: (() -> Boolean)? = null
)

private fun canDrawOverlays(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        Settings.canDrawOverlays(context)
    } else {
        true
    }
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val service = "${context.packageName}/.services.AppMonitoringService"
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    )
    return enabledServices?.contains(service) == true
}
