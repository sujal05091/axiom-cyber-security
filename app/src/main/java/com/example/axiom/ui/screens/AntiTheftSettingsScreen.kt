package com.example.axiom.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.axiom.data.AntiTheftSettings
import com.example.axiom.data.AppDatabase
import com.example.axiom.data.SensitiveApp
import com.example.axiom.services.AlertManager
import com.example.axiom.services.AxiomSecurityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AntiTheftSettingsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.getDatabase(context) }
    
    var settings by remember { mutableStateOf<AntiTheftSettings?>(null) }
    var trustedNumber by remember { mutableStateOf("") }
    var secretCodeWord by remember { mutableStateOf("") }
    var showCodeWord by remember { mutableStateOf(false) }
    var isBackgroundAuthEnabled by remember { mutableStateOf(false) }
    var authIntervalMinutes by remember { mutableStateOf(3) }
    var isSmsAlertEnabled by remember { mutableStateOf(true) }
    var isVoiceRecoveryEnabled by remember { mutableStateOf(true) }
    
    var showSensitiveAppsDialog by remember { mutableStateOf(false) }
    var showTestAlertDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }
    
    // Load settings
    LaunchedEffect(Unit) {
        db.antiTheftSettingsDao().getSettings().collect { loadedSettings ->
            settings = loadedSettings
            trustedNumber = loadedSettings?.trustedPhoneNumber ?: ""
            secretCodeWord = loadedSettings?.secretCodeWord ?: ""
            isBackgroundAuthEnabled = loadedSettings?.isBackgroundAuthEnabled ?: false
            authIntervalMinutes = loadedSettings?.authCheckIntervalMinutes ?: 3
            isSmsAlertEnabled = loadedSettings?.isSmsAlertEnabled ?: true
            isVoiceRecoveryEnabled = loadedSettings?.isVoiceRecoveryEnabled ?: true
        }
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Anti-Theft Protection") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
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
                            Icons.Filled.Security,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column {
                            Text(
                                "Proactive Security System",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Text(
                                "Continuous authentication and lockdown protection",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }
            
            // Background Authentication Section
            item {
                Text(
                    "Background Authentication",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            
            item {
                Card {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable Continuous Monitoring", fontWeight = FontWeight.Medium)
                                Text(
                                    "Verify your identity in the background",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                            Switch(
                                checked = isBackgroundAuthEnabled,
                                onCheckedChange = {
                                    isBackgroundAuthEnabled = it
                                    scope.launch {
                                        saveSettings(
                                            context, db, trustedNumber, secretCodeWord,
                                            it, authIntervalMinutes, isSmsAlertEnabled,
                                            isVoiceRecoveryEnabled
                                        )
                                        
                                        // Start/stop service
                                        if (it) {
                                            startSecurityService(context)
                                        } else {
                                            stopSecurityService(context)
                                        }
                                    }
                                }
                            )
                        }
                        
                        if (isBackgroundAuthEnabled) {
                            Spacer(modifier = Modifier.height(16.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(16.dp))
                            
                            Text("Check Interval: $authIntervalMinutes minutes", fontSize = 14.sp)
                            Slider(
                                value = authIntervalMinutes.toFloat(),
                                onValueChange = { authIntervalMinutes = it.toInt() },
                                onValueChangeFinished = {
                                    scope.launch {
                                        saveSettings(
                                            context, db, trustedNumber, secretCodeWord,
                                            isBackgroundAuthEnabled, authIntervalMinutes,
                                            isSmsAlertEnabled, isVoiceRecoveryEnabled
                                        )
                                    }
                                },
                                valueRange = 1f..10f,
                                steps = 8
                            )
                            Text(
                                "More frequent checks provide better security but use more battery",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
            
            // Trusted Contact Section
            item {
                Text(
                    "Emergency Alert Configuration",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            
            item {
                Card {
                    Column(modifier = Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = trustedNumber,
                            onValueChange = { trustedNumber = it },
                            label = { Text("Trusted Phone Number") },
                            placeholder = { Text("+1234567890") },
                            leadingIcon = { Icon(Icons.Filled.Phone, null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth()
                        )
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Send SMS Alerts", fontSize = 14.sp)
                            Switch(
                                checked = isSmsAlertEnabled,
                                onCheckedChange = { isSmsAlertEnabled = it }
                            )
                        }
                        
                        if (trustedNumber.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { showTestAlertDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Send, null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Send Test Alert")
                            }
                        }
                    }
                }
            }
            
            // Voice Recovery Section
            item {
                Text(
                    "Voice Recovery",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            
            item {
                Card {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable Voice Unlock", fontWeight = FontWeight.Medium)
                                Text(
                                    "Unlock lockdown mode with a secret phrase",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                            Switch(
                                checked = isVoiceRecoveryEnabled,
                                onCheckedChange = { isVoiceRecoveryEnabled = it }
                            )
                        }
                        
                        if (isVoiceRecoveryEnabled) {
                            Spacer(modifier = Modifier.height(16.dp))
                            
                            OutlinedTextField(
                                value = secretCodeWord,
                                onValueChange = { secretCodeWord = it },
                                label = { Text("Secret Code Word/Phrase") },
                                placeholder = { Text("my secret phrase") },
                                leadingIcon = { Icon(Icons.Filled.Key, null) },
                                trailingIcon = {
                                    IconButton(onClick = { showCodeWord = !showCodeWord }) {
                                        Icon(
                                            if (showCodeWord) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                            "Toggle visibility"
                                        )
                                    }
                                },
                                visualTransformation = if (showCodeWord) VisualTransformation.None else PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            
                            Text(
                                "⚠️ Choose a memorable phrase that only you know",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }
            
            // Sensitive Apps Section
            item {
                Text(
                    "Protected Applications",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            
            item {
                Card(
                    modifier = Modifier.clickable { showSensitiveAppsDialog = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Manage Sensitive Apps", fontWeight = FontWeight.Medium)
                            Text(
                                "Select apps that require owner verification",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                        Icon(Icons.Filled.ChevronRight, null)
                    }
                }
            }
            
            // Save Button
            item {
                Button(
                    onClick = {
                        isSaving = true
                        scope.launch {
                            try {
                                saveSettings(
                                    context, db, trustedNumber, secretCodeWord,
                                    isBackgroundAuthEnabled, authIntervalMinutes,
                                    isSmsAlertEnabled, isVoiceRecoveryEnabled
                                )
                                statusMessage = "✅ Settings saved successfully!"
                                kotlinx.coroutines.delay(2000)
                                statusMessage = ""
                            } catch (e: Exception) {
                                statusMessage = "❌ Error: ${e.message}"
                            } finally {
                                isSaving = false
                            }
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.Save, null)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isSaving) "Saving..." else "Save Settings")
                }
                
                if (statusMessage.isNotBlank()) {
                    Text(
                        statusMessage,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            
            // Permissions Info
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Required Permissions",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "• Camera - Background face verification\n" +
                            "• Location - GPS tracking in alerts\n" +
                            "• SMS - Send emergency alerts\n" +
                            "• Microphone - Voice unlock\n" +
                            "• Accessibility - Monitor app usage\n" +
                            "• Display over apps - Lockdown overlay",
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_SETTINGS)
                                context.startActivity(intent)
                            }
                        ) {
                            Text("Open Settings")
                        }
                    }
                }
            }
        }
    }
    
    // Sensitive Apps Dialog
    if (showSensitiveAppsDialog) {
        SensitiveAppsDialog(
            onDismiss = { showSensitiveAppsDialog = false }
        )
    }
    
    // Test Alert Dialog
    if (showTestAlertDialog) {
        AlertDialog(
            onDismissRequest = { showTestAlertDialog = false },
            title = { Text("Send Test Alert") },
            text = { Text("This will send a test SMS to $trustedNumber. Continue?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            try {
                                val alertManager = AlertManager(context)
                                alertManager.sendTestAlert(trustedNumber)
                                statusMessage = "✅ Test alert sent!"
                            } catch (e: Exception) {
                                statusMessage = "❌ Failed to send: ${e.message}"
                            }
                            showTestAlertDialog = false
                        }
                    }
                ) {
                    Text("Send")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTestAlertDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun SensitiveAppsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.getDatabase(context) }
    
    var installedApps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var sensitiveApps by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isLoading by remember { mutableStateOf(true) }
    
    LaunchedEffect(Unit) {
        // Load installed apps
        installedApps = withContext(Dispatchers.IO) {
            getInstalledApps(context)
        }
        
        // Load sensitive apps
        db.sensitiveAppDao().getAllSensitiveApps().collect { apps ->
            sensitiveApps = apps.map { it.packageName }.toSet()
            isLoading = false
        }
    }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Sensitive Apps") },
        text = {
            if (isLoading) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(modifier = Modifier.height(400.dp)) {
                    items(installedApps) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch(Dispatchers.IO) {
                                        val isProtected = sensitiveApps.contains(app.packageName)
                                        if (isProtected) {
                                            db.sensitiveAppDao().deleteByPackageName(app.packageName)
                                        } else {
                                            db.sensitiveAppDao().insertSensitiveApp(
                                                SensitiveApp(app.packageName, app.appName)
                                            )
                                        }
                                    }
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(app.appName)
                            Checkbox(
                                checked = sensitiveApps.contains(app.packageName),
                                onCheckedChange = null
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

data class AppInfo(
    val packageName: String,
    val appName: String
)

private fun getInstalledApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    val apps = pm.getInstalledApplications(0)
        .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 } // User apps only
        .map { appInfo ->
            AppInfo(
                packageName = appInfo.packageName,
                appName = appInfo.loadLabel(pm).toString()
            )
        }
        .sortedBy { it.appName }
    
    return apps
}

private suspend fun saveSettings(
    context: Context,
    db: AppDatabase,
    trustedNumber: String,
    secretCodeWord: String,
    isBackgroundAuthEnabled: Boolean,
    authIntervalMinutes: Int,
    isSmsAlertEnabled: Boolean,
    isVoiceRecoveryEnabled: Boolean
) {
    withContext(Dispatchers.IO) {
        val settings = AntiTheftSettings(
            trustedPhoneNumber = trustedNumber,
            secretCodeWord = secretCodeWord,
            isBackgroundAuthEnabled = isBackgroundAuthEnabled,
            authCheckIntervalMinutes = authIntervalMinutes,
            isSmsAlertEnabled = isSmsAlertEnabled,
            isVoiceRecoveryEnabled = isVoiceRecoveryEnabled,
            lastUpdated = System.currentTimeMillis()
        )
        db.antiTheftSettingsDao().insertSettings(settings)
    }
}

private fun startSecurityService(context: Context) {
    val intent = Intent(context, AxiomSecurityService::class.java)
    context.startForegroundService(intent)
}

private fun stopSecurityService(context: Context) {
    val intent = Intent(context, AxiomSecurityService::class.java)
    context.stopService(intent)
}
