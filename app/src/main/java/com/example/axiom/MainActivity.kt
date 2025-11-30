package com.example.axiom

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.axiom.data.SeverityLevel
import com.example.axiom.data.ThreatLog
import com.example.axiom.data.ThreatType
import com.example.axiom.services.IntruderDetectionService
import com.example.axiom.services.SilentIntruderMonitorService
import com.example.axiom.ui.screens.*
import com.example.axiom.ui.theme.AxiomTheme
import com.example.axiom.viewmodel.SecurityViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            Toast.makeText(this, "All permissions granted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Some permissions denied", Toast.LENGTH_SHORT).show()
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Initialize SecurityStateManager
        com.example.axiom.services.SecurityStateManager.initialize(this)
        
        // RUN TESTS - Check if phishing detection works
        TestPhishingDetection.runTests(this)
        
        // Start Silent Intruder Monitor Service
        startSilentMonitorService()
        
        // Request permissions
        requestRequiredPermissions()
        
        // Check if notification access is enabled
        checkNotificationAccess()
        
        setContent {
            AxiomTheme {
                AxiomApp()
            }
        }
    }
    
    private fun startSilentMonitorService() {
        val intent = Intent(this, SilentIntruderMonitorService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
            android.util.Log.d("MainActivity", "Silent monitor service started as FOREGROUND SERVICE")
        } else {
            startService(intent)
            android.util.Log.d("MainActivity", "Silent monitor service started")
        }
    }
    
    private fun checkNotificationAccess() {
        val enabledListeners = NotificationManagerCompat.getEnabledListenerPackages(this)
        if (!enabledListeners.contains(packageName)) {
            // Show dialog to enable notification access
            android.app.AlertDialog.Builder(this)
                .setTitle("Enable Background Protection")
                .setMessage("Axiom needs notification access to detect phishing links in WhatsApp, SMS, and other apps even when the app is closed.\n\nPlease enable 'Axiom' in the next screen.")
                .setPositiveButton("Enable Now") { _, _ ->
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                .setNegativeButton("Later", null)
                .show()
        } else {
            // Check for overlay permission (for direct full-screen alerts)
            checkOverlayPermission()
        }
    }
    
    private fun checkOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            // Show dialog to enable overlay permission for automatic red alerts
            android.app.AlertDialog.Builder(this)
                .setTitle("Enable Automatic Alerts")
                .setMessage("For instant red-screen alerts without tapping, Axiom needs permission to display over other apps.\n\nThis allows automatic warnings when threats are detected.")
                .setPositiveButton("Enable") { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
                .setNegativeButton("Skip", null)
                .show()
        } else {
            // Request usage stats permission for unauthorized access protection
            checkUsageStatsPermission()
        }
    }
    
    private fun checkUsageStatsPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            val appOps = getSystemService(android.content.Context.APP_OPS_SERVICE) as android.app.AppOpsManager
            val mode = appOps.checkOpNoThrow(
                android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            )
            
            if (mode != android.app.AppOpsManager.MODE_ALLOWED) {
                android.app.AlertDialog.Builder(this)
                    .setTitle("Enable App Protection")
                    .setMessage("Axiom can protect your sensitive apps (Google Pay, WhatsApp, etc.) from unauthorized access.\n\nGrant Usage Access permission to enable this feature.")
                    .setPositiveButton("Enable") { _, _ ->
                        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                        startActivity(intent)
                    }
                    .setNegativeButton("Skip", null)
                    .show()
            }
        }
    }
    
    private fun requestRequiredPermissions() {
        val permissions = arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.SEND_SMS,
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.RECORD_AUDIO
        )
        
        val permissionsToRequest = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        
        if (permissionsToRequest.isNotEmpty()) {
            permissionLauncher.launch(permissionsToRequest.toTypedArray())
        }
    }
}

