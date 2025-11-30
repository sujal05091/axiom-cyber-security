package com.example.axiom.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sensitive_apps")
data class SensitiveApp(
    @PrimaryKey
    val packageName: String,
    val appName: String,
    val isBlocked: Boolean = true,
    val addedTimestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "voice_commands")
data class VoiceCommand(
    @PrimaryKey
    val id: Long = 0,
    val command: String,
    val isActive: Boolean = true,
    val createdTimestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "security_settings")
data class SecuritySettings(
    @PrimaryKey
    val id: Long = 0,
    val isContinuousAuthEnabled: Boolean = true,
    val authIntervalMinutes: Int = 3,
    val isLockdownEnabled: Boolean = true,
    val trustedPhoneNumber: String = "",
    val voiceCommand: String = "",
    val isVoiceRecoveryEnabled: Boolean = true,
    val lastUpdated: Long = System.currentTimeMillis()
)