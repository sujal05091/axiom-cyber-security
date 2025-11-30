package com.example.axiom.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.*
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import androidx.camera.camera2.Camera2Config
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.example.axiom.EmergencyLockActivity
import com.example.axiom.MainActivity
import com.example.axiom.data.*
import com.example.axiom.services.FaceRecognitionService
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import android.app.ActivityManager
import android.app.AppOpsManager
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.telephony.SmsManager
import android.Manifest
import com.example.axiom.data.ThreatType
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.coroutines.resumeWithException

class AxiomSecurityService : Service() {
    
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var database: AppDatabase
    private lateinit var faceDetector: FaceDetector
    private lateinit var faceRecognitionService: FaceRecognitionService
    private lateinit var backgroundCameraService: BackgroundCameraService
    
    // Global security state
    companion object {
        @Volatile
        var isAuthorized: Boolean = true
        @Volatile
        var isLockdownActive: Boolean = false
        @Volatile
        var lastAuthTime: Long = System.currentTimeMillis()
        
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "axiom_security_service"
        const val WORK_NAME = "continuous_auth_work" // Made public for BatteryMonitorWorker
    }
    
    override fun onCreate() {
        super.onCreate()
        Log.d("AxiomSecurity", "Service created")
        
        database = AppDatabase.getDatabase(this)
        initializeFaceDetection()
        faceRecognitionService = FaceRecognitionService(this)
        backgroundCameraService = BackgroundCameraService(this)
        startContinuousAuthWork()
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d("AxiomSecurity", "Service started")
        
        createNotificationChannel()
        val notification = createNotification()
        startForeground(NOTIFICATION_ID, notification)
        
        return START_STICKY
    }
    
