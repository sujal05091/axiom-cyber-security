package com.example.axiom.services

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.example.axiom.data.AppDatabase
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Alert Manager - Handles emergency alerts for unauthorized access
 * Sends SMS with location and intruder photo
 */
class AlertManager(private val context: Context) {
    
    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)
    
    /**
     * Send unauthorized access alert to trusted contact
     */
    suspend fun sendUnauthorizedAccessAlert(intruderPhotoFile: File?) {
        withContext(Dispatchers.IO) {
            try {
                android.util.Log.e("AlertManager", "🚨 Sending unauthorized access alert...")
                
                // Get settings
                val db = AppDatabase.getDatabase(context)
                val settings = db.antiTheftSettingsDao().getSettingsSync()
                
                if (settings == null || !settings.isSmsAlertEnabled) {
                    android.util.Log.w("AlertManager", "SMS alerts disabled")
                    return@withContext
                }
                
                val trustedNumber = settings.trustedPhoneNumber
                if (trustedNumber.isBlank()) {
                    android.util.Log.w("AlertManager", "No trusted number configured")
                    return@withContext
                }
                
                // Check SMS permission
                if (ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.SEND_SMS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    android.util.Log.w("AlertManager", "SMS permission not granted")
                    return@withContext
                }
                
                // Get current location
                val location = getCurrentLocation()
                
                // Build alert message
                val message = buildAlertMessage(location)
                
                // Send SMS
                sendSMS(trustedNumber, message)
                
                // Upload photo and send link (if available)
                if (intruderPhotoFile != null && intruderPhotoFile.exists()) {
                    // Note: Image upload would require a backend service
                    // For now, we'll just log that the photo is available
                    android.util.Log.i("AlertManager", "Intruder photo saved: ${intruderPhotoFile.absolutePath}")
                }
                
                android.util.Log.i("AlertManager", "✅ Alert sent to $trustedNumber")
                
            } catch (e: Exception) {
                android.util.Log.e("AlertManager", "Failed to send alert", e)
            }
        }
    }
    
    /**
     * Get current GPS location
     */
    private suspend fun getCurrentLocation(): Location? {
        return try {
            // Check location permission
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                android.util.Log.w("AlertManager", "Location permission not granted")
                return null
            }
            
            val cancellationToken = CancellationTokenSource()
            
            fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                cancellationToken.token
            ).await()
            
        } catch (e: Exception) {
            android.util.Log.e("AlertManager", "Failed to get location", e)
            null
        }
    }
    
    /**
     * Build alert message with location
     */
    private fun buildAlertMessage(location: Location?): String {
        val sb = StringBuilder()
        
        sb.append("🚨 AXIOM SECURITY ALERT 🚨\n\n")
        sb.append("Your phone is being used by an UNAUTHORIZED person!\n\n")
        
        if (location != null) {
            val lat = location.latitude
            val lng = location.longitude
            
            sb.append("📍 Location:\n")
            sb.append("Lat: $lat\n")
            sb.append("Lng: $lng\n\n")
            
            // Google Maps link
            val mapsUrl = "https://maps.google.com/?q=$lat,$lng"
            sb.append("🗺️ Map: $mapsUrl\n\n")
        } else {
            sb.append("📍 Location: Not available\n\n")
        }
        
        sb.append("⏰ Time: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())}\n\n")
        sb.append("🔒 Device has been locked.\n")
        sb.append("Only you can unlock it with the secret code word.")
        
        return sb.toString()
    }
    
    /**
     * Send SMS message
     */
    private fun sendSMS(phoneNumber: String, message: String) {
        try {
            val smsManager = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            
            // Split message if too long
            val parts = smsManager.divideMessage(message)
            
            if (parts.size == 1) {
                smsManager.sendTextMessage(phoneNumber, null, message, null, null)
            } else {
                smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
            }
            
            android.util.Log.i("AlertManager", "SMS sent successfully to $phoneNumber")
            
        } catch (e: Exception) {
            android.util.Log.e("AlertManager", "Failed to send SMS", e)
            throw e
        }
    }
    
    /**
     * Send test alert
     */
    suspend fun sendTestAlert(phoneNumber: String) {
        withContext(Dispatchers.IO) {
            try {
                val message = "🧪 Axiom Test Alert\n\nThis is a test of your emergency alert system. If unauthorized access is detected, you will receive an alert like this with location details.\n\n✅ Test successful!"
                sendSMS(phoneNumber, message)
                android.util.Log.i("AlertManager", "Test alert sent")
            } catch (e: Exception) {
                android.util.Log.e("AlertManager", "Test alert failed", e)
                throw e
            }
        }
    }
}