@Composable
fun AxiomApp() {
    val context = LocalContext.current
    val viewModel: SecurityViewModel = viewModel(
        factory = ViewModelProvider.AndroidViewModelFactory.getInstance(
            (context.applicationContext as android.app.Application)
        )
    )
    
    var currentScreen by remember { mutableStateOf<Screen>(Screen.Dashboard) }
    var showAuthDialog by remember { mutableStateOf(true) }
    
    val threatLogs by viewModel.threatLogs.collectAsState()
    val unreadCount by viewModel.unreadCount.collectAsState()
    val isAuthenticated by viewModel.isAuthenticated.collectAsState()
    val trustedContact by viewModel.trustedContact.collectAsState()
    
    // Biometric authentication on first launch
    LaunchedEffect(showAuthDialog) {
        if (showAuthDialog && viewModel.biometricAuthService.isBiometricAvailable()) {
            if (context is FragmentActivity) {
                viewModel.biometricAuthService.authenticate(
                    activity = context,
                    onSuccess = {
                        viewModel.setAuthenticated(true)
                        showAuthDialog = false
                        viewModel.voiceAlertService.speak("Authentication successful. Welcome to Axiom Security.")
                        
                        // Notify silent monitor of successful auth
                        val intent = Intent(context, SilentIntruderMonitorService::class.java)
                        intent.action = "BIOMETRIC_AUTH_SUCCESS"
                        context.startService(intent)
                    },
                    onError = { error ->
                        Toast.makeText(context, "Authentication error: $error", Toast.LENGTH_SHORT).show()
                    },
                    onFailed = {
                        viewModel.voiceAlertService.speakUrgent("Authentication failed. Unauthorized access detected!")
                        
                        // Notify silent monitor of failed auth
                        val intent = Intent(context, SilentIntruderMonitorService::class.java)
                        intent.action = "BIOMETRIC_AUTH_FAILED"
                        context.startService(intent)
                        
                        // Trigger intruder alert
                        handleUnauthorizedAccess(context, viewModel)
                    }
                )
            }
        } else if (showAuthDialog) {
            // No biometric available, allow access but log it
            viewModel.setAuthenticated(true)
            showAuthDialog = false
        }
    }
    
    when (currentScreen) {
        Screen.Dashboard -> {
            DashboardScreen(
                threatLogs = threatLogs,
                unreadCount = unreadCount,
                onScanLink = { currentScreen = Screen.LinkScanner },
                onScanImage = { currentScreen = Screen.ImageScanner },
                onSettings = { currentScreen = Screen.Settings },
                onReadAloud = { viewModel.readLogsAloud() },
                onMarkAsRead = { logId -> viewModel.markAsRead(logId) }
            )
        }
        
        Screen.LinkScanner -> {
            LinkScannerScreen(
                onBack = { currentScreen = Screen.Dashboard },
                onScan = { link ->
                    val result = viewModel.phishingDetectionService.analyzeLink(link)
                    
                    if (result.isPhishing) {
                        // Log the threat
                        val log = ThreatLog(
                            threatType = ThreatType.PHISHING_LINK,
                            description = "Phishing link detected",
                            severity = result.severity,
                            details = "URL: $link\nThreats: ${result.threats.joinToString()}"
                        )
                        viewModel.addThreatLog(log)
                    }
                    
                    result
                }
            )
        }
        
        Screen.ImageScanner -> {
            ImageScannerScreen(
                onBack = { currentScreen = Screen.Dashboard },
                onScanImage = { uri ->
                    try {
                        val result = kotlinx.coroutines.runBlocking {
                            viewModel.imageAnalysisService.analyzeImage(uri)
                        }
                        
                        if (result.isSuspicious) {
                            val log = ThreatLog(
                                threatType = ThreatType.SUSPICIOUS_IMAGE,
                                description = "Suspicious image detected",
                                severity = result.severity,
                                details = "Threats: ${result.threats.joinToString()}\nText: ${result.detectedText}"
                            )
                            viewModel.addThreatLog(log)
                        }
                        
                        result
                    } catch (e: Exception) {
                        Toast.makeText(context, "Error scanning image: ${e.message}", Toast.LENGTH_SHORT).show()
                        null
                    }
                }
            )
        }
        
        Screen.Settings -> {
            SettingsScreen(
                trustedContact = trustedContact,
                onBack = { currentScreen = Screen.Dashboard },
                onSaveTrustedContact = { phone ->
                    viewModel.saveTrustedContact(phone)
                    Toast.makeText(context, "Trusted contact saved", Toast.LENGTH_SHORT).show()
                },
                onClearLogs = {
                    viewModel.clearAllLogs()
                    Toast.makeText(context, "All logs cleared", Toast.LENGTH_SHORT).show()
                },
                onTestAlert = {
                    if (trustedContact.isEmpty()) {
                        Toast.makeText(context, "Please set a trusted contact first", Toast.LENGTH_SHORT).show()
                    } else {
                        sendTestAlert(context, viewModel, trustedContact)
                    }
                },
                onEnableNotificationAccess = {
                    if (context is ComponentActivity) {
                        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        context.startActivity(intent)
                    }
                },
                onUnauthorizedAccessSettings = {
                    currentScreen = Screen.AntiTheftSettings
                },
                onAuthorizedPersonSetup = {
                    currentScreen = Screen.AuthorizedPersonSetup
                },
                onAdvancedSecurity = {
                    currentScreen = Screen.AdvancedSecurity
                },
                onTestEmergencyLock = {
                    // Directly trigger emergency lock screen for testing
                    val intent = Intent(context, EmergencyLockActivity::class.java)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    intent.putExtra("BLOCKED_APP", "com.whatsapp")
                    intent.putExtra("app_name", "WhatsApp (Test)")
                    intent.putExtra("unauthorized_access", true)
                    context.startActivity(intent)
                }
            )
        }
        
        Screen.UnauthorizedAccessSettings -> {
            UnauthorizedAccessSettings(
                onNavigateToFaceEnrollment = {
                    currentScreen = Screen.FaceEnrollment
                }
            )
        }
        
        Screen.FaceEnrollment -> {
            FaceEnrollmentScreen(
                onEnrollmentComplete = {
                    Toast.makeText(context, "✅ Face enrolled successfully!", Toast.LENGTH_LONG).show()
                    currentScreen = Screen.UnauthorizedAccessSettings
                },
                onBack = {
                    currentScreen = Screen.UnauthorizedAccessSettings
                }
            )
        }
        
        Screen.AntiTheftSettings -> {
            AntiTheftSettingsScreen()
        }
        
        Screen.PermissionsOnboarding -> {
            PermissionsOnboardingScreen(
                onComplete = {
                    currentScreen = Screen.Dashboard
                    Toast.makeText(context, "✅ Setup complete!", Toast.LENGTH_SHORT).show()
                }
            )
        }
        
        Screen.AuthorizedPersonSetup -> {
            AuthorizedPersonSetupScreen(
                onSetupComplete = {
                    currentScreen = Screen.Settings
                    Toast.makeText(context, "✅ Authorized person setup complete! Anti-theft protection is now active.", Toast.LENGTH_LONG).show()
                },
                onBack = {
                    currentScreen = Screen.Settings
                }
            )
        }
        
        Screen.AdvancedSecurity -> {
            AdvancedSecurityScreen(
                sensitiveApps = viewModel.sensitiveApps,
                securitySettings = viewModel.securitySettings,
                onBack = { currentScreen = Screen.Settings },
                onAddSensitiveApp = { packageName, appName ->
                    viewModel.addSensitiveApp(packageName, appName)
                    Toast.makeText(context, "Sensitive app added", Toast.LENGTH_SHORT).show()
                },
                onRemoveSensitiveApp = { packageName ->
                    viewModel.removeSensitiveApp(packageName)
                    Toast.makeText(context, "Sensitive app removed", Toast.LENGTH_SHORT).show()
                },
                onToggleAppBlocking = { packageName, isBlocked ->
                    viewModel.toggleAppBlocking(packageName, isBlocked)
                },
                onUpdateTrustedPhone = { phone ->
                    viewModel.updateTrustedPhone(phone)
                    Toast.makeText(context, "Trusted phone updated", Toast.LENGTH_SHORT).show()
                },
                onUpdateVoiceCommand = { command ->
                    viewModel.updateVoiceCommand(command)
                    Toast.makeText(context, "Voice command updated", Toast.LENGTH_SHORT).show()
                },
                onToggleContinuousAuth = { enabled ->
                    viewModel.toggleContinuousAuth(enabled)
                    if (enabled) {
                        viewModel.startAxiomSecurityService()
                        Toast.makeText(context, "Continuous authentication enabled", Toast.LENGTH_SHORT).show()
                    } else {
                        viewModel.stopAxiomSecurityService()
                        Toast.makeText(context, "Continuous authentication disabled", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }
}

fun handleUnauthorizedAccess(context: android.content.Context, viewModel: SecurityViewModel) {
    if (context is ComponentActivity) {
        context.lifecycleScope.launch {
            try {
                // ENHANCED: Voice alert immediately
                viewModel.voiceAlertService.speakUrgent(
                    "Unauthorized access detected. Capturing intruder photos and notifying family."
                )
                
                // ENHANCED: Capture multiple intruder photos (4-5 photos)
                val intruderService = IntruderDetectionService(context)
                val photoPaths = intruderService.captureMultipleIntruderPhotos(context, photoCount = 5)
                
                // Get GPS location
                val location = viewModel.emergencyAlertService.getCurrentLocation()
                val locationText = location?.let {
                    "GPS: https://maps.google.com/?q=${it.latitude},${it.longitude}"
                } ?: "Location unavailable"
                
                // Send emergency alert
                val trustedContact = viewModel.trustedContact.value
                if (trustedContact.isNotEmpty()) {
                    val alertMessage = """
                        🚨 ALERT: Unauthorized access detected!
                        
                        Someone tried to unlock your device.
                        ${photoPaths.size} intruder photos captured.
                        
                        $locationText
                        
                        Time: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())}
                        
                        - Axiom Security
                    """.trimIndent()
                    
                    // Send alert with first photo (WhatsApp/SMS)
                    val result = viewModel.emergencyAlertService.sendEmergencyAlert(
                        trustedContact,
                        alertMessage,
                        photoPaths.firstOrNull()
                    )
                    
                    // Log the incident with photo count
                    val log = ThreatLog(
                        threatType = ThreatType.UNAUTHORIZED_ACCESS,
                        description = "Unauthorized access attempt detected",
                        severity = SeverityLevel.CRITICAL,
                        details = """
                            Alert sent via ${result.method.name}
                            Photos captured: ${photoPaths.size}
                            $locationText
                        """.trimIndent()
                    )
                    viewModel.addThreatLog(log)
                    
                    // Voice confirmation
                    viewModel.voiceAlertService.speak("Family notified. ${photoPaths.size} photos captured.")
                }
            } catch (e: Exception) {
                android.util.Log.e("AxiomSecurity", "Error handling unauthorized access", e)
                viewModel.voiceAlertService.speak("Error processing unauthorized access alert")
            }
        }
    }
}

fun sendTestAlert(context: android.content.Context, viewModel: SecurityViewModel, phoneNumber: String) {
    if (context is ComponentActivity) {
        context.lifecycleScope.launch {
            try {
                val alertMessage = viewModel.emergencyAlertService.createEmergencyMessage(
                    "TEST ALERT",
                    "This is a test of the Axiom Security emergency alert system."
                )
                
                val result = viewModel.emergencyAlertService.sendEmergencyAlert(
                    phoneNumber,
                    alertMessage,
                    null
                )
                
                Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                viewModel.voiceAlertService.speak("Test alert sent successfully")
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to send test alert: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

sealed class Screen {
    object Dashboard : Screen()
    object LinkScanner : Screen()
    object ImageScanner : Screen()
    object Settings : Screen()
    object UnauthorizedAccessSettings : Screen()
    object FaceEnrollment : Screen()
    object AntiTheftSettings : Screen()
    object PermissionsOnboarding : Screen()
    object AuthorizedPersonSetup : Screen()
    object AdvancedSecurity : Screen()
}