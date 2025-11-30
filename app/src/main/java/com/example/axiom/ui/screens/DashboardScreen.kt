package com.example.axiom.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.axiom.data.SeverityLevel
import com.example.axiom.data.ThreatLog
import com.example.axiom.data.ThreatType
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    threatLogs: List<ThreatLog>,
    unreadCount: Int,
    onScanLink: () -> Unit,
    onScanImage: () -> Unit,
    onSettings: () -> Unit,
    onReadAloud: () -> Unit,
    onMarkAsRead: (Long) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    Text(
                        "Axiom Security",
                        fontWeight = FontWeight.Bold
                    ) 
                },
                actions = {
                    if (unreadCount > 0) {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.error
                        ) {
                            Text("$unreadCount")
                        }
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onReadAloud,
                containerColor = MaterialTheme.colorScheme.secondary
            ) {
                Icon(Icons.Default.VolumeUp, "Read logs aloud")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            // Status Card
            StatusCard(
                activeThreats = threatLogs.count { !it.isRead },
                totalThreats = threatLogs.size
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ActionButton(
                    icon = Icons.Default.Link,
                    text = "Scan Link",
                    onClick = onScanLink,
                    modifier = Modifier.weight(1f)
                )
                ActionButton(
                    icon = Icons.Default.Image,
                    text = "Scan Image",
                    onClick = onScanImage,
                    modifier = Modifier.weight(1f)
                )
            }
            
            Spacer(modifier = Modifier.height(24.dp))
            
            // Threat Log List
            Text(
                "Recent Threats",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            if (threatLogs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "No threats detected",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(threatLogs) { log ->
                        ThreatLogItem(
                            log = log,
                            onMarkAsRead = { onMarkAsRead(log.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StatusCard(activeThreats: Int, totalThreats: Int) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (activeThreats > 0) 
                MaterialTheme.colorScheme.errorContainer
            else 
                MaterialTheme.colorScheme.primaryContainer
        ),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    if (activeThreats > 0) "⚠️ Active Threats" else "✅ System Secure",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "$activeThreats unresolved / $totalThreats total",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Icon(
                if (activeThreats > 0) Icons.Default.Warning else Icons.Default.Shield,
                contentDescription = null,
                modifier = Modifier.size(48.dp)
            )
        }
    }
}

@Composable
fun ActionButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun ThreatLogItem(
    log: ThreatLog,
    onMarkAsRead: () -> Unit
) {
    val dateFormat = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
    
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = when (log.severity) {
                SeverityLevel.CRITICAL -> MaterialTheme.colorScheme.errorContainer
                SeverityLevel.HIGH -> Color(0xFFFFE5E5)
                SeverityLevel.MEDIUM -> Color(0xFFFFF4E5)
                SeverityLevel.LOW -> MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        getThreatIcon(log.threatType),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = getSeverityColor(log.severity)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        log.threatType.name.replace('_', ' '),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    log.description,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    dateFormat.format(Date(log.timestamp)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            
            if (!log.isRead) {
                IconButton(onClick = onMarkAsRead) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Mark as read",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

fun getThreatIcon(type: ThreatType): ImageVector {
    return when (type) {
        ThreatType.PHISHING_LINK -> Icons.Default.Link
        ThreatType.SUSPICIOUS_IMAGE -> Icons.Default.Image
        ThreatType.FINANCIAL_FRAUD -> Icons.Default.Payment
        ThreatType.UNAUTHORIZED_ACCESS -> Icons.Default.Lock
        ThreatType.MALICIOUS_APP -> Icons.Default.Apps
        ThreatType.SUSPICIOUS_PERMISSION -> Icons.Default.Security
        ThreatType.LOCKDOWN_TRIGGERED -> Icons.Default.Warning
        ThreatType.VOICE_RECOVERY_SUCCESS -> Icons.Default.Mic
    }
}




fun getSeverityColor(severity: SeverityLevel): Color {
    return when (severity) {
        SeverityLevel.CRITICAL -> Color(0xFFD32F2F)
        SeverityLevel.HIGH -> Color(0xFFF57C00)
        SeverityLevel.MEDIUM -> Color(0xFFFBC02D)
        SeverityLevel.LOW -> Color(0xFF388E3C)
    }
}
