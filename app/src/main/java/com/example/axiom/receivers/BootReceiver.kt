package com.example.axiom.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.axiom.data.AppDatabase
import com.example.axiom.services.AxiomSecurityService
import com.example.axiom.services.SilentIntruderMonitorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED && context != null) {
            Log.d("AxiomSecurity", "Device booted - Starting Axiom Security services")
            
            // Start Silent Intruder Monitor Service ALWAYS (runs in foreground)
            val monitorIntent = Intent(context, SilentIntruderMonitorService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(monitorIntent)
            } else {
                context.startService(monitorIntent)
            }
            Log.i("AxiomSecurity", "✅ Silent Monitor started on boot (FOREGROUND)")
            
            // Check if background authentication is enabled for other services
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = AppDatabase.getDatabase(context)
                    val settings = db.antiTheftSettingsDao().getSettingsSync()
                    
                    if (settings?.isBackgroundAuthEnabled == true) {
                        // Start the security service
                        val serviceIntent = Intent(context, AxiomSecurityService::class.java)
                        context.startForegroundService(serviceIntent)
                        Log.i("AxiomSecurity", "✅ Security service started on boot")
                    }
                } catch (e: Exception) {
                    Log.e("AxiomSecurity", "Error starting service on boot", e)
                }
            }
        }
    }
}
