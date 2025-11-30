package com.example.axiom

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.axiom.data.AppDatabase
import com.example.axiom.data.ThreatLog
import com.example.axiom.data.ThreatType
import com.example.axiom.data.SeverityLevel
import com.example.axiom.services.AxiomSecurityService
import com.example.axiom.ui.theme.AxiomTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class LockdownOverlayActivity : ComponentActivity() {
    
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var database: AppDatabase
    private lateinit var speechRecognizer: SpeechRecognizer
    private var isListening = false
    private var blockedApp = ""
    
    companion object {
        private const val TAG = "LockdownOverlay"
        private const val RECORD_AUDIO_PERMISSION_REQUEST = 1001
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Make this activity full-screen and over everything
        setupFullScreenOverlay()
        
        // Get blocked app info
        blockedApp = intent.getStringExtra("BLOCKED_APP") ?: "Unknown App"
        
        // Initialize database
        database = AppDatabase.getDatabase(this)
        
        // Initialize speech recognition
        initializeSpeechRecognition()
        
        // Start listening for voice command
        startVoiceRecognition()
        
        setContent {
            AxiomTheme {
                LockdownScreen(
                    blockedApp = blockedApp,
                    onVoiceCommandDetected = { command ->
                        serviceScope.launch {
                            handleVoiceCommand(command)
                        }
                    }
                )
            }
        }
    }
    
    private fun setupFullScreenOverlay() {
        // Make activity appear over lock screen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        
        // Hide status bar and navigation bar
        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        
        // Prevent back button and home button
        window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
    }
    
    private fun initializeSpeechRecognition() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) 
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.RECORD_AUDIO),
                RECORD_AUDIO_PERMISSION_REQUEST
            )
        } else {
            setupSpeechRecognizer()
        }
    }
    
    private fun setupSpeechRecognizer() {
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                Log.d(TAG, "Ready for speech")
            }
            
            override fun onBeginningOfSpeech() {
                Log.d(TAG, "Beginning of speech")
            }
            
            override fun onRmsChanged(rmsdB: Float) {
                // Volume level changed
            }
            
            override fun onBufferReceived(buffer: ByteArray?) {
                // Audio buffer received
            }
            
            override fun onEndOfSpeech() {
                Log.d(TAG, "End of speech")
            }
            
            override fun onError(error: Int) {
                Log.e(TAG, "Speech recognition error: $error")
                // Restart listening after error
                if (AxiomSecurityService.isLockdownActive) {
                    startVoiceRecognition()
                }
            }
            
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    val spokenText = matches[0].lowercase()
                    Log.d(TAG, "Recognized speech: $spokenText")
                    serviceScope.launch {
                        handleVoiceCommand(spokenText)
                    }
                } else {
                    // Restart listening if no results
                    if (AxiomSecurityService.isLockdownActive) {
                        startVoiceRecognition()
                    }
                }
            }
            
            override fun onPartialResults(partialResults: Bundle?) {
                // Partial results received
            }
            
            override fun onEvent(eventType: Int, params: Bundle?) {
                // Event received
            }
        })
    }
    
    private fun startVoiceRecognition() {
        if (!isListening && ::speechRecognizer.isInitialized) {
            try {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                
                speechRecognizer.startListening(intent)
                isListening = true
                Log.d(TAG, "Started voice recognition")
            } catch (e: Exception) {
                Log.e(TAG, "Error starting voice recognition", e)
            }
        }
    }
    
    private fun stopVoiceRecognition() {
        if (isListening && ::speechRecognizer.isInitialized) {
            try {
                speechRecognizer.stopListening()
                isListening = false
                Log.d(TAG, "Stopped voice recognition")
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping voice recognition", e)
            }
        }
    }
    
    private suspend fun handleVoiceCommand(command: String) {
        try {
            // Get the configured voice command from database
            val voiceCommand = database.voiceCommandDao().getActiveCommand()
            val expectedCommand = voiceCommand?.command?.lowercase() ?: "unlock axiom"
            
            Log.d(TAG, "Checking voice command: '$command' against expected: '$expectedCommand'")
            
            if (command.contains(expectedCommand)) {
                Log.d(TAG, "Voice command matched! Unlocking device...")
                
                // Unlock the device
                unlockDevice()
                
                // Log successful recovery
                val threatLog = ThreatLog(
                    threatType = ThreatType.VOICE_RECOVERY_SUCCESS,
                    description = "Device unlocked with voice command",
                    severity = SeverityLevel.LOW,
                    details = "Command used: $command"
                )
                database.threatLogDao().insert(threatLog)
                
            } else {
                Log.d(TAG, "Voice command did not match. Continuing lockdown...")
                // Restart listening
                startVoiceRecognition()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling voice command", e)
        }
    }
    
    private fun unlockDevice() {
        // Set authorized state
        AxiomSecurityService.isAuthorized = true
        AxiomSecurityService.isLockdownActive = false
        
        // Stop voice recognition
        stopVoiceRecognition()
        
        // Show success message
        Toast.makeText(this, "Device unlocked successfully!", Toast.LENGTH_SHORT).show()
        
        // Finish this activity
        finish()
    }
    
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Block all key events except power button
        return when (keyCode) {
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_APP_SWITCH -> true // Consume these events
            else -> super.onKeyDown(keyCode, event)
        }
    }
    
    override fun onBackPressed() {
        // Do nothing - prevent back button
    }
    
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        
        when (requestCode) {
            RECORD_AUDIO_PERMISSION_REQUEST -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    setupSpeechRecognizer()
                    startVoiceRecognition()
                } else {
                    Log.e(TAG, "Record audio permission denied")
                    Toast.makeText(this, "Microphone permission required for voice unlock", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        stopVoiceRecognition()
        if (::speechRecognizer.isInitialized) {
            speechRecognizer.destroy()
        }
        serviceScope.cancel()
    }
}

@Composable
fun LockdownScreen(
    blockedApp: String,
    onVoiceCommandDetected: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Warning Icon
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                modifier = Modifier.size(120.dp),
                tint = Color.Red
            )
            
            Spacer(modifier = Modifier.height(32.dp))
            
            // Main Message
            Text(
                text = "DEVICE LOCKED BY AXIOM",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Subtitle
            Text(
                text = "Unauthorized access detected",
                fontSize = 18.sp,
                color = Color.Gray,
                textAlign = TextAlign.Center
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            // Blocked App Info
            Text(
                text = "Blocked app: $blockedApp",
                fontSize = 16.sp,
                color = Color.Red,
                textAlign = TextAlign.Center
            )
            
            Spacer(modifier = Modifier.height(48.dp))
            
            // Instructions
            Text(
                text = "Speak your voice command to unlock",
                fontSize = 16.sp,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Microphone Icon
            Icon(
                Icons.Default.Mic,
                contentDescription = "Listening",
                modifier = Modifier.size(48.dp),
                tint = Color.Green
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                text = "Listening...",
                fontSize = 14.sp,
                color = Color.Green,
                textAlign = TextAlign.Center
            )
        }
    }
}