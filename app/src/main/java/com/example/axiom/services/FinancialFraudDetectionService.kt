package com.example.axiom.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.example.axiom.MainActivity
import com.example.axiom.data.AppDatabase
import com.example.axiom.data.SeverityLevel
import com.example.axiom.data.ThreatLog
import com.example.axiom.data.ThreatType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FinancialFraudDetectionService : NotificationListenerService() {
    
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var phishingDetector: PhishingDetectionService
    private lateinit var imageAnalyzer: ImageAnalysisService
    private lateinit var voiceAlert: VoiceAlertService
    private lateinit var database: AppDatabase
    
    private val suspiciousPatterns = listOf(
        "debited", "credited", "transaction", "payment", "transfer",
        "withdrawn", "paid", "charged"
    )
    
    private val financialApps = listOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app", // PhonePe
        "net.one97.paytm", // Paytm
        "com.upi.app",
        "com.paypal.android.p2pmobile"
    )
    
    // Messaging apps to monitor for phishing links
    private val messagingApps = listOf(
        "com.whatsapp", // WhatsApp
        "org.telegram.messenger", // Telegram
        "com.facebook.orca", // Facebook Messenger
        "com.google.android.apps.messaging", // Google Messages
        "com.android.mms", // Default SMS
        "com.instagram.android", // Instagram
        "com.snapchat.android", // Snapchat
        "com.twitter.android", // Twitter
        "com.discord" // Discord
    )
    
    override fun onCreate() {
        super.onCreate()
        android.util.Log.d("AxiomService", "=== SERVICE CREATED ===")
        
        try {
            phishingDetector = PhishingDetectionService(this)
            android.util.Log.d("AxiomService", "PhishingDetector initialized")
            
            imageAnalyzer = ImageAnalysisService(this)
            android.util.Log.d("AxiomService", "ImageAnalyzer initialized")
            
            voiceAlert = VoiceAlertService(this)
            android.util.Log.d("AxiomService", "VoiceAlert initialized")
            
            database = AppDatabase.getDatabase(this)
            android.util.Log.d("AxiomService", "Database initialized")
            
            createNotificationChannel()
            android.util.Log.d("AxiomService", "=== SERVICE READY ===")
        } catch (e: Exception) {
            android.util.Log.e("AxiomService", "ERROR initializing service", e)
        }
    }
    
    override fun onListenerConnected() {
        super.onListenerConnected()
        android.util.Log.d("AxiomService", "=== LISTENER CONNECTED ===")
        
        // Start as foreground service to prevent being killed
        try {
            val notification = NotificationCompat.Builder(this, "AXIOM_SERVICE")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Axiom Security Active")
                .setContentText("Monitoring notifications for threats")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .build()
            
            startForeground(9999, notification)
            android.util.Log.d("AxiomService", "Started as foreground service")
        } catch (e: Exception) {
            android.util.Log.e("AxiomService", "Failed to start foreground", e)
        }
    }
    
    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        android.util.Log.d("AxiomService", "=== LISTENER DISCONNECTED ===")
    }
    
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        
        // DEBUG: Log every notification received
        android.util.Log.d("AxiomDebug", "=== NOTIFICATION RECEIVED ===")
        android.util.Log.d("AxiomDebug", "Package: ${sbn?.packageName}")
        android.util.Log.d("AxiomDebug", "Title: ${sbn?.notification?.extras?.getCharSequence("android.title")}")
        android.util.Log.d("AxiomDebug", "Text: ${sbn?.notification?.extras?.getCharSequence("android.text")}")
        
        sbn?.let { notification ->
            // PRIORITY: Check messaging apps for phishing links
            if (isMessagingApp(notification.packageName)) {
                android.util.Log.d("AxiomDebug", "Messaging app detected! Scanning for links...")
                scanForPhishingLinks(notification)
            } else {
                // Check for phishing links in ALL other notifications too
                scanForPhishingLinks(notification)
            }
            
            // Check for suspicious images in notifications
            scanForSuspiciousImages(notification)
            
            // Check financial fraud (existing functionality)
            if (isFinancialApp(notification.packageName)) {
                analyzeFinancialNotification(notification)
            }
        }
    }
    
    /**
     * NEW: Scan notification text for phishing links
     */
    private fun scanForPhishingLinks(notification: StatusBarNotification) {
        android.util.Log.d("PhishingScan", "=== SCANNING FOR LINKS ===")
        serviceScope.launch {
            try {
                val text = extractNotificationText(notification)
                android.util.Log.d("PhishingScan", "Extracted text: $text")
                
                // Extract URLs from text - ENHANCED to detect URLs without protocol
                val urlsWithProtocol = Regex("""https?://[^\s]+""").findAll(text).map { it.value }.toList()
                
                // Also detect URLs without protocol (e.g., bit.ly/test, google.com, tinyurl.com/abc)
                // Pattern matches domain.tld/path or domain.tld
                val urlsWithoutProtocol = Regex("""\b(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\.)+[a-zA-Z]{2,}(?:/[^\s]*)?\b""")
                    .findAll(text)
                    .map { it.value }
                    .filter { url -> 
                        // Filter out email addresses and other non-URL patterns
                        !url.contains("@") && url.contains(".")
                    }
                    .toList()
                
                // Combine both types of URLs
                val allUrls = (urlsWithProtocol + urlsWithoutProtocol).distinct()
                android.util.Log.d("PhishingScan", "Found ${allUrls.size} URLs: $allUrls")
                
                allUrls.forEach { url ->
                    android.util.Log.d("PhishingScan", "Analyzing URL: $url")
                    val result = phishingDetector.analyzeLink(url)
                    android.util.Log.d("PhishingScan", "Result: isPhishing=${result.isPhishing}, score=${result.score}")
                    
                    if (result.isPhishing) {
                        android.util.Log.d("PhishingScan", "PHISHING DETECTED! Sending alert...")
                        handlePhishingDetection(url, result.severity, notification.packageName)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("PhishingScan", "Error scanning notification", e)
            }
        }
    }
    
    /**
     * NEW: Scan notification for suspicious images (icons and picture messages)
     */
    private fun scanForSuspiciousImages(notification: StatusBarNotification) {
        android.util.Log.d("ImageScan", "=== SCANNING FOR SUSPICIOUS IMAGES ===")
        serviceScope.launch {
            try {
                var imageScanned = false
                val extras = notification.notification.extras
                
                // Log all extras keys to debug
                val keys = extras.keySet().toList()
                android.util.Log.d("ImageScan", "Available extras keys (${keys.size}): $keys")
                keys.forEach { key ->
                    val value = extras.get(key)
                    android.util.Log.d("ImageScan", "  Key: $key, Type: ${value?.javaClass?.simpleName}")
                }
                
                // 1. PRIORITY: Check android.messages Parcelable array (WhatsApp stores images here)
                val messagesParcelable = extras.getParcelableArray("android.messages")
                if (messagesParcelable != null && !imageScanned) {
                    android.util.Log.d("ImageScan", "Found android.messages array with ${messagesParcelable.size} messages")
                    
                    messagesParcelable.forEach { parcelable ->
                        if (parcelable is Bundle) {
                            try {
                                // Extract image URI from message bundle
                                val dataUri = parcelable.get("uri") as? android.net.Uri
                                val dataMimeType = parcelable.getString("type")
                                
                                android.util.Log.d("ImageScan", "Message bundle: uri=$dataUri, type=$dataMimeType")
                                
                                if (dataUri != null && dataMimeType?.startsWith("image/") == true) {
                                    android.util.Log.d("ImageScan", "Found image in message bundle, analyzing with URI...")
                                    android.util.Log.d("ImageScan", "Image URI: $dataUri")
                                    
                                    // Use full analysis with URI for steganography detection
                                    val result = imageAnalyzer.analyzeImage(dataUri)
                                    android.util.Log.d("ImageScan", "Full image analysis result: isSuspicious=${result.isSuspicious}, score=${result.score}")
                                    android.util.Log.d("ImageScan", "Detected text: ${result.detectedText}")
                                    android.util.Log.d("ImageScan", "Threats found: ${result.threats.size}")
                                    result.threats.forEach { threat ->
                                        android.util.Log.d("ImageScan", "  - $threat")
                                    }
                                    
                                    if (result.isSuspicious) {
                                        android.util.Log.d("ImageScan", "SUSPICIOUS IMAGE DETECTED in message!")
                                        handleSuspiciousImage(result.detectedText, result.severity, notification.packageName)
                                        imageScanned = true
                                    }
                                }
                            } catch (e: Exception) {
                                android.util.Log.e("ImageScan", "Error processing message bundle", e)
                            }
                        }
                    }
                }
                
                // 2. Fallback: Check for picture-style notifications (other apps)
                val picture = extras.get("android.picture") as? Bitmap
                if (picture != null && !imageScanned) {
                    android.util.Log.d("ImageScan", "Found android.picture, analyzing... Size: ${picture.width}x${picture.height}")
                    val result = imageAnalyzer.analyzeBitmap(picture)
                    android.util.Log.d("ImageScan", "Picture result: isSuspicious=${result.isSuspicious}, score=${result.score}")
                    android.util.Log.d("ImageScan", "Detected text: ${result.detectedText}")
                    
                    if (result.isSuspicious) {
                        android.util.Log.d("ImageScan", "SUSPICIOUS IMAGE DETECTED in picture!")
                        handleSuspiciousImage(result.detectedText, result.severity, notification.packageName)
                        imageScanned = true
                    }
                }
                
                // 3. Fallback: Check large icon (profile pictures, app icons) - skip if too small
                if (!imageScanned) {
                    val largeIcon = notification.notification.getLargeIcon()
                    if (largeIcon != null) {
                        android.util.Log.d("ImageScan", "Checking large icon as fallback...")
                        val drawable = largeIcon.loadDrawable(this@FinancialFraudDetectionService)
                        
                        if (drawable is android.graphics.drawable.BitmapDrawable) {
                            val bitmap = drawable.bitmap
                            // Only analyze if image is large enough (not just profile pic)
                            if (bitmap.width > 200 || bitmap.height > 200) {
                                android.util.Log.d("ImageScan", "Large icon size: ${bitmap.width}x${bitmap.height}, analyzing...")
                                val result = imageAnalyzer.analyzeBitmap(bitmap)
                                android.util.Log.d("ImageScan", "Large icon result: isSuspicious=${result.isSuspicious}, score=${result.score}")
                                
                                if (result.isSuspicious) {
                                    android.util.Log.d("ImageScan", "SUSPICIOUS IMAGE DETECTED in large icon!")
                                    handleSuspiciousImage(result.detectedText, result.severity, notification.packageName)
                                    imageScanned = true
                                }
                            } else {
                                android.util.Log.d("ImageScan", "Large icon too small (${bitmap.width}x${bitmap.height}), skipping (likely profile pic)")
                            }
                        }
                    }
                }
                
                if (!imageScanned) {
                    android.util.Log.d("ImageScan", "No analyzable images found or no phishing detected")
                }
            } catch (e: Exception) {
                android.util.Log.e("ImageScan", "Error scanning image", e)
            }
        }
    }
    
    /**
     * NEW: Handle phishing detection with FULL-SCREEN alert + popup + voice
     */
    private fun handlePhishingDetection(url: String, severity: SeverityLevel, packageName: String) {
        serviceScope.launch {
            android.util.Log.d("PhishingAlert", "=== PHISHING DETECTED! ===")
            android.util.Log.d("PhishingAlert", "URL: $url, Score: ${severity.name}")
            
            try {
                // VOICE ALERT FIRST (before full-screen alert)
                voiceAlert.speakUrgent("Warning! Phishing link detected from ${getAppName(packageName)}. Do not click the link!")
                android.util.Log.d("PhishingAlert", "Voice alert triggered")
                
                // Show FULL-SCREEN NOTIFICATION (works from background)
                showFullScreenThreatAlert(
                    appName = getAppName(packageName),
                    threatType = "Phishing Link Detected",
                    content = url,
                    details = "This link appears to be a phishing attempt. Do not click it!\n\nURL shorteners and suspicious domains detected."
                )
                android.util.Log.d("PhishingAlert", "Full-screen notification sent")
            } catch (e: Exception) {
                android.util.Log.e("PhishingAlert", "ERROR launching alert", e)
            }
            
            // Log to database
            val log = ThreatLog(
                threatType = ThreatType.PHISHING_LINK,
                description = "Phishing link in notification",
                severity = severity,
                details = "App: $packageName\nURL: $url"
            )
            database.threatLogDao().insert(log)
        }
    }
    
    /**
     * NEW: Handle suspicious image detection with FULL-SCREEN alert + popup + voice
     */
    private fun handleSuspiciousImage(text: String, severity: SeverityLevel, packageName: String) {
        serviceScope.launch {
            // VOICE ALERT FIRST
            voiceAlert.speakUrgent("Warning! Suspicious image detected from ${getAppName(packageName)}. Be very cautious!")
            
            // Show FULL-SCREEN NOTIFICATION (works from background)
            showFullScreenThreatAlert(
                appName = getAppName(packageName),
                threatType = "Suspicious Image Detected",
                content = text,
                details = "This image contains suspicious text that may be a phishing attempt. Be very cautious!"
            )
            
            // Log to database
            val log = ThreatLog(
                threatType = ThreatType.SUSPICIOUS_IMAGE,
                description = "Suspicious image in notification",
                severity = severity,
                details = "App: $packageName\nDetected text: $text"
            )
            database.threatLogDao().insert(log)
        }
    }
    
    /**
     * NEW: Show FULL-SCREEN notification alert (works from background)
     */
    private fun showFullScreenThreatAlert(
        appName: String,
        threatType: String,
        content: String,
        details: String
    ) {
        // Intent for the full-screen activity
        val fullScreenIntent = Intent(this, com.example.axiom.ThreatAlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_HISTORY
            putExtra("APP_NAME", appName)
            putExtra("THREAT_TYPE", threatType)
            putExtra("CONTENT", content)
            putExtra("DETAILS", details)
        }
        
        // Try to launch activity directly if we have overlay permission (Android 10+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(this)) {
            try {
                android.util.Log.d("PhishingAlert", "Launching full-screen activity directly (overlay permission granted)")
                startActivity(fullScreenIntent)
                android.util.Log.d("PhishingAlert", "Full-screen activity launched successfully!")
                return // Exit early if direct launch succeeds
            } catch (e: Exception) {
                android.util.Log.e("PhishingAlert", "Failed to launch directly, falling back to notification", e)
            }
        }
        
        // Fallback: Use full-screen intent notification
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            System.currentTimeMillis().toInt(),
            fullScreenIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        
        // Build CRITICAL priority notification with full-screen intent
        val notification = NotificationCompat.Builder(this, "AXIOM_ALERTS")
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("⚠️ $threatType")
            .setContentText("From $appName - CRITICAL THREAT DETECTED")
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("⚠️ SECURITY ALERT\n\nFrom: $appName\nThreat: $threatType\n\nDO NOT CLICK THE LINK!"))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true) // THIS MAKES IT FULL-SCREEN
            .setVibrate(longArrayOf(0, 500, 200, 500, 200, 500))
            .setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI)
            .setTimeoutAfter(0) // Never timeout
            .setOngoing(false)
            .build()
        
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
        
        android.util.Log.d("PhishingAlert", "Full-screen notification sent (will auto-open if settings allow)")
    }
    
    private fun createNotificationChannel() {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        // Alerts channel with HIGH importance for full-screen alerts
        val alertsChannel = NotificationChannel(
            "AXIOM_ALERTS",
            "Security Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Real-time security threat notifications"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 200, 500)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager.createNotificationChannel(alertsChannel)
        
        // Service channel
        val serviceChannel = NotificationChannel(
            "AXIOM_SERVICE",
            "Background Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows that Axiom is protecting you"
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(serviceChannel)
    }
    
    private fun extractNotificationText(notification: StatusBarNotification): String {
        val extras = notification.notification.extras
        val title = extras.getCharSequence("android.title")?.toString() ?: ""
        val text = extras.getCharSequence("android.text")?.toString() ?: ""
        val bigText = extras.getCharSequence("android.bigText")?.toString() ?: ""
        
        return "$title $text $bigText"
    }
    
    private fun getAppName(packageName: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            packageName
        }
    }
    
    private fun isFinancialApp(packageName: String): Boolean {
        return financialApps.any { packageName.contains(it) }
    }
    
    private fun isMessagingApp(packageName: String): Boolean {
        return messagingApps.any { packageName.contains(it) }
    }
    
    private fun analyzeFinancialNotification(notification: StatusBarNotification) {
        val extras = notification.notification.extras
        val title = extras.getCharSequence("android.title")?.toString() ?: ""
        val text = extras.getCharSequence("android.text")?.toString() ?: ""
        
        val fullText = "$title $text".lowercase()
        
        // Check for transaction indicators
        if (suspiciousPatterns.any { fullText.contains(it) }) {
            val analysis = analyzeTransaction(fullText, notification.packageName)
            
            if (analysis.isSuspicious) {
                // This would trigger an alert
                handleSuspiciousTransaction(analysis)
            }
        }
    }
    
    private fun analyzeTransaction(
        text: String,
        packageName: String
    ): TransactionAnalysis {
        var suspicionScore = 0
        val reasons = mutableListOf<String>()
        
        // Extract amount if present
        val amount = extractAmount(text)
        
        // Check for large amounts
        if (amount != null && amount > 10000) {
            suspicionScore += 30
            reasons.add("Large transaction amount detected: ₹$amount")
        }
        
        // Check for unusual time (late night transactions)
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (hour < 6 || hour > 23) {
            suspicionScore += 20
            reasons.add("Transaction at unusual time: ${hour}:00")
        }
        
        // Check for failed/declined indicators
        if (text.contains("failed") || text.contains("declined") || text.contains("unsuccessful")) {
            suspicionScore += 15
            reasons.add("Failed transaction attempt detected")
        }
        
        // Check for "sent" vs "received"
        if (text.contains("sent") || text.contains("paid") || text.contains("debited")) {
            suspicionScore += 10
            reasons.add("Outgoing transaction")
        }
        
        val isSuspicious = suspicionScore >= 30
        
        return TransactionAnalysis(
            isSuspicious = isSuspicious,
            score = suspicionScore,
            amount = amount,
            reasons = reasons,
            appPackage = packageName,
            severity = when {
                suspicionScore >= 50 -> SeverityLevel.CRITICAL
                suspicionScore >= 30 -> SeverityLevel.HIGH
                else -> SeverityLevel.MEDIUM
            }
        )
    }
    
    private fun extractAmount(text: String): Double? {
        // Try to extract amount from text (₹1000, Rs. 1000, 1000.00, etc.)
        val amountRegex = Regex("""[₹Rs.]*\s*(\d+(?:,\d+)*(?:\.\d{2})?)""")
        val match = amountRegex.find(text)
        return match?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
    }
    
    private fun handleSuspiciousTransaction(analysis: TransactionAnalysis) {
        // This would be handled by the main service coordinator
        // For now, we'll just log it
        android.util.Log.w("FinancialFraud", "Suspicious transaction detected: $analysis")
    }
}

data class TransactionAnalysis(
    val isSuspicious: Boolean,
    val score: Int,
    val amount: Double?,
    val reasons: List<String>,
    val appPackage: String,
    val severity: SeverityLevel
)
