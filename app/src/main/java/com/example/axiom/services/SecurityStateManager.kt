package com.example.axiom.services

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Singleton to manage global security state across the app
 * Tracks whether the current user is authorized or unauthorized
 */
object SecurityStateManager {
    
    private lateinit var prefs: SharedPreferences
    
    private val _isAuthorized = MutableStateFlow(true)
    val isAuthorized: StateFlow<Boolean> = _isAuthorized.asStateFlow()
    
    private val _consecutiveFailures = MutableStateFlow(0)
    val consecutiveFailures: StateFlow<Int> = _consecutiveFailures.asStateFlow()
    
    private val _lastAuthCheckTime = MutableStateFlow(0L)
    val lastAuthCheckTime: StateFlow<Long> = _lastAuthCheckTime.asStateFlow()
    
    private val _isLockdownMode = MutableStateFlow(false)
    val isLockdownMode: StateFlow<Boolean> = _isLockdownMode.asStateFlow()
    
    private const val PREFS_NAME = "axiom_security_state"
    private const val KEY_IS_AUTHORIZED = "is_authorized"
    private const val KEY_CONSECUTIVE_FAILURES = "consecutive_failures"
    private const val KEY_LAST_AUTH_CHECK = "last_auth_check"
    private const val KEY_IS_LOCKDOWN = "is_lockdown_mode"
    
    fun initialize(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        
        // Load saved state
        _isAuthorized.value = prefs.getBoolean(KEY_IS_AUTHORIZED, true)
        _consecutiveFailures.value = prefs.getInt(KEY_CONSECUTIVE_FAILURES, 0)
        _lastAuthCheckTime.value = prefs.getLong(KEY_LAST_AUTH_CHECK, 0L)
        _isLockdownMode.value = prefs.getBoolean(KEY_IS_LOCKDOWN, false)
    }
    
    /**
     * Mark user as authorized (face verification passed)
     */
    fun markAuthorized() {
        _isAuthorized.value = true
        _consecutiveFailures.value = 0
        _lastAuthCheckTime.value = System.currentTimeMillis()
        
        prefs.edit()
            .putBoolean(KEY_IS_AUTHORIZED, true)
            .putInt(KEY_CONSECUTIVE_FAILURES, 0)
            .putLong(KEY_LAST_AUTH_CHECK, System.currentTimeMillis())
            .apply()
        
        android.util.Log.i("SecurityState", "✅ User marked as AUTHORIZED")
    }
    
    /**
     * Mark user as unauthorized (face verification failed)
     */
    fun markUnauthorized(reason: String = "Face verification failed") {
        val failures = _consecutiveFailures.value + 1
        _consecutiveFailures.value = failures
        _isAuthorized.value = false
        _lastAuthCheckTime.value = System.currentTimeMillis()
        
        prefs.edit()
            .putBoolean(KEY_IS_AUTHORIZED, false)
            .putInt(KEY_CONSECUTIVE_FAILURES, failures)
            .putLong(KEY_LAST_AUTH_CHECK, System.currentTimeMillis())
            .apply()
        
        android.util.Log.e("SecurityState", "❌ User marked as UNAUTHORIZED: $reason (Failures: $failures)")
    }
    
    /**
     * Update last auth check timestamp
     */
    fun updateLastCheckTime() {
        _lastAuthCheckTime.value = System.currentTimeMillis()
        prefs.edit().putLong(KEY_LAST_AUTH_CHECK, System.currentTimeMillis()).apply()
    }
    
    /**
     * Enter lockdown mode
     */
    fun enterLockdownMode() {
        _isLockdownMode.value = true
        prefs.edit().putBoolean(KEY_IS_LOCKDOWN, true).apply()
        android.util.Log.e("SecurityState", "🔒 LOCKDOWN MODE ACTIVATED")
    }
    
    /**
     * Exit lockdown mode (via voice command)
     */
    fun exitLockdownMode() {
        _isLockdownMode.value = false
        prefs.edit().putBoolean(KEY_IS_LOCKDOWN, false).apply()
        android.util.Log.i("SecurityState", "🔓 LOCKDOWN MODE DEACTIVATED")
    }
    
    /**
     * Reset all security state (for testing or manual override)
     */
    fun resetState() {
        _isAuthorized.value = true
        _consecutiveFailures.value = 0
        _isLockdownMode.value = false
        _lastAuthCheckTime.value = System.currentTimeMillis()
        
        prefs.edit()
            .putBoolean(KEY_IS_AUTHORIZED, true)
            .putInt(KEY_CONSECUTIVE_FAILURES, 0)
            .putBoolean(KEY_IS_LOCKDOWN, false)
            .putLong(KEY_LAST_AUTH_CHECK, System.currentTimeMillis())
            .apply()
        
        android.util.Log.i("SecurityState", "🔄 Security state RESET")
    }
    
    /**
     * Check if enough time has passed since last auth check
     */
    fun shouldPerformAuthCheck(intervalMinutes: Int): Boolean {
        val lastCheck = _lastAuthCheckTime.value
        val intervalMillis = intervalMinutes * 60 * 1000L
        val timeSinceLastCheck = System.currentTimeMillis() - lastCheck
        
        return timeSinceLastCheck >= intervalMillis
    }
    
    /**
     * Get current authorization status
     */
    fun isCurrentlyAuthorized(): Boolean = _isAuthorized.value
    
    /**
     * Get current lockdown status
     */
    fun isCurrentlyInLockdown(): Boolean = _isLockdownMode.value
    
    /**
     * Get consecutive failure count
     */
    fun getFailureCount(): Int = _consecutiveFailures.value
}
