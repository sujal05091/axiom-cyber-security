package com.example.axiom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.axiom.services.UnauthorizedAccessProtectionService
import com.example.axiom.ui.theme.AxiomTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

/**
 * Emergency Lock Screen - Blocks unauthorized access with voice codeword
 */
class EmergencyLockActivity : ComponentActivity() {
    
    private lateinit var speechRecognizer: SpeechRecognizer
    private var isListening = false
    private var failedAttempts = 0
    
    companion object {
        private const val MAX_ATTEMPTS = 3
        private const val RECORD_AUDIO_PERMISSION_CODE = 100
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Disable back button
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Do nothing - user must use codeword
                Toast.makeText(
                    this@EmergencyLockActivity,
                    "🔒 Device locked. Speak your codeword to unlock.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })
        
        // Get locked app info
        val appName = intent.getStringExtra("app_name") ?: "Sensitive App"
        val appPackage = intent.getStringExtra("app_package") ?: ""
        val lockedTime = intent.getLongExtra("locked_time", System.currentTimeMillis())
        val isUnauthorizedAccess = intent.getBooleanExtra("unauthorized_access", false)
        
        // Log unauthorized access
        if (isUnauthorizedAccess) {
            android.util.Log.e("EmergencyLock", "🚨 UNAUTHORIZED ACCESS - Device locked for: $appName")
        }
        
        // Initialize speech recognizer
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        
        // Auto-start voice recognition if permission granted
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            // Start listening automatically after 1 second
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                startVoiceRecognition()
            }, 1000)
        }
        
        setContent {
            AxiomTheme {
                EmergencyLockScreen(
                    appName = appName,
                    lockedTime = lockedTime,
                    failedAttempts = failedAttempts,
                    isListening = isListening,
                    isUnauthorizedAccess = isUnauthorizedAccess,
                    onVoiceUnlock = { startVoiceRecognition() },
                    onEmergencyCall = { makeEmergencyCall() }
                )
            }
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        if (::speechRecognizer.isInitialized) {
            speechRecognizer.destroy()
        }
    }
    
    private fun startVoiceRecognition() {
        // Check permission
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.RECORD_AUDIO),
                RECORD_AUDIO_PERMISSION_CODE
            )
            return
        }
        
        if (isListening) return
        
        isListening = true
        
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                android.util.Log.d("VoiceUnlock", "Ready for speech")
            }
            
            override fun onBeginningOfSpeech() {
                android.util.Log.d("VoiceUnlock", "Speech started")
            }
            
            override fun onRmsChanged(rmsdB: Float) {}
            
            override fun onBufferReceived(buffer: ByteArray?) {}
            
            override fun onEndOfSpeech() {
                isListening = false
                android.util.Log.d("VoiceUnlock", "Speech ended")
            }
            
            override fun onError(error: Int) {
                isListening = false
                val errorMsg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected"
                    SpeechRecognizer.ERROR_NETWORK -> "Network error"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Speech timeout"
                    else -> "Error: $error"
                }
                android.util.Log.e("VoiceUnlock", errorMsg)
                Toast.makeText(this@EmergencyLockActivity, errorMsg, Toast.LENGTH_SHORT).show()
            }
            
            override fun onResults(results: Bundle?) {
                isListening = false
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    val spokenText = matches[0].lowercase()
                    android.util.Log.d("VoiceUnlock", "Recognized: $spokenText")
                    verifyCodeword(spokenText)
                }
            }
            
            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION
                )
                if (!matches.isNullOrEmpty()) {
                    android.util.Log.d("VoiceUnlock", "Partial: ${matches[0]}")
                }
            }
            
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        
        try {
            speechRecognizer.startListening(intent)
            Toast.makeText(this, "🎤 Listening... Speak your codeword", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            isListening = false
            android.util.Log.e("VoiceUnlock", "Failed to start listening", e)
            Toast.makeText(this, "Voice recognition failed", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun verifyCodeword(spokenText: String) {
        val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
        val savedCodeword = prefs.getString("voice_codeword", "axiom unlock")?.lowercase() ?: "axiom unlock"
        
        android.util.Log.d("VoiceUnlock", "Comparing: '$spokenText' with '$savedCodeword'")
        
        // Check if spoken text contains or matches the codeword
        if (spokenText.contains(savedCodeword) || 
            calculateSimilarity(spokenText, savedCodeword) > 0.7) {
            // SUCCESS - Unlock device
            Toast.makeText(this, "✅ Codeword verified! Unlocking...", Toast.LENGTH_SHORT).show()
            unlockDevice()
        } else {
            // FAILED - Wrong codeword
            failedAttempts++
            Toast.makeText(
                this,
                "❌ Incorrect codeword! ($failedAttempts/$MAX_ATTEMPTS)",
                Toast.LENGTH_LONG
            ).show()
            
            if (failedAttempts >= MAX_ATTEMPTS) {
                handleMaxAttemptsReached()
            }
            
            // Notify service of failed attempt
            val intent = Intent(this, UnauthorizedAccessProtectionService::class.java)
            intent.action = "LOCK_FAILED"
            startService(intent)
        }
    }
    
    private fun calculateSimilarity(text1: String, text2: String): Double {
        // Simple similarity check based on Levenshtein distance
        val longer = if (text1.length > text2.length) text1 else text2
        val shorter = if (text1.length > text2.length) text2 else text1
        
        if (longer.isEmpty()) return 1.0
        
        val editDistance = levenshteinDistance(longer, shorter)
        return (longer.length - editDistance).toDouble() / longer.length
    }
    
    private fun levenshteinDistance(s1: String, s2: String): Int {
        val costs = IntArray(s2.length + 1)
        for (i in 0..s1.length) {
            var lastValue = i
            for (j in 0..s2.length) {
                if (i == 0) {
                    costs[j] = j
                } else if (j > 0) {
                    var newValue = costs[j - 1]
                    if (s1[i - 1] != s2[j - 1]) {
                        newValue = minOf(
                            minOf(newValue, lastValue),
                            costs[j]
                        ) + 1
                    }
                    costs[j - 1] = lastValue
                    lastValue = newValue
                }
            }
            if (i > 0) costs[s2.length] = lastValue
        }
        return costs[s2.length]
    }
    
    private fun unlockDevice() {
        // Notify service to unlock
        val intent = Intent(this, UnauthorizedAccessProtectionService::class.java)
        intent.action = "UNLOCK_DEVICE"
        startService(intent)
        
        // Close this activity
        finish()
    }
    
    private fun handleMaxAttemptsReached() {
        Toast.makeText(
            this,
            "⚠️ Max attempts reached! Taking intruder photo...",
            Toast.LENGTH_LONG
        ).show()
        
        // Service will handle intruder detection
    }
    
    private fun makeEmergencyCall() {
        // Emergency SOS button (could call trusted contact)
        Toast.makeText(this, "Emergency SOS activated", Toast.LENGTH_SHORT).show()
    }
    
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == RECORD_AUDIO_PERMISSION_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startVoiceRecognition()
            } else {
                Toast.makeText(
                    this,
                    "Microphone permission required for voice unlock",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}

@Composable
fun EmergencyLockScreen(
    appName: String,
    lockedTime: Long,
    failedAttempts: Int,
    isListening: Boolean,
    isUnauthorizedAccess: Boolean = false,
    onVoiceUnlock: () -> Unit,
    onEmergencyCall: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )
    
    var currentTime by remember { mutableStateOf(System.currentTimeMillis()) }
    
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            currentTime = System.currentTimeMillis()
        }
    }
    
    val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF8B0000))  // Dark red background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top section - Warning
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Locked",
                    modifier = Modifier
                        .size(80.dp)
                        .scale(scale),
                    tint = Color.White
                )
                
                Spacer(modifier = Modifier.height(24.dp))
                
                Text(
                    text = "🚨 DEVICE LOCKED",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color.White.copy(alpha = 0.2f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isUnauthorizedAccess) {
                            Text(
                                text = "⚠️ INTRUDER DETECTED ⚠️",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFD700),  // Gold color
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Photos sent to trusted contact",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                        
                        Text(
                            text = "Unauthorized access attempt to:",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        Text(
                            text = appName,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        Text(
                            text = "Time: ${timeFormatter.format(Date(lockedTime))}",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
                
                if (failedAttempts > 0) {
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFFF6B6B)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "⚠️ Failed Attempts: $failedAttempts/3",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
            
            // Middle section - Voice unlock button
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = onVoiceUnlock,
                    modifier = Modifier
                        .size(120.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListening) Color(0xFF4CAF50) else Color.White
                    ),
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 8.dp,
                        pressedElevation = 12.dp
                    )
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Filled.Mic else Icons.Filled.MicNone,
                        contentDescription = "Voice Unlock",
                        modifier = Modifier.size(48.dp),
                        tint = if (isListening) Color.White else Color(0xFF8B0000)
                    )
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    text = if (isListening) "🎤 Listening..." else "Tap to speak your codeword",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Text(
                    text = "Say your voice password to unlock",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }
            
            // Bottom section - Emergency button
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 24.dp)
            ) {
                OutlinedButton(
                    onClick = onEmergencyCall,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.EmergencyShare,
                        contentDescription = "Emergency",
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Emergency SOS")
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Text(
                    text = "Current time: ${timeFormatter.format(Date(currentTime))}",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }
        }
    }
}
