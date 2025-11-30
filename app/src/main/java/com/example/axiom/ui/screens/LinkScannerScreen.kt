package com.example.axiom.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.axiom.data.SeverityLevel
import com.example.axiom.services.PhishingResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkScannerScreen(
    onBack: () -> Unit,
    onScan: (String) -> PhishingResult
) {
    var linkText by remember { mutableStateOf("") }
    var scanResult by remember { mutableStateOf<PhishingResult?>(null) }
    var isScanning by remember { mutableStateOf(false) }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Link Scanner") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Info Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        "Paste any suspicious link to analyze for phishing attempts",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(24.dp))
            
            // Link Input
            OutlinedTextField(
                value = linkText,
                onValueChange = { linkText = it },
                label = { Text("Enter URL to scan") },
                placeholder = { Text("https://example.com") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                maxLines = 3,
                leadingIcon = {
                    Icon(Icons.Default.Link, contentDescription = null)
                }
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Scan Button
            Button(
                onClick = {
                    if (linkText.isNotEmpty()) {
                        isScanning = true
                        scanResult = onScan(linkText)
                        isScanning = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = linkText.isNotEmpty() && !isScanning
            ) {
                if (isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(if (isScanning) "Scanning..." else "Scan Link")
            }
            
            // Results
            scanResult?.let { result ->
                Spacer(modifier = Modifier.height(24.dp))
                
                ResultCard(result)
            }
        }
    }
}

@Composable
fun ResultCard(result: PhishingResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = when (result.severity) {
                SeverityLevel.CRITICAL -> Color(0xFFFFEBEE)
                SeverityLevel.HIGH -> Color(0xFFFFF3E0)
                SeverityLevel.MEDIUM -> Color(0xFFFFFDE7)
                SeverityLevel.LOW -> Color(0xFFE8F5E9)
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(20.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (result.isPhishing) Icons.Default.Warning else Icons.Default.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = when (result.severity) {
                        SeverityLevel.CRITICAL -> Color(0xFFD32F2F)
                        SeverityLevel.HIGH -> Color(0xFFF57C00)
                        SeverityLevel.MEDIUM -> Color(0xFFFBC02D)
                        SeverityLevel.LOW -> Color(0xFF388E3C)
                    }
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        if (result.isPhishing) "⚠️ PHISHING DETECTED" else "✅ Link Appears Safe",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Threat Score: ${result.score}/100",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Divider()
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Recommendation
            Text(
                "Recommendation",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                result.recommendation,
                style = MaterialTheme.typography.bodyMedium
            )
            
            if (result.threats.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    "Detected Threats",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                result.threats.forEach { threat ->
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Icon(
                            Icons.Default.FiberManualRecord,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            threat,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
