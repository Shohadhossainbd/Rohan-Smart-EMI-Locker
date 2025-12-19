package com.rohan.smartemilocker.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.rohan.smartemilocker.data.SecureStorage
import com.rohan.smartemilocker.lock.LockManager
import com.rohan.smartemilocker.service.DeviceMonitorService

/**
 * Starts services when device boots up
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Log.d(TAG, "Boot received: ${intent.action}")
        
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || 
            intent.action == "android.intent.action.QUICKBOOT_POWERON") {
            
            // Check if device is provisioned
            if (SecureStorage.isDeviceProvisioned(context)) {
                Log.d(TAG, "Device is provisioned, starting services")
                
                // Start monitoring service
                DeviceMonitorService.startService(context)
                
                // Check lock status
                LockManager.checkAndLockIfDue(context)
                
                // Lock device if needed
                if (LockManager.shouldDeviceBeLocked(context)) {
                    Log.d(TAG, "Device should be locked on boot, locking now")
                    LockManager.lockDevice(context)
                }
            } else {
                Log.d(TAG, "Device not provisioned, not starting services")
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
    }
}
