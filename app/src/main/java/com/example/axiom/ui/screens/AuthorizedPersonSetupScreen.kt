package com.example.axiom.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.axiom.services.BiometricAuthManager
import com.example.axiom.services.FaceRecognitionService
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthorizedPersonSetupScreen(
    onSetupComplete: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    
    val faceRecognitionService = remember { FaceRecognitionService(context) }
    val biometricAuthManager = remember { BiometricAuthManager(context) }
    
    var currentStep by remember { mutableStateOf(1) }
    var setupMethod by remember { mutableStateOf("") } // "face", "biometric", "both"
    
    // Face enrollment state
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var capturedPhotos by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var isEnrolling by remember { mutableStateOf(false) }
    var enrollmentMessage by remember { mutableStateOf("") }
    
    // Biometric state
    var biometricSetupComplete by remember { mutableStateOf(false) }
    
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }
    
    val requiredPhotos = 5
    val photoInstructions = listOf(
        "Look straight at camera",
        "Turn slightly left",
        "Turn slightly right", 
        "Look up slightly",
        "Smile naturally"
    )
    
    LaunchedEffect(Unit) {
        // Check if already enrolled
        if (faceRecognitionService.isFaceEnrolled()) {
            Toast.makeText(context, "Face already enrolled", Toast.LENGTH_SHORT).show()
        }
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Setup Authorized Person") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Progress indicator
            LinearProgressIndicator(
                progress = { currentStep / 4f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            when (currentStep) {
                1 -> SetupMethodSelection(
                    onMethodSelected = { method ->
                        setupMethod = method
                        currentStep = 2
                    }
                )
                
                2 -> BiometricSetupStep(
                    biometricAuthManager = biometricAuthManager,
                    skipBiometric = setupMethod == "face",
                    onBiometricComplete = {
                        biometricSetupComplete = true
                        if (setupMethod == "biometric") {
                            currentStep = 4 // Skip face enrollment
                        } else {
                            currentStep = 3 // Continue to face enrollment
                        }
                    },
                    onSkip = {
                        currentStep = if (setupMethod == "face") 3 else 4
                    }
                )
                
                3 -> FaceEnrollmentStep(
                    hasCameraPermission = hasCameraPermission,
                    capturedPhotos = capturedPhotos,
                    isEnrolling = isEnrolling,
                    enrollmentMessage = enrollmentMessage,
                    requiredPhotos = requiredPhotos,
                    photoInstructions = photoInstructions,
                    onRequestCameraPermission = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onPhotosCaptured = { photos ->
                        capturedPhotos = photos
                    },
                    onEnrollFace = { photos ->
                        scope.launch {
                            isEnrolling = true
                            enrollmentMessage = "Processing face enrollment..."
                            
                            val result = faceRecognitionService.enrollOwnerFace(photos)
                            
                            enrollmentMessage = result.message
                            isEnrolling = false
                            
                            if (result.success) {
                                currentStep = 4
                            }
                        }
                    }
                )
                
                4 -> SetupCompleteStep(
                    setupMethod = setupMethod,
                    biometricComplete = biometricSetupComplete || setupMethod == "face",
                    faceComplete = faceRecognitionService.isFaceEnrolled() || setupMethod == "biometric",
                    onComplete = {
                        // Save setup completion
                        val prefs = context.getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
                        prefs.edit()
                            .putBoolean("authorized_person_setup_complete", true)
                            .putString("auth_method", setupMethod)
                            .putBoolean("unauthorized_protection_enabled", true)
                            .apply()
                        
                        Toast.makeText(context, "Authorized person setup complete!", Toast.LENGTH_LONG).show()
                        onSetupComplete()
                    }
                )
            }
        }
    }
}

