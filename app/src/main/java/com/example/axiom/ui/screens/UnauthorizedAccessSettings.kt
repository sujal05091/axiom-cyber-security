package com.example.axiom.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.axiom.services.UnauthorizedAccessProtectionService

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnauthorizedAccessSettings(
    onNavigateToFaceEnrollment: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
    
    var isProtectionEnabled by remember {
        mutableStateOf(prefs.getBoolean("unauthorized_protection_enabled", false))
    }
    
    var isSilentMonitorEnabled by remember {
        mutableStateOf(prefs.getBoolean("silent_monitor_enabled", true))
    }
    
    var currentCodeword by remember {
        mutableStateOf(prefs.getString("voice_codeword", "axiom unlock") ?: "axiom unlock")
    }
    
    var showCodewordDialog by remember { mutableStateOf(false) }
    var showAppSelector by remember { mutableStateOf(false) }
    
    val protectedApps = remember {
        mutableStateListOf<ProtectedApp>().apply {
            addAll(getDefaultProtectedApps())
        }
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Unauthorized Access Protection") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Silent Monitor (First Line of Defense)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSilentMonitorEnabled) 
                            Color(0xFF1B5E20) // Dark green
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "🤫 Silent Alert Mode",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSilentMonitorEnabled) Color.White else Color.Unspecified
                            )
                            Text(
                                text = if (isSilentMonitorEnabled) 
                                    "Silently sends WhatsApp alert with 4-5 photos when unauthorized person picks up phone" 
                                else "Enable silent monitoring and alerts",
                                fontSize = 12.sp,
                                color = if (isSilentMonitorEnabled) 
                                    Color.White.copy(alpha = 0.8f) 
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            )
                        }
                        
                        Switch(
                            checked = isSilentMonitorEnabled,
                            onCheckedChange = { enabled ->
                                isSilentMonitorEnabled = enabled
                                prefs.edit()
                                    .putBoolean("silent_monitor_enabled", enabled)
                                    .apply()
                                
                                if (enabled) {
                                    startSilentMonitorService(context)
                                } else {
                                    stopSilentMonitorService(context)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = Color(0xFF4CAF50)
                            )
                        )
                    }
                }
            }
            
            // Lock Screen Protection (Second Line of Defense)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isProtectionEnabled) 
                            MaterialTheme.colorScheme.primaryContainer 
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "🔒 Voice Lock Protection",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isProtectionEnabled) 
                                    "Device locks when protected apps opened - only voice codeword unlocks" 
                                else "Enable voice codeword lock",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            )
                        }
                        
                        Switch(
                            checked = isProtectionEnabled,
                            onCheckedChange = { enabled ->
                                isProtectionEnabled = enabled
                                prefs.edit()
                                    .putBoolean("unauthorized_protection_enabled", enabled)
                                    .apply()
                                
                                if (enabled) {
                                    startProtectionService(context)
                                } else {
                                    stopProtectionService(context)
                                }
                            }
                        )
                    }
                }
            }
            
            // Face Enrollment Section
            item {
                Text(
                    text = "👤 Face Recognition",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToFaceEnrollment() },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enroll Your Face",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val facePrefs = context.getSharedPreferences("axiom_face_data", Context.MODE_PRIVATE)
                            val isFaceEnrolled = facePrefs.getBoolean("face_enrolled", false)
                            
                            Text(
                                text = if (isFaceEnrolled)
                                    "✅ Face enrolled - Tap to re-enroll"
                                else
                                    "Tap to enroll your face for authentication",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.7f)
                            )
                        }
                        
                        Icon(
                            imageVector = Icons.Filled.Face,
                            contentDescription = "Face Enrollment",
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
            
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Info",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Why enroll your face?",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "Face recognition provides backup authentication if biometric fails. Takes 5 photos from different angles.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
            
            // Voice Codeword Section
            item {
                Text(
                    text = "🎤 Voice Codeword",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCodewordDialog = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Current Codeword",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "\"$currentCodeword\"",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Edit"
                        )
                    }
                }
            }
            
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Info",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "How it works",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "When an unauthorized person tries to open a protected app, device will lock. Only your voice codeword can unlock it.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
            
            // Protected Apps Section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🛡️ Protected Apps (${protectedApps.size})",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    
                    TextButton(onClick = { showAppSelector = true }) {
                        Text("+ Add App")
                    }
                }
            }
            
            items(protectedApps) { app ->
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = app.icon,
                                fontSize = 24.sp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = app.name,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = app.category,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                        
                        Switch(
                            checked = app.isProtected,
                            onCheckedChange = { enabled ->
                                val index = protectedApps.indexOf(app)
                                protectedApps[index] = app.copy(isProtected = enabled)
                                saveProtectedApps(context, protectedApps)
                            }
                        )
                    }
                }
            }
            
            // Test Lock Screen Button
            item {
                OutlinedButton(
                    onClick = { testLockScreen(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Test"
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Test Lock Screen")
                }
            }
            
            // Demo App Blocking Button
            item {
                Button(
                    onClick = { testAppBlocking(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Red.copy(alpha = 0.8f)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Block,
                        contentDescription = "Demo Block"
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Demo App Blocking")
                }
            }
        }
    }
    
    // Codeword Dialog
    if (showCodewordDialog) {
        CodewordDialog(
            currentCodeword = currentCodeword,
            onDismiss = { showCodewordDialog = false },
            onSave = { newCodeword ->
                currentCodeword = newCodeword
                prefs.edit().putString("voice_codeword", newCodeword).apply()
                showCodewordDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodewordDialog(
    currentCodeword: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var newCodeword by remember { mutableStateOf(currentCodeword) }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set Voice Codeword") },
        text = {
            Column {
                Text(
                    text = "Choose a unique phrase that you can easily remember and speak clearly.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                TextField(
                    value = newCodeword,
                    onValueChange = { newCodeword = it },
                    label = { Text("Codeword") },
                    placeholder = { Text("e.g., 'open sesame'") },
                    modifier = Modifier.fillMaxWidth()
                )
                
                Spacer(modifier = Modifier.height(12.dp))
                
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    )
                ) {
                    Text(
                        text = "💡 Tip: Use 2-4 words for best recognition",
                        fontSize = 11.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(newCodeword) },
                enabled = newCodeword.isNotBlank() && newCodeword.length >= 3
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

data class ProtectedApp(
    val name: String,
    val packageName: String,
    val icon: String,
    val category: String,
    val isProtected: Boolean = true
)

fun getDefaultProtectedApps(): List<ProtectedApp> {
    return listOf(
        ProtectedApp("Google Pay", "com.google.android.apps.nbu.paisa.user", "💳", "Payment"),
        ProtectedApp("PhonePe", "com.phonepe.app", "💰", "Payment"),
        ProtectedApp("Paytm", "net.one97.paytm", "💵", "Payment"),
        ProtectedApp("BHIM UPI", "in.org.npci.upiapp", "💸", "Payment"),
        ProtectedApp("WhatsApp", "com.whatsapp", "💬", "Messaging"),
        ProtectedApp("Gmail", "com.google.android.gm", "📧", "Email"),
        ProtectedApp("Settings", "com.android.settings", "⚙️", "System"),
        ProtectedApp("Instagram", "com.instagram.android", "📸", "Social"),
        ProtectedApp("Facebook", "com.facebook.katana", "👥", "Social"),
    )
}

fun saveProtectedApps(context: Context, apps: List<ProtectedApp>) {
    val prefs = context.getSharedPreferences("axiom_security", Context.MODE_PRIVATE)
    val enabledPackages = apps.filter { it.isProtected }.map { it.packageName }.toSet()
    prefs.edit().putStringSet("protected_apps", enabledPackages).apply()
}

fun startProtectionService(context: Context) {
    val intent = Intent(context, UnauthorizedAccessProtectionService::class.java)
    context.startService(intent)
}

fun stopProtectionService(context: Context) {
    val intent = Intent(context, UnauthorizedAccessProtectionService::class.java)
    context.stopService(intent)
}

fun startSilentMonitorService(context: Context) {
    val intent = Intent(context, com.example.axiom.services.SilentIntruderMonitorService::class.java)
    context.startService(intent)
}

fun stopSilentMonitorService(context: Context) {
    val intent = Intent(context, com.example.axiom.services.SilentIntruderMonitorService::class.java)
    context.stopService(intent)
}

fun testLockScreen(context: Context) {
    val intent = Intent(context, com.example.axiom.EmergencyLockActivity::class.java)
    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
    intent.putExtra("app_name", "Google Pay (Test)")
    intent.putExtra("app_package", "com.google.android.apps.nbu.paisa.user")
    intent.putExtra("locked_time", System.currentTimeMillis())
    context.startActivity(intent)
}

fun testAppBlocking(context: Context) {
    try {
        // Simulate unauthorized access detection
        val activityManager = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val packageManager = context.packageManager
        
        // Block common sensitive apps
        val sensitiveApps = listOf(
            "com.google.android.apps.walletnfcrel", // Google Pay
            "com.whatsapp", // WhatsApp
            "com.phonepe.app", // PhonePe
            "net.one97.paytm", // Paytm
            "com.instagram.android" // Instagram
        )
        
        var blockedCount = 0
        
        sensitiveApps.forEach { packageName ->
            try {
                // Check if app is installed
                packageManager.getPackageInfo(packageName, 0)
                
                // Kill background processes
                activityManager.killBackgroundProcesses(packageName)
                blockedCount++
                
                android.util.Log.d("AppBlockingDemo", "Blocked app: $packageName")
                
            } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                // App not installed, skip
                android.util.Log.d("AppBlockingDemo", "App not found: $packageName")
            } catch (e: Exception) {
                android.util.Log.e("AppBlockingDemo", "Failed to block app: $packageName", e)
            }
        }
        
        // Show result toast
        android.widget.Toast.makeText(
            context, 
            "✅ Blocked $blockedCount sensitive apps\nTry opening Google Pay or WhatsApp", 
            android.widget.Toast.LENGTH_LONG
        ).show()
        
        // Also start the monitoring service for continuous blocking
        val monitorIntent = android.content.Intent(context, com.example.axiom.services.AppMonitoringService::class.java)
        context.startService(monitorIntent)
        
    } catch (e: Exception) {
        android.util.Log.e("AppBlockingDemo", "Error in app blocking demo", e)
        android.widget.Toast.makeText(context, "❌ Failed to block apps", android.widget.Toast.LENGTH_SHORT).show()
    }
}
