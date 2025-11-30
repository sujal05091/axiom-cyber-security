package com.example.axiom.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.Date

@Entity(tableName = "threat_logs")
data class ThreatLog(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val threatType: ThreatType,
    val description: String,
    val severity: SeverityLevel,
    val details: String = "",
    val isRead: Boolean = false
)

enum class ThreatType {
    PHISHING_LINK,
    SUSPICIOUS_IMAGE,
    FINANCIAL_FRAUD,
    UNAUTHORIZED_ACCESS,
    MALICIOUS_APP,
    SUSPICIOUS_PERMISSION,
    LOCKDOWN_TRIGGERED,
    VOICE_RECOVERY_SUCCESS
}

enum class SeverityLevel {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}
