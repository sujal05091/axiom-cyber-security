package com.example.axiom.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.example.axiom.MainActivity
import com.example.axiom.data.SeverityLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

/**
 * SILENT Intruder Monitoring Service
 * Detects unauthorized phone access and silently sends alert WITHOUT locking screen
 * Runs as FOREGROUND SERVICE for persistent background operation
 */
class SilentIntruderMonitorService : Service() {
    
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var emergencyAlertService: EmergencyAlertService
    private lateinit var backgroundCameraService: BackgroundCameraService
    private lateinit var faceRecognitionService: FaceRecognitionService
    
    private var lastAuthTime = 0L
    private var hasAlertedForThisSession = false
    private var consecutiveFailedAttempts = 0
    private var isFaceRecognitionMode = false
    
    companion object {
        private const val TAG = "SilentMonitor"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "silent_monitor_channel"
        private const val AUTH_VALIDITY_DURATION = 10 * 60 * 1000L // 10 minutes
        var isServiceRunning = false
    }
    
    override fun onCreate() {
        super.onCreate()
        
        android.util.Log.d(TAG, "🛡️ Silent Monitoring Service CREATED")
        
        emergencyAlertService = EmergencyAlertService(this)
        backgroundCameraService = BackgroundCameraService(this)
        faceRecognitionService = FaceRecognitionService(this)
        
        // Check if face recognition is enrolled
        isFaceRecognitionMode = faceRecognitionService.isFaceEnrolled()
        
        android.util.Log.d(TAG, "Silent monitoring service created")
        android.util.Log.d(TAG, "Face recognition mode: $isFaceRecognitionMode")
        
        // Register screen unlock receiver
        registerScreenUnlockReceiver()
        
        // Start as foreground service
        startForegroundService()
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        android.util.Log.d(TAG, "🚀 Silent monitoring STARTED")
        
        when (intent?.action) {
            "BIOMETRIC_AUTH_SUCCESS" -> {
                handleAuthSuccess()
            }
            "BIOMETRIC_AUTH_FAILED" -> {
                handleAuthFailure()
            }
            "DEVICE_UNLOCKED" -> {
                handleDeviceUnlock()
            }
        }
        
        isServiceRunning = true
        
        // Return START_STICKY to ensure service restarts if killed
        return START_STICKY
    }
    
