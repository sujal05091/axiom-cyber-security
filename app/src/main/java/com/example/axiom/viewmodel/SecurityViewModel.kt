package com.example.axiom.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.axiom.data.AppDatabase
import com.example.axiom.data.ThreatLog
import com.example.axiom.data.SensitiveApp
import com.example.axiom.data.SecuritySettings
import com.example.axiom.services.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SecurityViewModel(application: Application) : AndroidViewModel(application) {
    
    private val database = AppDatabase.getDatabase(application)
    private val threatLogDao = database.threatLogDao()
    
    val voiceAlertService = VoiceAlertService(application)
    val phishingDetectionService = PhishingDetectionService(application)
    val imageAnalysisService = ImageAnalysisService(application)
    val emergencyAlertService = EmergencyAlertService(application)
    val biometricAuthService = BiometricAuthService(application)
    
    private val _threatLogs = MutableStateFlow<List<ThreatLog>>(emptyList())
    val threatLogs: StateFlow<List<ThreatLog>> = _threatLogs.asStateFlow()
    
    private val _unreadCount = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unreadCount.asStateFlow()
    
    private val _isAuthenticated = MutableStateFlow(false)
    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()
    
    private val _trustedContact = MutableStateFlow("")
    val trustedContact: StateFlow<String> = _trustedContact.asStateFlow()
    
    // New flows for advanced security features
    private val _sensitiveApps = MutableStateFlow<List<SensitiveApp>>(emptyList())
    val sensitiveApps: StateFlow<List<SensitiveApp>> = _sensitiveApps.asStateFlow()
    
    private val _securitySettings = MutableStateFlow<SecuritySettings?>(null)
    val securitySettings: StateFlow<SecuritySettings?> = _securitySettings.asStateFlow()
    
    init {
        loadThreatLogs()
        loadUnreadCount()
        loadSettings()
        loadSensitiveApps()
        loadSecuritySettings()
        initializeSecuritySettings()
    }
    
    private fun loadThreatLogs() {
        viewModelScope.launch {
            threatLogDao.getAllLogs().collect { logs ->
                _threatLogs.value = logs
            }
        }
    }
    
    private fun loadUnreadCount() {
        viewModelScope.launch {
            threatLogDao.getUnreadCount().collect { count ->
                _unreadCount.value = count
            }
        }
    }
    
    private fun loadSettings() {
        viewModelScope.launch {
            val prefs = getApplication<Application>().getSharedPreferences(
                "axiom_prefs",
                android.content.Context.MODE_PRIVATE
            )
            _trustedContact.value = prefs.getString("trusted_contact", "") ?: ""
        }
    }
    
    private fun loadSensitiveApps() {
        viewModelScope.launch {
            database.sensitiveAppDao().getAllSensitiveApps().collect { apps ->
                _sensitiveApps.value = apps
            }
        }
    }
    
    private fun loadSecuritySettings() {
        viewModelScope.launch {
            database.securitySettingsDao().getSettingsFlow().collect { settings ->
                _securitySettings.value = settings
            }
        }
    }
    
    fun saveTrustedContact(phoneNumber: String) {
        viewModelScope.launch {
            val prefs = getApplication<Application>().getSharedPreferences(
                "axiom_prefs",
                android.content.Context.MODE_PRIVATE
            )
            prefs.edit().putString("trusted_contact", phoneNumber).apply()
            _trustedContact.value = phoneNumber
        }
    }
    
    fun addThreatLog(log: ThreatLog) {
        viewModelScope.launch {
            threatLogDao.insert(log)
            
            // Trigger voice alert
            val message = when (log.severity) {
                com.example.axiom.data.SeverityLevel.CRITICAL -> 
                    "Critical threat detected! ${log.description}"
                com.example.axiom.data.SeverityLevel.HIGH -> 
                    "High priority threat detected. ${log.description}"
                else -> 
                    "Security alert: ${log.description}"
            }
            voiceAlertService.speakUrgent(message)
        }
    }
    
    fun markAsRead(logId: Long) {
        viewModelScope.launch {
            threatLogDao.markAsRead(logId)
        }
    }
    
    fun clearAllLogs() {
        viewModelScope.launch {
            threatLogDao.deleteAll()
        }
    }
    
    fun setAuthenticated(authenticated: Boolean) {
        _isAuthenticated.value = authenticated
    }
    
    fun readLogsAloud() {
        val logs = _threatLogs.value
        if (logs.isEmpty()) {
            voiceAlertService.speak("No threat logs to read")
            return
        }
        
        val message = buildString {
            append("You have ${logs.size} threat logs. ")
            logs.take(5).forEach { log ->
                append("${log.threatType.name.replace('_', ' ')}: ${log.description}. ")
            }
            if (logs.size > 5) {
                append("And ${logs.size - 5} more logs.")
            }
        }
        
        voiceAlertService.speak(message)
    }
    
    // Advanced Security Methods
    private fun initializeSecuritySettings() {
        viewModelScope.launch {
            val settings = database.securitySettingsDao().getSettings()
            if (settings == null) {
                // Create default settings
                val defaultSettings = SecuritySettings(
                    isContinuousAuthEnabled = true,
                    authIntervalMinutes = 3,
                    isLockdownEnabled = true,
                    trustedPhoneNumber = "",
                    voiceCommand = "unlock axiom",
                    isVoiceRecoveryEnabled = true
                )
                database.securitySettingsDao().insertSettings(defaultSettings)
            }
        }
    }
    
    fun addSensitiveApp(packageName: String, appName: String) {
        viewModelScope.launch {
            val sensitiveApp = SensitiveApp(
                packageName = packageName,
                appName = appName,
                isBlocked = true
            )
            database.sensitiveAppDao().insertSensitiveApp(sensitiveApp)
        }
    }
    
    fun removeSensitiveApp(packageName: String) {
        viewModelScope.launch {
            database.sensitiveAppDao().deleteByPackageName(packageName)
        }
    }
    
    fun toggleAppBlocking(packageName: String, isBlocked: Boolean) {
        viewModelScope.launch {
            database.sensitiveAppDao().updateBlockStatus(packageName, isBlocked)
        }
    }
    
    fun updateTrustedPhone(phoneNumber: String) {
        viewModelScope.launch {
            database.securitySettingsDao().updateTrustedPhone(phoneNumber)
        }
    }
    
    fun updateVoiceCommand(command: String) {
        viewModelScope.launch {
            database.securitySettingsDao().updateVoiceCommand(command)
            // Also update voice command table
            val voiceCommand = com.example.axiom.data.VoiceCommand(
                command = command,
                isActive = true
            )
            database.voiceCommandDao().insertCommand(voiceCommand)
            database.voiceCommandDao().deactivateOtherCommands(voiceCommand.id)
        }
    }
    
    fun toggleContinuousAuth(enabled: Boolean) {
        viewModelScope.launch {
            database.securitySettingsDao().updateContinuousAuth(enabled)
        }
    }
    
    fun startAxiomSecurityService() {
        viewModelScope.launch {
            val intent = android.content.Intent(getApplication(), com.example.axiom.services.AxiomSecurityService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                getApplication<Application>().startForegroundService(intent)
            } else {
                getApplication<Application>().startService(intent)
            }
        }
    }
    
    fun stopAxiomSecurityService() {
        viewModelScope.launch {
            val intent = android.content.Intent(getApplication(), com.example.axiom.services.AxiomSecurityService::class.java)
            getApplication<Application>().stopService(intent)
        }
    }
    
    override fun onCleared() {
        super.onCleared()
        voiceAlertService.shutdown()
    }
}
