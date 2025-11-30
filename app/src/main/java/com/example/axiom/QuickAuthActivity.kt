package com.example.axiom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.axiom.services.BiometricAuthManager
import com.example.axiom.services.FaceRecognitionService
import com.example.axiom.services.IntruderDetectionService
import com.example.axiom.services.EmergencyAlertService
import com.example.axiom.ui.theme.AxiomTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

/**
 * Quick Authentication Activity - Two-layer verification
 * Layer 1: Biometric (fingerprint/device face unlock) - Fast
 * Layer 2: Face Recognition (ML Kit) - Accurate owner verification
 */
class QuickAuthActivity : FragmentActivity() {
    
    private lateinit var biometricAuthManager: BiometricAuthManager
    private lateinit var faceRecognitionService: FaceRecognitionService
    private lateinit var intruderDetectionService: IntruderDetectionService
    private lateinit var emergencyAlertService: EmergencyAlertService
    
    companion object {
        private const val CAMERA_PERMISSION_CODE = 101
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        biometricAuthManager = BiometricAuthManager(this)
        faceRecognitionService = FaceRecognitionService(this)
        intruderDetectionService = IntruderDetectionService(this)
        emergencyAlertService = EmergencyAlertService(this)
        
        // Disable back button
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                Toast.makeText(
                    this@QuickAuthActivity,
                    "Authentication required",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })
        
        val appName = intent.getStringExtra("app_name") ?: "Protected App"
        
        setContent {
            AxiomTheme {
                QuickAuthScreen(
                    appName = appName,
                    biometricAuthManager = biometricAuthManager,
                    faceRecognitionService = faceRecognitionService,
                    onAuthSuccess = { grantAccess() },
                    onAuthFailed = { lockDevice(appName) }
                )
            }
        }
    }
    
    private fun grantAccess() {
        // Save last auth time
        val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
        prefs.edit().putLong("last_auth_time", System.currentTimeMillis()).apply()
        
        android.util.Log.i("QuickAuth", "✅ Access granted")
        Toast.makeText(this, "✅ Access granted", Toast.LENGTH_SHORT).show()
        finish()
    }
    
    private fun lockDevice(appName: String) {
        android.util.Log.e("QuickAuth", "❌ Authorization failed - UNAUTHORIZED USER DETECTED!")
        
        // Trigger intruder detection before locking
        detectAndAlertIntruder(appName)
        
        // Launch emergency lock screen
        val lockIntent = Intent(this, EmergencyLockActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("app_name", appName)
            putExtra("locked_time", System.currentTimeMillis())
            putExtra("unauthorized_access", true)
        }
        startActivity(lockIntent)
        finish()
    }
    
    private fun detectAndAlertIntruder(appName: String) {
        // Run intruder detection in background
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                android.util.Log.e("QuickAuth", "🚨 Capturing intruder photos...")
                
                // Capture 4-5 photos of the unauthorized person
                val photoPaths = mutableListOf<String>()
                for (i in 1..4) {
                    try {
                        val photoPath = intruderDetectionService.captureIntruderPhotoSilent(
                            this@QuickAuthActivity,
                            true
                        )
                        if (photoPath != null) {
                            photoPaths.add(photoPath)
                            android.util.Log.d("QuickAuth", "✓ Intruder photo $i captured")
                        }
                        kotlinx.coroutines.delay(300)
                    } catch (e: Exception) {
                        android.util.Log.e("QuickAuth", "Error capturing photo $i", e)
                    }
                }
                
                android.util.Log.i("QuickAuth", "📸 Captured ${photoPaths.size} intruder photos")
                
                // Get trusted contact
                val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
                val trustedContact = prefs.getString("trusted_contact", "") ?: ""
                
                if (trustedContact.isNotEmpty() && photoPaths.isNotEmpty()) {
                    // Get location
                    val location = try {
                        emergencyAlertService.getCurrentLocation()
                    } catch (e: Exception) {
                        null
                    }
                    val locationText = location?.let {
                        "📍 Location: https://maps.google.com/?q=${it.latitude},${it.longitude}"
                    } ?: "📍 Location: Unavailable"
                    
                    // Create alert message
                    val timestamp = java.text.SimpleDateFormat(
                        "dd/MM/yyyy HH:mm:ss",
                        java.util.Locale.getDefault()
                    ).format(java.util.Date())
                    
                    val alertMessage = """
                        🚨 *UNAUTHORIZED ACCESS DETECTED!*
                        
                        Someone tried to access: *$appName*
                        
                        ⚠️ *Authentication Failed*
                        • Time: $timestamp
                        • Photos captured: ${photoPaths.size}
                        $locationText
                        
                        📱 Device has been locked!
                        
                        - Axiom Security
                    """.trimIndent()
                    
                    // Send emergency alert with photos
                    android.util.Log.d("QuickAuth", "📤 Sending emergency alert...")
                    emergencyAlertService.sendEmergencyAlert(
                        trustedContact,
                        alertMessage,
                        photoPaths.firstOrNull()
                    )
                    
                    // Send additional photos
                    if (photoPaths.size > 1) {
                        kotlinx.coroutines.delay(2000)
                        for (i in 1 until photoPaths.size.coerceAtMost(3)) {
                            emergencyAlertService.sendEmergencyAlert(
                                trustedContact,
                                "📸 Intruder photo ${i + 1}",
                                photoPaths[i]
                            )
                            kotlinx.coroutines.delay(1000)
                        }
                    }
                    
                    android.util.Log.i("QuickAuth", "✅ Intruder alert sent successfully!")
                } else {
                    android.util.Log.w("QuickAuth", "No trusted contact or photos - alert not sent")
                }
                
                // Log the unauthorized access attempt
                logUnauthorizedAccess(appName, photoPaths.size)
                
            } catch (e: Exception) {
                android.util.Log.e("QuickAuth", "Error in intruder detection", e)
            }
        }
    }
    
    private fun logUnauthorizedAccess(appName: String, photoCount: Int) {
        android.util.Log.e("THREAT_LOG", """
            🚨 UNAUTHORIZED ACCESS ATTEMPT
            Target App: $appName
            Time: ${System.currentTimeMillis()}
            Photos Captured: $photoCount
            Action: Device Locked
        """.trimIndent())
        
        // Save to SharedPreferences for tracking
        val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
        val attempts = prefs.getInt("unauthorized_attempts", 0)
        prefs.edit()
            .putInt("unauthorized_attempts", attempts + 1)
            .putLong("last_unauthorized_attempt", System.currentTimeMillis())
            .apply()
    }
}

