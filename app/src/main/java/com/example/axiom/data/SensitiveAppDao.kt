package com.example.axiom.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SensitiveAppDao {
    @Query("SELECT * FROM sensitive_apps ORDER BY appName ASC")
    fun getAllSensitiveApps(): Flow<List<SensitiveApp>>
    
    @Query("SELECT * FROM sensitive_apps WHERE isBlocked = 1")
    fun getBlockedApps(): Flow<List<SensitiveApp>>
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSensitiveApp(app: SensitiveApp)
    
    @Delete
    suspend fun deleteSensitiveApp(app: SensitiveApp)
    
    @Query("DELETE FROM sensitive_apps WHERE packageName = :packageName")
    suspend fun deleteByPackageName(packageName: String)
    
    @Query("UPDATE sensitive_apps SET isBlocked = :isBlocked WHERE packageName = :packageName")
    suspend fun updateBlockStatus(packageName: String, isBlocked: Boolean)
}

@Dao
interface VoiceCommandDao {
    @Query("SELECT * FROM voice_commands WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveCommand(): VoiceCommand?
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCommand(command: VoiceCommand)
    
    @Query("UPDATE voice_commands SET isActive = 0 WHERE id != :activeId")
    suspend fun deactivateOtherCommands(activeId: Long)
    
    @Query("DELETE FROM voice_commands")
    suspend fun deleteAllCommands()
}

@Dao
interface SecuritySettingsDao {
    @Query("SELECT * FROM security_settings LIMIT 1")
    suspend fun getSettings(): SecuritySettings?
    
    @Query("SELECT * FROM security_settings LIMIT 1")
    fun getSettingsFlow(): Flow<SecuritySettings?>
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSettings(settings: SecuritySettings)
    
    @Query("UPDATE security_settings SET trustedPhoneNumber = :phoneNumber, lastUpdated = :timestamp")
    suspend fun updateTrustedPhone(phoneNumber: String, timestamp: Long = System.currentTimeMillis())
    
    @Query("UPDATE security_settings SET voiceCommand = :command, lastUpdated = :timestamp")
    suspend fun updateVoiceCommand(command: String, timestamp: Long = System.currentTimeMillis())
    
    @Query("UPDATE security_settings SET isContinuousAuthEnabled = :enabled, lastUpdated = :timestamp")
    suspend fun updateContinuousAuth(enabled: Boolean, timestamp: Long = System.currentTimeMillis())
}