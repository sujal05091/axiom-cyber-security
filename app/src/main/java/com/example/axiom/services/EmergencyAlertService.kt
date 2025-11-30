package com.example.axiom.services

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import java.io.File

class EmergencyAlertService(private val context: Context) {
    
    private val fusedLocationClient: FusedLocationProviderClient = 
        LocationServices.getFusedLocationProviderClient(context)
    
    suspend fun sendEmergencyAlert(
        phoneNumber: String,
        alertMessage: String,
        intruderPhotoPath: String? = null
    ): AlertResult {
        return try {
            // Get current location
            val location = getCurrentLocation()
            
            // Try WhatsApp first
            val whatsappSent = sendWhatsAppAlert(
                phoneNumber, 
                alertMessage, 
                location, 
                intruderPhotoPath
            )
            
            // Fallback to SMS if WhatsApp fails
            if (!whatsappSent) {
                sendSMSAlert(phoneNumber, alertMessage, location)
                AlertResult(true, "Alert sent via SMS", AlertMethod.SMS)
            } else {
                AlertResult(true, "Alert sent via WhatsApp", AlertMethod.WHATSAPP)
            }
        } catch (e: Exception) {
            AlertResult(false, "Failed to send alert: ${e.message}", AlertMethod.NONE)
        }
    }
    
    suspend fun getCurrentLocation(): Location? {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        
        return try {
            val cancellationToken = CancellationTokenSource()
            fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                cancellationToken.token
            ).await()
        } catch (e: Exception) {
            null
        }
    }
    
    private fun sendWhatsAppAlert(
        phoneNumber: String,
        message: String,
        location: Location?,
        photoPath: String?
    ): Boolean {
        return try {
            // Format phone number for WhatsApp (remove +, spaces, etc.)
            val formattedNumber = phoneNumber.replace("+", "").replace(" ", "")
            
            val locationText = location?.let {
                "\nLocation: https://maps.google.com/?q=${it.latitude},${it.longitude}"
            } ?: ""
            
            val fullMessage = "$message$locationText"
            
            // Check if WhatsApp is installed
            val whatsappIntent = Intent(Intent.ACTION_SEND)
            whatsappIntent.type = "text/plain"
            whatsappIntent.setPackage("com.whatsapp")
            whatsappIntent.putExtra(Intent.EXTRA_TEXT, fullMessage)
            whatsappIntent.putExtra("jid", "$formattedNumber@s.whatsapp.net")
            
            // If photo exists, include it
            if (photoPath != null) {
                val photoFile = File(photoPath)
                if (photoFile.exists()) {
                    whatsappIntent.type = "image/*"
                    whatsappIntent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(photoFile))
                }
            }
            
            whatsappIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            context.startActivity(whatsappIntent)
            true
        } catch (e: Exception) {
            false
        }
    }
    
    private fun sendSMSAlert(
        phoneNumber: String,
        message: String,
        location: Location?
    ) {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.SEND_SMS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException("SMS permission not granted")
        }
        
        val locationText = location?.let {
            " Location: https://maps.google.com/?q=${it.latitude},${it.longitude}"
        } ?: ""
        
        val fullMessage = "$message$locationText"
        
        val smsManager = context.getSystemService(SmsManager::class.java)
        
        // Split message if it's too long
        val parts = smsManager.divideMessage(fullMessage)
        smsManager.sendMultipartTextMessage(
            phoneNumber,
            null,
            parts,
            null,
            null
        )
    }
    
    fun createEmergencyMessage(
        alertType: String,
        deviceInfo: String = ""
    ): String {
        val timestamp = java.text.SimpleDateFormat(
            "yyyy-MM-dd HH:mm:ss",
            java.util.Locale.getDefault()
        ).format(java.util.Date())
        
        return """
            🚨 SECURITY ALERT 🚨
            
            Type: $alertType
            Time: $timestamp
            $deviceInfo
            
            This is an automated security alert from Axiom Security.
        """.trimIndent()
    }
}

data class AlertResult(
    val success: Boolean,
    val message: String,
    val method: AlertMethod
)

enum class AlertMethod {
    WHATSAPP,
    SMS,
    NONE
}