@Composable
fun QuickAuthScreen(
    appName: String,
    biometricAuthManager: BiometricAuthManager,
    faceRecognitionService: FaceRecognitionService,
    onAuthSuccess: () -> Unit,
    onAuthFailed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    
    var authStage by remember { mutableStateOf(AuthStage.BIOMETRIC) }
    var statusMessage by remember { mutableStateOf("Verifying identity...") }
    var failedAttempts by remember { mutableStateOf(0) }
    
    val isBiometricAvailable = biometricAuthManager.isBiometricAvailable()
    val isFaceEnrolled = faceRecognitionService.isFaceEnrolled()
    
    // Auto-start biometric auth
    LaunchedEffect(Unit) {
        delay(500)
        if (isBiometricAvailable) {
            authStage = AuthStage.BIOMETRIC
        } else if (isFaceEnrolled) {
            authStage = AuthStage.FACE_RECOGNITION
        } else {
            authStage = AuthStage.NO_AUTH_AVAILABLE
        }
    }
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top section - Info
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = "Security",
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                
                Spacer(modifier = Modifier.height(24.dp))
                
                Text(
                    text = "Verify Your Identity",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                
                Spacer(modifier = Modifier.height(12.dp))
                
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Attempting to access:",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = appName,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    text = statusMessage,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center
                )
            }
            
            // Middle section - Auth methods
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (authStage) {
                    AuthStage.BIOMETRIC -> {
                        BiometricAuthSection(
                            biometricAuthManager = biometricAuthManager,
                            onSuccess = {
                                statusMessage = "✅ Biometric verified"
                                scope.launch {
                                    delay(500)
                                    onAuthSuccess()
                                }
                            },
                            onError = { error ->
                                statusMessage = "Biometric failed: $error"
                                failedAttempts++
                                if (isFaceEnrolled) {
                                    authStage = AuthStage.FACE_RECOGNITION
                                } else if (failedAttempts >= 2) {
                                    onAuthFailed()
                                }
                            },
                            onFailed = {
                                failedAttempts++
                                if (failedAttempts >= 2) {
                                    if (isFaceEnrolled) {
                                        authStage = AuthStage.FACE_RECOGNITION
                                    } else {
                                        onAuthFailed()
                                    }
                                }
                            }
                        )
                    }
                    
                    AuthStage.FACE_RECOGNITION -> {
                        FaceRecognitionSection(
                            faceRecognitionService = faceRecognitionService,
                            onSuccess = {
                                statusMessage = "✅ Face verified"
                                scope.launch {
                                    delay(500)
                                    onAuthSuccess()
                                }
                            },
                            onFailed = {
                                failedAttempts++
                                statusMessage = "Face not recognized"
                                if (failedAttempts >= 3) {
                                    scope.launch {
                                        delay(1000)
                                        onAuthFailed()
                                    }
                                }
                            }
                        )
                    }
                    
                    AuthStage.NO_AUTH_AVAILABLE -> {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Filled.Warning,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No authentication method available",
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
            
            // Bottom section
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (failedAttempts > 0) {
                    Text(
                        text = "Failed attempts: $failedAttempts/3",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun BiometricAuthSection(
    biometricAuthManager: BiometricAuthManager,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
    onFailed: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    
    var authAttempted by remember { mutableStateOf(false) }
    
    LaunchedEffect(Unit) {
        if (!authAttempted && activity != null) {
            authAttempted = true
            delay(300)
            biometricAuthManager.authenticate(
                activity = activity,
                title = "Verify Identity",
                subtitle = "Use fingerprint or face to unlock",
                onSuccess = onSuccess,
                onError = onError,
                onFailed = onFailed
            )
        }
    }
    
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = Icons.Filled.Fingerprint,
            contentDescription = "Fingerprint",
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = "Touch sensor or look at camera",
            fontSize = 16.sp,
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Button(
            onClick = {
                if (activity != null) {
                    biometricAuthManager.authenticate(
                        activity = activity,
                        title = "Verify Identity",
                        subtitle = "Use fingerprint or face to unlock",
                        onSuccess = onSuccess,
                        onError = onError,
                        onFailed = onFailed
                    )
                }
            }
        ) {
            Text("Retry Authentication")
        }
    }
}

@Composable
fun FaceRecognitionSection(
    faceRecognitionService: FaceRecognitionService,
    onSuccess: () -> Unit,
    onFailed: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    
    var isVerifying by remember { mutableStateOf(false) }
    var imageCapture: ImageCapture? by remember { mutableStateOf(null) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "Look at the camera",
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        // Camera preview
        Box(
            modifier = Modifier
                .size(300.dp, 400.dp)
        ) {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    
                    cameraProviderFuture.addListener({
                        val cameraProvider = cameraProviderFuture.get()
                        
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        
                        imageCapture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .build()
                        
                        val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                        
                        try {
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                cameraSelector,
                                preview,
                                imageCapture
                            )
                        } catch (e: Exception) {
                            android.util.Log.e("QuickAuth", "Camera bind failed", e)
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    
                    previewView
                },
                modifier = Modifier.fillMaxSize()
            )
            
            if (isVerifying) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        Button(
            onClick = {
                val capture = imageCapture ?: return@Button
                isVerifying = true
                
                val photoFile = File(context.cacheDir, "auth_${System.currentTimeMillis()}.jpg")
                val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()
                
                capture.takePicture(
                    outputOptions,
                    cameraExecutor,
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            val bitmap = android.graphics.BitmapFactory.decodeFile(photoFile.absolutePath)
                            
                            scope.launch {
                                val result = faceRecognitionService.verifyFace(bitmap)
                                isVerifying = false
                                
                                if (result.isMatch) {
                                    onSuccess()
                                } else {
                                    onFailed()
                                }
                            }
                        }
                        
                        override fun onError(exception: ImageCaptureException) {
                            isVerifying = false
                            onFailed()
                        }
                    }
                )
            },
            enabled = !isVerifying,
            modifier = Modifier.fillMaxWidth(0.8f)
        ) {
            Icon(Icons.Filled.CameraAlt, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (isVerifying) "Verifying..." else "Verify Face")
        }
    }
}

enum class AuthStage {
    BIOMETRIC,
    FACE_RECOGNITION,
    NO_AUTH_AVAILABLE
}
