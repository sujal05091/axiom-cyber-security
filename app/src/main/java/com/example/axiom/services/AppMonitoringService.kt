package com.example.axiom.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.example.axiom.data.AppDatabase
import com.example.axiom.data.ThreatLog
import com.example.axiom.data.ThreatType
import com.example.axiom.data.SeverityLevel
import com.example.axiom.services.AxiomSecurityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AppMonitoringService : AccessibilityService() {
    
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: AppDatabase
    
    companion object {
        private const val TAG = "AppMonitoringService"
    }
    
    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "AppMonitoringService created")
        database = AppDatabase.getDatabase(this)
    }
    
    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "AppMonitoringService connected")
        
        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            notificationTimeout = 100
        }
        
        serviceInfo = info
    }
    
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.let { accessibilityEvent ->
            when (accessibilityEvent.eventType) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                    handleWindowStateChanged(accessibilityEvent)
                }
            }
        }
    }
    
    private fun handleWindowStateChanged(event: AccessibilityEvent) {
        val packageName = event.packageName?.toString()
        val className = event.className?.toString()
        
        Log.d(TAG, "Window state changed: $packageName/$className")
        
        if (packageName != null) {
            serviceScope.launch {
                checkSensitiveAppAccess(packageName)
            }
        }
    }
    
    private suspend fun checkSensitiveAppAccess(packageName: String) {
        try {
            // Check if this is a sensitive app
            database.sensitiveAppDao().getBlockedApps().collect { sensitiveApps ->
                val isSensitive = sensitiveApps.any { it.packageName == packageName && it.isBlocked }
                
                if (isSensitive) {
                    Log.w(TAG, "Sensitive app access detected: $packageName")
                    
                    // Check if user is authorized
                    if (!AxiomSecurityService.isAuthorized) {
                        Log.w(TAG, "Unauthorized access to sensitive app: $packageName")
                        triggerLockdown(packageName)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking sensitive app access", e)
        }
    }
    
    private suspend fun triggerLockdown(packageName: String) {
        try {
            Log.w(TAG, "Triggering lockdown for unauthorized access to: $packageName")
            
            // Set lockdown state
            AxiomSecurityService.isLockdownActive = true
            
            // Log the incident
            val threatLog = ThreatLog(
                threatType = ThreatType.LOCKDOWN_TRIGGERED,
                description = "Lockdown triggered - unauthorized access to sensitive app",
                severity = SeverityLevel.CRITICAL,
                details = "Blocked app: $packageName\nTime: ${System.currentTimeMillis()}"
            )
            database.threatLogDao().insert(threatLog)
            
            // Start emergency lock activity with voice authentication
            val intent = Intent(this, com.example.axiom.EmergencyLockActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or 
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_HISTORY
                putExtra("BLOCKED_APP", packageName)
                putExtra("unauthorized_access", true)
                // Get app name from package manager
                try {
                    val appInfo = packageManager.getApplicationInfo(packageName, 0)
                    val appName = packageManager.getApplicationLabel(appInfo).toString()
                    putExtra("app_name", appName)
                } catch (e: Exception) {
                    putExtra("app_name", "Sensitive App")
                }
            }
            startActivity(intent)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error triggering lockdown", e)
        }
    }
    
    override fun onInterrupt() {
        Log.d(TAG, "AppMonitoringService interrupted")
    }
    
    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        Log.d(TAG, "AppMonitoringService destroyed")
    }
}