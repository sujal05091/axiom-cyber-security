package com.example.axiom.services

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

class TestNotificationListener : NotificationListenerService() {
    
    override fun onCreate() {
        super.onCreate()
        Log.e("TEST_SERVICE", "========================================")
        Log.e("TEST_SERVICE", "TEST SERVICE CREATED!!!")
        Log.e("TEST_SERVICE", "========================================")
    }
    
    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.e("TEST_SERVICE", "========================================")
        Log.e("TEST_SERVICE", "TEST LISTENER CONNECTED!!!")
        Log.e("TEST_SERVICE", "========================================")
    }
    
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        Log.e("TEST_SERVICE", "========================================")
        Log.e("TEST_SERVICE", "NOTIFICATION!!! Package: ${sbn?.packageName}")
        Log.e("TEST_SERVICE", "========================================")
    }
}
