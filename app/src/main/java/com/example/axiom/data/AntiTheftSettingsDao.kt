package com.example.axiom.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AntiTheftSettingsDao {
    @Query("SELECT * FROM anti_theft_settings WHERE id = 1")
    fun getSettings(): Flow<AntiTheftSettings?>
    
    @Query("SELECT * FROM anti_theft_settings WHERE id = 1")
    suspend fun getSettingsSync(): AntiTheftSettings?
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSettings(settings: AntiTheftSettings)
    
    @Update
    suspend fun updateSettings(settings: AntiTheftSettings)
    
    @Query("UPDATE anti_theft_settings SET trustedPhoneNumber = :phoneNumber WHERE id = 1")
    suspend fun updateTrustedNumber(phoneNumber: String)
    
    @Query("UPDATE anti_theft_settings SET secretCodeWord = :codeWord WHERE id = 1")
    suspend fun updateSecretCodeWord(codeWord: String)
    
    @Query("UPDATE anti_theft_settings SET isBackgroundAuthEnabled = :enabled WHERE id = 1")
    suspend fun updateBackgroundAuthStatus(enabled: Boolean)
}
