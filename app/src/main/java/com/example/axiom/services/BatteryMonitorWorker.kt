package com.example.axiom.services

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Worker that monitors battery level and dynamically adjusts continuous authentication frequency
 * to optimize battery usage while maintaining security
 */
class BatteryMonitorWorker(context: Context, params: WorkerParameters) : 
    CoroutineWorker(context, params) {
    
    companion object {
        const val TAG = "BatteryMonitorWorker"
        const val WORK_NAME = "battery_monitor_work"
    }
    
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "Battery monitoring worker started")
            
            // Get current battery level
            val batteryLevel = getBatteryPercentage()
            Log.d(TAG, "Current battery level: $batteryLevel%")
            
            // Adjust continuous auth frequency based on battery level
            adjustAuthFrequency(batteryLevel)
            
            // Check if we should pause continuous auth due to very low battery
            if (batteryLevel < 10) {
                Log.w(TAG, "Very low battery ($batteryLevel%) - considering pausing continuous auth")
                // Could pause auth here if needed, but for now just log
            }
            
            Log.d(TAG, "Battery monitoring completed successfully")
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Battery monitoring failed", e)
            Result.failure()
        }
    }
    
    /**
     * Get current battery percentage
     */
    private fun getBatteryPercentage(): Int {
        return try {
            val batteryIntent = applicationContext.registerReceiver(
                null, 
                android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
            )
            val level = batteryIntent?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
            
            if (level != -1 && scale != -1) {
                (level * 100 / scale.toFloat()).toInt()
            } else {
                100 // Assume full battery if we can't determine
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting battery percentage", e)
            100 // Assume full battery on error
        }
    }
    
    /**
     * Adjust continuous authentication frequency based on battery level
     */
    private fun adjustAuthFrequency(batteryLevel: Int) {
        val newIntervalMinutes = when {
            batteryLevel < 15 -> 20 // Very low battery: check every 20 minutes
            batteryLevel < 30 -> 15 // Low battery: check every 15 minutes  
            batteryLevel < 50 -> 10 // Moderate battery: check every 10 minutes
            else -> 5 // Good battery: check every 5 minutes for maximum security
        }
        
        Log.d(TAG, "Adjusting continuous auth interval to $newIntervalMinutes minutes (battery: $batteryLevel%)")
        
        // Reschedule continuous auth work with new interval
        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(androidx.work.NetworkType.NOT_REQUIRED)
            .setRequiresBatteryNotLow(true)
            .setRequiresCharging(false)
            .build()
            
        val authWork = androidx.work.PeriodicWorkRequestBuilder<ContinuousAuthWorker>(
            newIntervalMinutes.toLong(), java.util.concurrent.TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 2, java.util.concurrent.TimeUnit.MINUTES)
            .build()
            
        androidx.work.WorkManager.getInstance(applicationContext)
            .enqueueUniquePeriodicWork(
                AxiomSecurityService.WORK_NAME,
                androidx.work.ExistingPeriodicWorkPolicy.REPLACE,
                authWork
            )
            
        Log.d(TAG, "Continuous auth frequency adjusted based on battery level")
    }
}