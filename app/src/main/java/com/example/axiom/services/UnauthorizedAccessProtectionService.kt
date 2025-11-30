package com.example.axiom.services

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.biometric.BiometricManager
import com.example.axiom.EmergencyLockActivity
import com.example.axiom.data.SeverityLevel
import com.example.axiom.data.ThreatLog
import com.example.axiom.data.ThreatType

/**
 * Monitors app usage and locks device when unauthorized person tries to access sensitive apps
 */
class UnauthorizedAccessProtectionService : Service() {
    
    private lateinit var usageStatsManager: UsageStatsManager
    private val handler = Handler(Looper.getMainLooper())
    private var isMonitoring = false
    private var lastCheckedTime = System.currentTimeMillis()
    private var isDeviceLocked = false
    private var failedAuthAttempts = 0
    
    // Sensitive apps to monitor (Google Pay, banking, etc.)
    private val protectedApps = mutableSetOf(
        "com.google.android.apps.nbu.paisa.user",  // Google Pay
        "com.phonepe.app",                          // PhonePe
        "net.one97.paytm",                          // Paytm
        "in.org.npci.upiapp",                       // BHIM UPI
        "com.axis.mobile",                          // Axis Mobile
        "com.icicibank.mobile",                     // ICICI Mobile
        "com.sbi.upi",                              // SBI
        "com.application.hdfc",                     // HDFC
        "com.android.settings",                     // Settings app
        "com.google.android.gm",                    // Gmail
        "com.whatsapp",                             // WhatsApp
        "com.facebook.katana",                      // Facebook
        "com.instagram.android"                     // Instagram
    )
    
    companion object {
        private const val CHECK_INTERVAL = 1000L  // Check every second
        private const val MAX_FAILED_ATTEMPTS = 3
        var isServiceRunning = false
    }
    