    private fun startForegroundService() {
        createNotificationChannel()
        
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_IMMUTABLE
        )
        
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Axiom Security Active")
            .setContentText("Silent monitoring protecting your device")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        
        startForeground(NOTIFICATION_ID, notification)
        android.util.Log.d(TAG, "✅ Running as FOREGROUND SERVICE")
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Silent Monitoring",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background security monitoring"
                setShowBadge(false)
            }
            
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    override fun onDestroy() {
        super.onDestroy()
        isServiceRunning = false
        try {
            unregisterReceiver(screenReceiver)
        } catch (e: Exception) {
            android.util.Log.e("SilentMonitor", "Error unregistering receiver", e)
        }
    }
    
    /**
     * Monitor screen unlock events
     */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> {
                    android.util.Log.d("SilentMonitor", "Screen turned ON")
                }
                Intent.ACTION_USER_PRESENT -> {
                    // Device unlocked by user
                    android.util.Log.d("SilentMonitor", "Device unlocked")
                    handleDeviceUnlock()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    android.util.Log.d("SilentMonitor", "Screen turned OFF")
                    // Reset session when screen off
                    hasAlertedForThisSession = false
                }
            }
        }
    }
    
    private fun registerScreenUnlockReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
        android.util.Log.d("SilentMonitor", "Screen receiver registered")
    }
    
    private fun handleAuthSuccess() {
        lastAuthTime = System.currentTimeMillis()
        consecutiveFailedAttempts = 0
        hasAlertedForThisSession = false
        
        // Save to preferences with both timestamps
        val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
        prefs.edit()
            .putLong("last_auth_time", lastAuthTime)
            .putLong("last_biometric_time", lastAuthTime) // Also update biometric time
            .apply()
        
        android.util.Log.i("SilentMonitor", "✅ AUTHORIZED USER - Authentication successful, monitoring reset")
        
        // If face recognition mode, also update face recognition timestamp
        if (isFaceRecognitionMode) {
            prefs.edit().putLong("last_face_auth_time", lastAuthTime).apply()
        }
    }
    
    private fun handleAuthFailure() {
        consecutiveFailedAttempts++
        android.util.Log.w("SilentMonitor", "⚠️ Auth failed - attempt #$consecutiveFailedAttempts")
        
        // After 2 failed biometric attempts, trigger silent alert
        if (consecutiveFailedAttempts >= 2 && !hasAlertedForThisSession) {
            triggerSilentAlert("Multiple failed authentication attempts")
        }
    }
    
    private fun handleDeviceUnlock() {
        android.util.Log.d("SilentMonitor", "Device unlocked - checking authorization...")
        
        val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
        val isProtectionEnabled = prefs.getBoolean("unauthorized_protection_enabled", false)
        
        if (!isProtectionEnabled) {
            android.util.Log.d("SilentMonitor", "Protection disabled - skipping check")
            return
        }
        
        if (isFaceRecognitionMode && faceRecognitionService.isFaceEnrolled()) {
            // FACE RECOGNITION MODE - Most secure
            android.util.Log.d("SilentMonitor", "Using face recognition for authorization")
            
            // Wait 3 seconds for face to be visible, then capture and verify
            Handler(Looper.getMainLooper()).postDelayed({
                performFaceVerification()
            }, 3000)
        } else {
            // BIOMETRIC + TIME MODE - Fallback for non-enrolled users
            android.util.Log.d("SilentMonitor", "Using biometric + time-based auth")
            
            val lastAuth = prefs.getLong("last_auth_time", 0)
            val currentTime = System.currentTimeMillis()
            val isRecentlyAuthorized = (currentTime - lastAuth) < AUTH_VALIDITY_DURATION
            
            // Also check if device was unlocked with biometric in last 30 seconds
            val lastBiometricTime = prefs.getLong("last_biometric_time", 0)
            val isRecentBiometric = (currentTime - lastBiometricTime) < 30000L // 30 seconds
            
            val isAuthorized = isRecentlyAuthorized || isRecentBiometric
            
            android.util.Log.d("SilentMonitor", "Auth check - Recent auth: $isRecentlyAuthorized, Recent biometric: $isRecentBiometric")
            
            if (!isAuthorized && !hasAlertedForThisSession) {
                android.util.Log.e("SilentMonitor", "🚨 UNAUTHORIZED UNLOCK DETECTED!")
                Handler(Looper.getMainLooper()).postDelayed({
                    triggerSilentAlert("Unauthorized device unlock - No recent authorization")
                }, 3000)
            } else if (isAuthorized) {
                android.util.Log.i("SilentMonitor", "✅ AUTHORIZED - Recent authentication detected")
            }
        }
    }
    
    /**
     * Perform face verification using front camera
     */
    private fun performFaceVerification() {
        if (hasAlertedForThisSession) {
            android.util.Log.d(TAG, "Already alerted this session, skipping face check")
            return
        }
        
        serviceScope.launch {
            try {
                android.util.Log.d(TAG, "📸 Capturing face for verification using background camera...")
                
                // Capture photo using background camera service
                val photoPath = backgroundCameraService.captureSilentPhoto()
                
                if (photoPath != null) {
                    val bitmap = BitmapFactory.decodeFile(photoPath)
                    
                    if (bitmap != null) {
                        // Verify face
                        val result = faceRecognitionService.verifyFace(bitmap)
                        
                        android.util.Log.d(TAG, "Face verification result: ${result.message}")
                        android.util.Log.d(TAG, "Match: ${result.isMatch}, Confidence: ${result.confidence}")
                        
                        if (result.isMatch) {
                            // AUTHORIZED - It's the owner!
                            android.util.Log.i(TAG, "✅ AUTHORIZED - Owner's face recognized!")
                            hasAlertedForThisSession = false
                            consecutiveFailedAttempts = 0
                        } else {
                            // UNAUTHORIZED - Not the owner!
                            android.util.Log.e(TAG, "🚨 UNAUTHORIZED - Face does NOT match!")
                            android.util.Log.e(TAG, "Triggering silent alert for stranger")
                            
                            triggerSilentAlert("Unauthorized person detected (Face not recognized)")
                        }
                    } else {
                        android.util.Log.w(TAG, "Failed to decode captured photo")
                    }
                } else {
                    android.util.Log.w(TAG, "Failed to capture face photo")
                }
                
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Error in face verification", e)
            }
        }
    }
    
    /**
     * SILENT ALERT - Capture photos and send WhatsApp WITHOUT showing anything to intruder
     */
    private fun triggerSilentAlert(reason: String) {
        if (hasAlertedForThisSession) {
            android.util.Log.d("SilentMonitor", "Already alerted this session, skipping")
            return
        }
        
        hasAlertedForThisSession = true
        
        android.util.Log.e("SilentMonitor", "🚨 TRIGGERING SILENT ALERT: $reason")
        
        serviceScope.launch {
            try {
                // Get trusted contact
                val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
                val trustedContact = prefs.getString("trusted_contact", "") ?: ""
                
                if (trustedContact.isEmpty()) {
                    android.util.Log.w("SilentMonitor", "No trusted contact set - cannot send alert")
                    return@launch
                }
                
                // Step 1: Silently capture 4-5 photos using background camera
                android.util.Log.d("SilentMonitor", "📸 Silently capturing intruder photos with background camera...")
                
                val photoPaths = backgroundCameraService.captureMultipleSilentPhotos(5)
                
                android.util.Log.i("SilentMonitor", "📸 Captured ${photoPaths.size} photos")
                
                // Step 2: Get GPS location
                android.util.Log.d("SilentMonitor", "📍 Getting GPS location...")
                val location = emergencyAlertService.getCurrentLocation()
                val locationText = location?.let {
                    "📍 GPS: https://maps.google.com/?q=${it.latitude},${it.longitude}"
                } ?: "📍 Location: Unavailable"
                
                android.util.Log.i("SilentMonitor", locationText)
                
                // Step 3: Create alert message
                val timestamp = java.text.SimpleDateFormat(
                    "dd/MM/yyyy HH:mm:ss",
                    java.util.Locale.getDefault()
                ).format(java.util.Date())
                
                val alertMessage = """
                    🚨 *ALERT: UNAUTHORIZED ACCESS*
                    
                    Someone has accessed your phone!
                    
                    *Reason:* $reason
                    *Time:* $timestamp
                    *Photos:* ${photoPaths.size} captured
                    
                    $locationText
                    
                    ⚠️ *SILENT ALERT* - Person is unaware
                    
                    - Axiom Security
                """.trimIndent()
                
                // Step 4: Send WhatsApp message SILENTLY
                android.util.Log.d("SilentMonitor", "📤 Sending WhatsApp alert...")
                val result = emergencyAlertService.sendEmergencyAlert(
                    trustedContact,
                    alertMessage,
                    photoPaths.firstOrNull() // Send first photo
                )
                
                android.util.Log.i("SilentMonitor", "✅ Alert sent via ${result.method.name}: ${result.message}")
                
                // Optional: Send remaining photos as separate messages
                if (photoPaths.size > 1) {
                    delay(2000)
                    for (i in 1 until photoPaths.size.coerceAtMost(3)) {
                        try {
                            emergencyAlertService.sendEmergencyAlert(
                                trustedContact,
                                "📸 Photo ${i + 1}",
                                photoPaths[i]
                            )
                            delay(1000)
                        } catch (e: Exception) {
                            android.util.Log.e("SilentMonitor", "Error sending photo $i", e)
                        }
                    }
                }
                
                android.util.Log.i("SilentMonitor", "✅ SILENT ALERT COMPLETE - Intruder unaware!")
                
            } catch (e: Exception) {
                android.util.Log.e("SilentMonitor", "❌ Error in silent alert", e)
            }
        }
    }
    
    /**
     * Check if user is authorized (called by other components)
     */
    fun isUserAuthorized(): Boolean {
        val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
        val lastAuth = prefs.getLong("last_auth_time", 0)
        val currentTime = System.currentTimeMillis()
        return (currentTime - lastAuth) < AUTH_VALIDITY_DURATION
    }
}