    private fun initializeFaceDetection() {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE) // Better accuracy for recognition
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.15f) // Slightly larger minimum size for better quality
            .enableTracking() // Enable tracking for better performance
            .build()
            
        faceDetector = FaceDetection.getClient(options)
        
        Log.d("AxiomSecurity", "Face detection initialized with enhanced accuracy settings")
    }
    
    private fun startContinuousAuthWork() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .setRequiresBatteryNotLow(true)
            .setRequiresCharging(false) // Don't require charging
            .build()
            
        // Adaptive scheduling based on battery level
        val batteryLevel = getBatteryPercentage()
        val intervalMinutes = when {
            batteryLevel < 20 -> 15 // Conserve battery: check every 15 minutes
            batteryLevel < 50 -> 10 // Moderate battery: check every 10 minutes
            else -> 5 // Good battery: check every 5 minutes for maximum security
        }
        
        Log.d("AxiomSecurity", "Scheduling continuous auth with adaptive interval: $intervalMinutes minutes (battery: $batteryLevel%)")
        
        val authWork = PeriodicWorkRequestBuilder<ContinuousAuthWorker>(
            intervalMinutes.toLong(), TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setInitialDelay(2, TimeUnit.MINUTES) // Start after a brief delay
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 2, TimeUnit.MINUTES)
            .build()
            
        WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.REPLACE,
                authWork
            )
            
        // Also run once immediately for quick initial check
        val oneTimeRequest = OneTimeWorkRequestBuilder<ContinuousAuthWorker>()
            .setConstraints(constraints)
            .setInitialDelay(30, TimeUnit.SECONDS) // Quick initial check
            .build()
            
        WorkManager.getInstance(this)
            .enqueue(oneTimeRequest)
            
        Log.d("AxiomSecurity", "Continuous auth work scheduled with adaptive battery optimization")
        
        // Schedule battery monitoring to adjust intervals dynamically
        scheduleBatteryMonitoring()
    }
    
    /**
     * Get current battery percentage with detailed status
     */
    private fun getBatteryPercentage(): Int {
        return try {
            val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || 
                           status == BatteryManager.BATTERY_STATUS_FULL
            
            if (level != -1 && scale != -1) {
                val percentage = (level * 100 / scale.toFloat()).toInt()
                
                // If charging, we can be more aggressive with security checks
                if (isCharging) {
                    Log.d("AxiomSecurity", "Device is charging ($percentage%), maintaining optimal security frequency")
                }
                
                percentage
            } else {
                100 // Assume full battery if we can't determine
            }
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Error getting battery percentage", e)
            100 // Assume full battery on error
        }
    }
    
    /**
     * Check if device is currently charging
     */
    private fun isDeviceCharging(): Boolean {
        return try {
            val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            status == BatteryManager.BATTERY_STATUS_CHARGING || 
            status == BatteryManager.BATTERY_STATUS_FULL
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Error checking charging status", e)
            false
        }
    }
    
    /**
     * Schedule battery monitoring to dynamically adjust auth intervals
     */
    private fun scheduleBatteryMonitoring() {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(false)
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()
            
        // Check battery level every 30 minutes to adjust auth frequency
        val batteryWork = PeriodicWorkRequestBuilder<BatteryMonitorWorker>(
            30, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setInitialDelay(30, TimeUnit.MINUTES)
            .build()
            
        WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork(
                "battery_monitor_work",
                ExistingPeriodicWorkPolicy.KEEP,
                batteryWork
            )
    }
    
    suspend fun performContinuousAuth(): Boolean {
        Log.d("AxiomSecurity", "Performing continuous auth with enhanced error handling...")
        
        try {
            // Check if continuous auth is enabled
            val settings = database.securitySettingsDao().getSettings()
            if (settings?.isContinuousAuthEnabled != true) {
                Log.d("AxiomSecurity", "Continuous auth disabled - skipping authentication")
                return true
            }
            
            // Check battery level before proceeding (avoid draining battery)
            if (isBatteryLow()) {
                Log.w("AxiomSecurity", "Battery level low - skipping continuous auth to conserve power")
                return true
            }
            
            // Get current battery level for adaptive processing
            val batteryLevel = getBatteryPercentage()
            val isCharging = isDeviceCharging()
            
            // Adaptive processing based on battery level
            val maxRecognitionTime = when {
                batteryLevel < 20 && !isCharging -> 5000L // 5 seconds for low battery
                batteryLevel < 50 && !isCharging -> 8000L // 8 seconds for moderate battery
                else -> 10000L // 10 seconds for good battery or charging
            }
            
            // Capture image from front camera with adaptive retry attempts
            val maxRetries = when {
                batteryLevel < 30 && !isCharging -> 1 // Only 1 retry for low battery
                else -> 2 // Normal retries
            }
            
            Log.d("AxiomSecurity", "Continuous auth with adaptive settings - Battery: $batteryLevel%, MaxTime: ${maxRecognitionTime}ms, Retries: $maxRetries")
            
            val image = captureFrontCameraImageWithRetry(maxRetries = maxRetries)
            
            if (image == null) {
                Log.w("AxiomSecurity", "Failed to capture image after multiple attempts")
                
                // Log camera failure but don't trigger lockdown
                val threatLog = ThreatLog(
                    threatType = ThreatType.UNAUTHORIZED_ACCESS,
                    description = "Camera failure during continuous auth",
                    severity = SeverityLevel.MEDIUM,
                    details = "Multiple camera capture attempts failed. This could indicate camera hardware issues or permissions problems."
                )
                database.threatLogDao().insert(threatLog)
                
                return true // Don't trigger lockdown on camera failure
            }
            
            Log.d("AxiomSecurity", "Image captured successfully, processing for face recognition")
            
            // Process image with face recognition with adaptive timeout
            val recognitionResult = withContext(Dispatchers.Default) {
                try {
                    withTimeout(maxRecognitionTime) { // Adaptive timeout for face recognition
                        faceRecognitionService.verifyFace(image)
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.e("AxiomSecurity", "Face recognition timed out", e)
                    FaceVerificationResult(isMatch = false, confidence = 0f, message = "Recognition timeout")
                } catch (e: Exception) {
                    Log.e("AxiomSecurity", "Face recognition failed", e)
                    FaceVerificationResult(isMatch = false, confidence = 0f, message = "Recognition error: ${e.message}")
                }
            }
            
            val isRecognized = recognitionResult.isMatch
            val confidence = recognitionResult.confidence
            
            Log.d("AxiomSecurity", "Face recognition result: $isRecognized (${confidence * 100}% confidence) - ${recognitionResult.message}")
            
            // Apply confidence threshold (only trigger if confidence is very low)
            val shouldTriggerLockdown = !isRecognized && confidence < 0.2f
            
            // Battery-aware lockdown decision
            val shouldActuallyTriggerLockdown = when {
                batteryLevel < 15 && !isCharging -> {
                    Log.w("AxiomSecurity", "Very low battery, skipping lockdown to conserve power")
                    false
                }
                else -> shouldTriggerLockdown
            }
            
            if (shouldActuallyTriggerLockdown) {
                Log.w("AxiomSecurity", "ALERT: Unauthorized user detected during background monitoring (confidence: ${confidence * 100}%)")
                handleUnauthorizedUser(image)
                isAuthorized = false
                lastAuthTime = System.currentTimeMillis()
                
                // Log the security incident
                val threatLog = ThreatLog(
                    threatType = ThreatType.UNAUTHORIZED_ACCESS,
                    description = "Unauthorized access detected with low confidence",
                    severity = SeverityLevel.HIGH,
                    details = "Face recognition confidence: ${confidence * 100}%\nMessage: ${recognitionResult.message}"
                )
                database.threatLogDao().insert(threatLog)
                
            } else if (!isRecognized && confidence >= 0.2f) {
                // Medium confidence failure - log but don't trigger lockdown
                Log.w("AxiomSecurity", "Suspicious activity detected (confidence: ${confidence * 100}%) - monitoring continued")
                
                val threatLog = ThreatLog(
                    threatType = ThreatType.SUSPICIOUS_PERMISSION,
                    description = "Suspicious face recognition result",
                    severity = SeverityLevel.MEDIUM,
                    details = "Face recognition confidence: ${confidence * 100}%\nMessage: ${recognitionResult.message}"
                )
                database.threatLogDao().insert(threatLog)
                
                isAuthorized = true
                lastAuthTime = System.currentTimeMillis()
            } else {
                // Successful recognition
                isAuthorized = true
                lastAuthTime = System.currentTimeMillis()
                Log.d("AxiomSecurity", "User successfully authenticated (confidence: ${confidence * 100}%)")
            }
            
            return isAuthorized
            
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Critical error in continuous auth", e)
            
            // Log critical errors
                val threatLog = ThreatLog(
                    threatType = ThreatType.UNAUTHORIZED_ACCESS,
                    description = "Critical error during continuous authentication",
                    severity = SeverityLevel.CRITICAL,
                    details = "Error: ${e.message}\nStack trace: ${e.stackTraceToString()}"
                )
            database.threatLogDao().insert(threatLog)
            
            return true // Don't trigger lockdown on critical errors
        }
    }
    
    /**
     * Capture image from front camera for face recognition
     * Uses BackgroundCameraService for headless camera operations
     */
    private suspend fun captureFrontCameraImage(): Bitmap? {
        return withContext(Dispatchers.IO) {
            try {
                Log.d("AxiomSecurity", "Starting front camera capture using BackgroundCameraService...")
                
                // Capture photo using the background camera service
                val photoPath = backgroundCameraService.captureSilentPhoto()
                
                if (photoPath != null) {
                    Log.d("AxiomSecurity", "Image captured successfully: $photoPath")
                    
                    // Load and return bitmap
                    val bitmap = BitmapFactory.decodeFile(photoPath)
                    if (bitmap != null) {
                        Log.d("AxiomSecurity", "Bitmap loaded successfully: ${bitmap.width}x${bitmap.height}")
                        bitmap
                    } else {
                        Log.e("AxiomSecurity", "Failed to load bitmap from file")
                        null
                    }
                } else {
                    Log.e("AxiomSecurity", "Background camera service failed to capture photo")
                    null
                }
                
            } catch (e: Exception) {
                Log.e("AxiomSecurity", "Camera capture failed", e)
                null
            }
        }
    }
    
    private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
    
    /**
     * Check if battery level is too low for continuous auth
     */
    private fun isBatteryLow(): Boolean {
        return try {
            val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            
            if (level == -1 || scale == -1) {
                false // Can't determine battery level, proceed normally
            } else {
                val batteryPct = level * 100 / scale.toFloat()
                batteryPct < 15f // Consider low if below 15%
            }
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Error checking battery level", e)
            false // Proceed normally if we can't check battery
        }
    }
    
    /**
     * Capture front camera image with retry mechanism
     */
    private suspend fun captureFrontCameraImageWithRetry(maxRetries: Int): Bitmap? {
        var retryCount = 0
        var lastException: Exception? = null
        
        while (retryCount <= maxRetries) {
            try {
                val result = captureFrontCameraImage()
                if (result != null) {
                    return result
                }
                
                // If we got null but no exception, wait before retry
                delay(1000L * (retryCount + 1)) // Exponential backoff
                
            } catch (e: Exception) {
                lastException = e
                Log.w("AxiomSecurity", "Camera capture attempt ${retryCount + 1} failed: ${e.message}")
                
                // Wait before retry with exponential backoff
                delay(1000L * (retryCount + 1))
            }
            
            retryCount++
        }
        
        Log.e("AxiomSecurity", "All camera capture attempts failed", lastException)
        return null
    }
    
    private suspend fun handleUnauthorizedUser(image: Bitmap) {
        Log.d("AxiomSecurity", "Handling unauthorized user...")
        
        try {
            // Save image locally
            val imagePath = saveIntruderImage(image)
            
            // Get location
            val location = getCurrentLocation()
            
            // Send alerts
            sendUnauthorizedAlert(imagePath, location)
            sendWhatsAppAlert(imagePath, location) // Send WhatsApp alert
            
            // Block sensitive apps immediately
            blockSensitiveApps()
            
            // Log the incident
            val threatLog = ThreatLog(
                threatType = ThreatType.UNAUTHORIZED_ACCESS,
                description = "Unauthorized user detected during continuous auth",
                severity = SeverityLevel.CRITICAL,
                details = "Image saved: $imagePath\nLocation: $location\nWhatsApp alert sent\nSensitive apps blocked"
            )
            database.threatLogDao().insert(threatLog)
            
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Error handling unauthorized user", e)
        }
    }
    
    private fun saveIntruderImage(bitmap: Bitmap): String {
        val timestamp = System.currentTimeMillis()
        val filename = "intruder_${timestamp}.jpg"
        val file = File(getExternalFilesDir(null), "intruders")
        if (!file.exists()) file.mkdirs()
        
        val imageFile = File(file, filename)
        val outputStream = FileOutputStream(imageFile)
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, outputStream)
        outputStream.close()
        
        return imageFile.absolutePath
    }
    
    /**
     * Send WhatsApp alert with intruder photo and location
     */
    private fun sendWhatsAppAlert(imagePath: String, location: String?) {
        try {
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val message = "🚨 INTRUDER ALERT! 🚨\n" +
                        "Time: $timestamp\n" +
                        "Location: ${location ?: "Unknown"}\n" +
                        "Device: ${Build.MODEL}\n" +
                        "Unauthorized access detected!"
            
            // Create WhatsApp intent
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "image/jpeg"
            intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(File(imagePath)))
            intent.putExtra(Intent.EXTRA_TEXT, message)
            intent.setPackage("com.whatsapp")
            
            // Add flags to start activity from service
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            
            // Send via WhatsApp
            startActivity(intent)
            
            Log.d("AxiomSecurity", "WhatsApp alert sent successfully")
            
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Failed to send WhatsApp alert", e)
            
            // Fallback: Send SMS if WhatsApp fails
            try {
                sendSMSAlert(location ?: "Unknown location")
            } catch (smsError: Exception) {
                Log.e("AxiomSecurity", "Failed to send SMS alert", smsError)
            }
        }
    }
    
    /**
     * Fallback SMS alert
     */
    private fun sendSMSAlert(location: String) {
        try {
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val smsMessage = "INTRUDER ALERT! Device: ${Build.MODEL}, Location: $location, Time: $timestamp"
            
            val smsManager = getSystemService(SmsManager::class.java)
            val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
            val emergencyNumber = prefs.getString("emergency_contact", "") ?: ""
            
            if (emergencyNumber.isNotEmpty()) {
                smsManager.sendTextMessage(emergencyNumber, null, smsMessage, null, null)
                Log.d("AxiomSecurity", "SMS alert sent to $emergencyNumber")
            }
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "SMS alert failed", e)
        }
    }
    
    /**
     * Block sensitive apps when unauthorized access is detected
     */
    private fun blockSensitiveApps() {
        try {
            val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
            val protectedApps = prefs.getStringSet("protected_apps", setOf(
                "com.google.android.apps.walletnfcrel", // Google Pay
                "com.whatsapp", // WhatsApp
                "com.instagram.android", // Instagram
                "com.facebook.katana", // Facebook
                "com.sec.android.app.sbrowser", // Samsung Browser
                "com.android.chrome", // Chrome
                "org.telegram.messenger" // Telegram
            )) ?: setOf()
            
            if (protectedApps.isNotEmpty()) {
                // Force close all protected apps
                val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val packageManager = packageManager
                
                protectedApps.forEach { packageName ->
                    try {
                        // Check if app is installed
                        packageManager.getPackageInfo(packageName, 0)
                        
                        // Kill background processes (this is the most effective method)
                        activityManager.killBackgroundProcesses(packageName)
                        
                        // Try to force stop the app (requires system permissions)
                        try {
                            // Show emergency lock screen with voice authentication for any blocked app
                            val lockIntent = Intent(this, EmergencyLockActivity::class.java)
                            lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            lockIntent.putExtra("BLOCKED_APP", packageName)
                            lockIntent.putExtra("unauthorized_access", true)
                            // Get app name from package manager
                            try {
                                val appInfo = packageManager.getApplicationInfo(packageName, 0)
                                val appName = packageManager.getApplicationLabel(appInfo).toString()
                                lockIntent.putExtra("app_name", appName)
                            } catch (e: Exception) {
                                lockIntent.putExtra("app_name", "Sensitive App")
                            }
                            startActivity(lockIntent)
                        } catch (e: SecurityException) {
                            Log.d("AxiomSecurity", "Cannot force stop app (requires system permissions): $packageName")
                        }
                        
                        Log.d("AxiomSecurity", "Blocked app: $packageName")
                        
                    } catch (e: PackageManager.NameNotFoundException) {
                        // App not installed, skip
                        Log.d("AxiomSecurity", "App not found: $packageName")
                    } catch (e: Exception) {
                        Log.e("AxiomSecurity", "Failed to block app: $packageName", e)
                    }
                }
                
                // Start continuous monitoring service
                startAppMonitoringService()
            }
            
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Error blocking sensitive apps", e)
        }
    }
    
    /**
     * Start app monitoring service to continuously block protected apps
     */
    private fun startAppMonitoringService() {
        try {
            val monitorIntent = Intent(this, AppMonitoringService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(monitorIntent)
            } else {
                startService(monitorIntent)
            }
            Log.d("AxiomSecurity", "App monitoring service started")
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Failed to start app monitoring service", e)
        }
    }
    
    private suspend fun getCurrentLocation(): String {
        return try {
            val fusedLocationClient = com.google.android.gms.location.LocationServices.getFusedLocationProviderClient(this)
            
            // Check location permission first
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return "Location unavailable (permission denied)"
            }
            
            // Use getCurrentLocation instead of lastLocation for better reliability
            val cancellationToken = CancellationTokenSource()
            val location = fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                cancellationToken.token
            ).await()
            
            if (location != null) {
                "https://maps.google.com/?q=${location.latitude},${location.longitude}"
            } else {
                "Location unavailable"
            }
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Error getting location", e)
            "Location unavailable"
        }
    }
    
    private suspend fun sendUnauthorizedAlert(imagePath: String, location: String) {
        try {
            val settings = database.securitySettingsDao().getSettings()
            val trustedNumber = settings?.trustedPhoneNumber ?: return
            
            val alertMessage = """
                🚨 ALERT: Your phone is being used by an unauthorized person.
                
                Location: $location
                Time: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())}
                
                - Axiom Security
            """.trimIndent()
            
            // Send SMS
            val smsManager = SmsManager.getDefault()
            smsManager.sendTextMessage(trustedNumber, null, alertMessage, null, null)
            
            Log.d("AxiomSecurity", "Alert sent to $trustedNumber")
            
        } catch (e: Exception) {
            Log.e("AxiomSecurity", "Error sending alert", e)
        }
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Axiom Security Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Continuous background authentication service"
                setShowBadge(false)
            }
            
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    private fun createNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE
        )
        
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Axiom Security Active")
            .setContentText("Continuous authentication running")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
    
    override fun onBind(intent: Intent?): android.os.IBinder? {
        // This service is not bound, return null
        return null
    }
    
    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        faceDetector.close()
        Log.d("AxiomSecurity", "Service destroyed")
    }
}

// WorkManager worker for periodic authentication
class ContinuousAuthWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    
    override suspend fun doWork(): Result {
        return try {
            val service = AxiomSecurityService()
            val isAuthorized = service.performContinuousAuth()
            
            if (isAuthorized) {
                Result.success()
            } else {
                Result.retry()
            }
        } catch (e: Exception) {
            Log.e("ContinuousAuthWorker", "Error in continuous auth", e)
            Result.failure()
        }
    }
}