    override fun onCreate() {
        super.onCreate()
        usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        android.util.Log.d("UnauthorizedAccess", "Service created")
        
        // Load user's protected apps from preferences
        loadProtectedApps()
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        android.util.Log.d("UnauthorizedAccess", "Service started")
        
        when (intent?.action) {
            "UNLOCK_DEVICE" -> {
                unlockDevice()
                return START_STICKY
            }
            "LOCK_FAILED" -> {
                handleFailedUnlock()
                return START_STICKY
            }
        }
        
        if (!isMonitoring) {
            startMonitoring()
        }
        
        isServiceRunning = true
        return START_STICKY
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    override fun onDestroy() {
        super.onDestroy()
        isMonitoring = false
        isServiceRunning = false
        handler.removeCallbacks(monitorRunnable)
        android.util.Log.d("UnauthorizedAccess", "Service destroyed")
    }
    
    private fun loadProtectedApps() {
        val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
        val customApps = prefs.getStringSet("protected_apps", emptySet()) ?: emptySet()
        protectedApps.addAll(customApps)
        android.util.Log.d("UnauthorizedAccess", "Protected apps loaded: ${protectedApps.size}")
    }
    
    private fun startMonitoring() {
        isMonitoring = true
        handler.post(monitorRunnable)
        android.util.Log.d("UnauthorizedAccess", "Started monitoring app usage")
    }
    
    private val monitorRunnable = object : Runnable {
        override fun run() {
            if (isMonitoring && !isDeviceLocked) {
                checkForUnauthorizedAccess()
                handler.postDelayed(this, CHECK_INTERVAL)
            }
        }
    }
    
    private fun checkForUnauthorizedAccess() {
        try {
            val currentTime = System.currentTimeMillis()
            val events = usageStatsManager.queryEvents(lastCheckedTime, currentTime)
            
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                
                // Check if a protected app was launched
                if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    if (protectedApps.contains(event.packageName)) {
                        android.util.Log.w("UnauthorizedAccess", 
                            "Sensitive app detected: ${event.packageName}")
                        
                        // Check if user is authorized
                        if (!isUserAuthorized()) {
                            // Launch quick auth screen for verification
                            showQuickAuth(event.packageName)
                        }
                    }
                }
            }
            
            lastCheckedTime = currentTime
            
        } catch (e: Exception) {
            android.util.Log.e("UnauthorizedAccess", "Error monitoring apps", e)
        }
    }
    
    private fun isUserAuthorized(): Boolean {
        // Check if authentication was recently successful
        val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
        val lastAuthTime = prefs.getLong("last_auth_time", 0)
        val currentTime = System.currentTimeMillis()
        
        // Authorization valid for 5 minutes (user already verified via biometric/face)
        val authValidDuration = 5 * 60 * 1000L
        val isRecentlyAuthorized = (currentTime - lastAuthTime) < authValidDuration
        
        if (isRecentlyAuthorized) {
            android.util.Log.d("UnauthorizedAccess", "✅ User authorized (verified ${(currentTime - lastAuthTime) / 1000}s ago)")
            return true
        }
        
        android.util.Log.w("UnauthorizedAccess", "❌ No recent authorization - verification required")
        return false
    }
    
    private fun showQuickAuth(appPackage: String) {
        // Show quick authentication screen (biometric + face recognition)
        val packageManager = packageManager
        val appName = try {
            val appInfo = packageManager.getApplicationInfo(appPackage, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            appPackage
        }
        
        android.util.Log.i("UnauthorizedAccess", "🔐 Launching quick auth for: $appName")
        
        val authIntent = Intent(this, com.example.axiom.QuickAuthActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra("app_name", appName)
            putExtra("app_package", appPackage)
        }
        startActivity(authIntent)
    }
    
    private fun lockDeviceImmediately(appPackage: String) {
        if (isDeviceLocked) return
        
        isDeviceLocked = true
        android.util.Log.e("UnauthorizedAccess", "🚨 LOCKING DEVICE - Unauthorized access to: $appPackage")
        
        // Get app name
        val packageManager = packageManager
        val appName = try {
            val appInfo = packageManager.getApplicationInfo(appPackage, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            appPackage
        }
        
        // Log threat
        logThreatEvent(appName, appPackage)
        
        // Launch emergency lock screen
        val lockIntent = Intent(this, EmergencyLockActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or 
                    Intent.FLAG_ACTIVITY_CLEAR_TASK or
                    Intent.FLAG_ACTIVITY_NO_HISTORY
            putExtra("app_name", appName)
            putExtra("app_package", appPackage)
            putExtra("locked_time", System.currentTimeMillis())
        }
        startActivity(lockIntent)
        
        // Send alert notification
        sendSecurityAlert(appName)
    }
    
    private fun unlockDevice() {
        isDeviceLocked = false
        failedAuthAttempts = 0
        
        // Update last auth time
        val prefs = getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
        prefs.edit().putLong("last_auth_time", System.currentTimeMillis()).apply()
        
        android.util.Log.i("UnauthorizedAccess", "✅ Device unlocked successfully")
    }
    
    private fun handleFailedUnlock() {
        failedAuthAttempts++
        android.util.Log.w("UnauthorizedAccess", "Failed unlock attempt #$failedAuthAttempts")
        
        if (failedAuthAttempts >= MAX_FAILED_ATTEMPTS) {
            // Take intruder photo
            val intruderIntent = Intent(this, IntruderDetectionService::class.java)
            intruderIntent.action = "TAKE_INTRUDER_PHOTO"
            startService(intruderIntent)
            
            // Send emergency alert
            sendEmergencyAlert()
        }
    }
    
    private fun logThreatEvent(appName: String, appPackage: String) {
        // Log to database (would need Room DB integration)
        android.util.Log.e("ThreatLog", """
            🚨 UNAUTHORIZED ACCESS ATTEMPT
            App: $appName
            Package: $appPackage
            Time: ${System.currentTimeMillis()}
            Failed Attempts: $failedAuthAttempts
        """.trimIndent())
    }
    
    private fun sendSecurityAlert(appName: String) {
        // Send notification (would integrate with EmergencyAlertService)
        val alertIntent = Intent(this, EmergencyAlertService::class.java)
        alertIntent.action = "UNAUTHORIZED_ACCESS"
        alertIntent.putExtra("app_name", appName)
        startService(alertIntent)
    }
    
    private fun sendEmergencyAlert() {
        val alertIntent = Intent(this, EmergencyAlertService::class.java)
        alertIntent.action = "INTRUDER_DETECTED"
        alertIntent.putExtra("attempts", failedAuthAttempts)
        startService(alertIntent)
    }
}