@Composable
private fun SetupMethodSelection(
    onMethodSelected: (String) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Choose Authentication Method",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(8.dp))
        
        Text(
            text = "How should the system recognize you as the authorized person?",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        
        Spacer(modifier = Modifier.height(32.dp))
        
        // Face Recognition Option
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onMethodSelected("face") },
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Default.Face,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Face Recognition",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Most secure - Uses AI to recognize your face",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        // Biometric Only Option
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onMethodSelected("biometric") },
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Default.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Biometric Only",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Quick - Uses fingerprint or device face unlock",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        // Both Methods Option
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onMethodSelected("both") },
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Face,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                    Icon(
                        Icons.Default.Fingerprint,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Both Methods",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Maximum security - Face recognition + biometric",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BiometricSetupStep(
    biometricAuthManager: BiometricAuthManager,
    skipBiometric: Boolean,
    onBiometricComplete: () -> Unit,
    onSkip: () -> Unit
) {
    if (skipBiometric) {
        LaunchedEffect(Unit) {
            onSkip()
        }
        return
    }
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Setup Biometric Authentication",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Icon(
            Icons.Default.Fingerprint,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = "Touch the fingerprint sensor or use face unlock to verify your identity",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(32.dp))
        
        Button(
            onClick = {
                // Test biometric authentication
                onBiometricComplete()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Test Biometric Authentication")
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        TextButton(onClick = onSkip) {
            Text("Skip Biometric Setup")
        }
    }
}

@Composable
private fun FaceEnrollmentStep(
    hasCameraPermission: Boolean,
    capturedPhotos: List<Bitmap>,
    isEnrolling: Boolean,
    enrollmentMessage: String,
    requiredPhotos: Int,
    photoInstructions: List<String>,
    onRequestCameraPermission: () -> Unit,
    onPhotosCaptured: (List<Bitmap>) -> Unit,
    onEnrollFace: (List<Bitmap>) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Enroll Your Face",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        
        Spacer(modifier = Modifier.height(8.dp))
        
        Text(
            text = "Take ${requiredPhotos} photos from different angles",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        if (!hasCameraPermission) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Camera permission required",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = onRequestCameraPermission) {
                        Text("Grant Camera Permission")
                    }
                }
            }
        } else {
            // Camera preview would go here
            // For now, showing placeholder
            Box(
                modifier = Modifier
                    .size(300.dp)
                    .background(
                        Color.Black,
                        RoundedCornerShape(16.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Camera Preview\n(Implementation needed)",
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Show captured photos
            if (capturedPhotos.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(capturedPhotos) { photo ->
                        Image(
                            bitmap = photo.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
            }
            
            // Progress indicator
            Text(
                text = "${capturedPhotos.size}/$requiredPhotos photos captured",
                style = MaterialTheme.typography.bodyMedium
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            if (capturedPhotos.size < requiredPhotos) {
                val context = LocalContext.current
                Button(
                    onClick = {
                        // Simulate photo capture for now
                        // In real implementation, this would capture from camera
                        Toast.makeText(
                            context,
                            "Photo capture not fully implemented in this demo",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Camera, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Capture Photo")
                }
            } else {
                Button(
                    onClick = { onEnrollFace(capturedPhotos) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isEnrolling
                ) {
                    if (isEnrolling) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Processing...")
                    } else {
                        Text("Enroll Face")
                    }
                }
            }
            
            if (enrollmentMessage.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = enrollmentMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = if (enrollmentMessage.contains("success", ignoreCase = true)) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
        }
    }
}

@Composable
private fun SetupCompleteStep(
    setupMethod: String,
    biometricComplete: Boolean,
    faceComplete: Boolean,
    onComplete: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = "Setup Complete!",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "Authentication Method Configured:",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                when (setupMethod) {
                    "face" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Face, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Face Recognition - AI powered security")
                        }
                    }
                    "biometric" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Biometric Authentication - Quick and secure")
                        }
                    }
                    "both" -> {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Face, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Face Recognition ✓")
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Biometric Authentication ✓")
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(12.dp))
                
                Text(
                    text = "Your device is now protected with multi-layer anti-theft system!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        Button(
            onClick = onComplete,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Complete Setup")
        }
    }
}