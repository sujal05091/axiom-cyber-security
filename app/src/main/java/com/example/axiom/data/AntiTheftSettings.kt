package com.example.axiom.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Entity for storing anti-theft configuration
 */
@Entity(tableName = "anti_theft_settings")
data class AntiTheftSettings(
    @PrimaryKey
    val id: Int = 1, // Single row for settings
    val trustedPhoneNumber: String = "",
    val secretCodeWord: String = "",
    val isBackgroundAuthEnabled: Boolean = false,
    val authCheckIntervalMinutes: Int = 3,
    val isLockdownModeEnabled: Boolean = true,
    val isSmsAlertEnabled: Boolean = true,
    val isVoiceRecoveryEnabled: Boolean = true,
    val lastUpdated: Long = System.currentTimeMillis()
)
