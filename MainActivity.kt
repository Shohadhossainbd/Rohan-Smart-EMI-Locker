
package com.rohan.smartemilocker

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.rohan.smartemilocker.data.SecureStorage

class MainApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        
        // Initialize secure storage
        SecureStorage.initialize(this)
        
        // Create notification channels
        createNotificationChannels()
        
        // Check if device is already provisioned
        checkProvisionStatus()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = 
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // EMI Alert Channel
            val emiChannel = NotificationChannel(
                "emi_alerts",
                "EMI Payment Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for EMI payments and device status"
            }

            // Command Channel
            val commandChannel = NotificationChannel(
                "emi_commands",
                "Remote Commands",
                NotificationManager.IMPORTANCE_MAX
            ).apply {
                description = "Remote lock/unlock commands"
            }

            notificationManager.createNotificationChannels(
                listOf(emiChannel, commandChannel)
            )
        }
    }

    private fun checkProvisionStatus() {
        val isProvisioned = SecureStorage.isDeviceProvisioned(this)
        
        if (isProvisioned) {
            // Start monitoring service
            service.DeviceMonitorService.startIfNeeded(this)
            
            // Check if device should be locked
            lock.LockManager.checkAndLockIfDue(this)
        }
    }

    companion object {
        const val CHANNEL_EMI_ALERTS = "emi_alerts"
        const val CHANNEL_COMMANDS = "emi_commands"
    }
}
