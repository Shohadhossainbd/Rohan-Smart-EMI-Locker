package com.rohan.smartemilocker.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.app.admin.FactoryResetProtectionPolicy
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.rohan.smartemilocker.data.SecureStorage
import com.rohan.smartemilocker.service.AntiTamperService
import com.rohan.smartemilocker.service.DeviceMonitorService
import java.util.*

class DeviceOwnerReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        
        Toast.makeText(context, "🔒 Device Owner Activated", Toast.LENGTH_LONG).show()
        
        // Save activation status
        SecureStorage.setDeviceOwnerEnabled(context, true)
        
        // Start security services
        AntiTamperService.start(context)
        DeviceMonitorService.start(context)
        
        // Apply maximum security policies
        applyMaximumSecurityPolicies(context)
        
        // Lock device immediately
        lockDevice(context)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        
        // Device Owner cannot be disabled normally
        // This only triggers if user factory resets
        Toast.makeText(context, "⚠️ Device Owner Disabled - Device May Lock", Toast.LENGTH_LONG).show()
        
        // Try to re-enable
        tryReenableDeviceOwner(context)
    }

    override fun onPasswordChanged(context: Context, intent: Intent) {
        super.onPasswordChanged(context, intent)
        // Log password change
        SecureStorage.setLastPasswordChange(context, System.currentTimeMillis())
    }

    override fun onPasswordFailed(context: Context, intent: Intent) {
        super.onPasswordFailed(context, intent)
        
        val failedAttempts = SecureStorage.incrementFailedAttempts(context)
        
        // Security actions
        when (failedAttempts) {
            3 -> sendSecurityAlert(context, "3 failed password attempts")
            5 -> disableBiometrics(context)
            10 -> triggerNuclearLock(context)
        }
    }

    override fun onLockTaskModeEntering(context: Context, intent: Intent, pkg: String?) {
        super.onLockTaskModeEntering(context, intent, pkg)
        // Entering permanent kiosk mode
        SecureStorage.setKioskModeActive(context, true)
    }

    override fun onLockTaskModeExiting(context: Context, intent: Intent) {
        super.onLockTaskModeExiting(context, intent)
        // Prevent exiting kiosk mode
        restartLockTask(context)
    }

    // ==================== SECURITY METHODS ====================

    private fun applyMaximumSecurityPolicies(context: Context) {
        val devicePolicyManager = 
            context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, DeviceOwnerReceiver::class.java)
        
        if (devicePolicyManager.isDeviceOwnerApp(context.packageName)) {
            try {
                // 1. PASSWORD POLICIES
                devicePolicyManager.setPasswordMinimumLength(adminComponent, 6)
                devicePolicyManager.setPasswordQuality(
                    adminComponent,
                    DevicePolicyManager.PASSWORD_QUALITY_NUMERIC_COMPLEX
                )
                devicePolicyManager.setPasswordExpirationTimeout(adminComponent, 90 * 24 * 60 * 60 * 1000L)
                
                // 2. DISABLE FEATURES
                devicePolicyManager.setCameraDisabled(adminComponent, true)
                devicePolicyManager.setScreenCaptureDisabled(adminComponent, true)
                devicePolicyManager.setKeyguardDisabled(adminComponent, true)
                devicePolicyManager.setStatusBarDisabled(adminComponent, true)
                
                // 3. KIOSK MODE - Only our app can run
                val permittedApps = arrayOf(context.packageName)
                devicePolicyManager.setLockTaskPackages(adminComponent, permittedApps)
                
                // 4. FACTORY RESET PROTECTION
                devicePolicyManager.setFactoryResetProtectionPolicy(
                    adminComponent,
                    FactoryResetProtectionPolicy.POLICY_BLOCK_FACTORY_RESET
                )
                
                // 5. DISABLE DEVELOPER OPTIONS
                devicePolicyManager.setSecureSetting(
                    adminComponent,
                    Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                    "0"
                )
                
                // 6. DISABLE USB DEBUGGING
                devicePolicyManager.setSecureSetting(
                    adminComponent,
                    Settings.Global.ADB_ENABLED,
                    "0"
                )
                
                // 7. DISABLE OEM UNLOCKING
                devicePolicyManager.setSecureSetting(
                    adminComponent,
                    Settings.Global.OEM_UNLOCKING_ALLOWED,
                    "0"
                )
                
                // 8. SET AS DEFAULT LAUNCHER (HOME)
                setAsDefaultLauncher(context, devicePolicyManager, adminComponent)
                
                // 9. NETWORK RESTRICTIONS
                val allowedDomains = listOf(
                    "your-server.com",
                    "payment-gateway.com"
                )
                devicePolicyManager.setNetworkWhitelist(adminComponent, allowedDomains)
                
                // 10. SAVE POLICIES APPLIED
                SecureStorage.setSecurityPoliciesApplied(context, true)
                
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun setAsDefaultLauncher(
        context: Context,
        devicePolicyManager: DevicePolicyManager,
        adminComponent: ComponentName
    ) {
        try {
            // Set our LockScreenActivity as default launcher
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
                component = ComponentName(
                    context.packageName,
                    "com.rohan.smartemilocker.lock.LockScreenActivity"
                )
            }
            
            devicePolicyManager.addPersistentPreferredActivity(
                adminComponent,
                intent,
                0
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun lockDevice(context: Context) {
        val devicePolicyManager = 
            context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        
        devicePolicyManager.lockNow()
        SecureStorage.setDeviceLocked(context, true)
    }

    fun unlockDevice(context: Context) {
        val devicePolicyManager = 
            context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, DeviceOwnerReceiver::class.java)
        
        if (devicePolicyManager.isDeviceOwnerApp(context.packageName)) {
            // Enable keyguard temporarily
            devicePolicyManager.setKeyguardDisabled(adminComponent, false)
            
            // Stop lock task
            val activity = context as? android.app.Activity
            activity?.stopLockTask()
            
            SecureStorage.setDeviceLocked(context, false)
        }
    }

    private fun disableBiometrics(context: Context) {
        val devicePolicyManager = 
            context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, DeviceOwnerReceiver::class.java)
        
        // Disable fingerprint and face unlock
        devicePolicyManager.setKeyguardDisabledFeatures(
            adminComponent,
            DevicePolicyManager.KEYGUARD_DISABLE_FINGERPRINT or
            DevicePolicyManager.KEYGUARD_DISABLE_FACE or
            DevicePolicyManager.KEYGUARD_DISABLE_IRIS
        )
    }

    private fun triggerNuclearLock(context: Context) {
        val devicePolicyManager = 
            context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        
        // 1. Change password to random
        val randomPassword = UUID.randomUUID().toString().substring(0, 8)
        devicePolicyManager.resetPassword(randomPassword, 0)
        
        // 2. Permanent lock
        devicePolicyManager.lockNow()
        
        // 3. Send security alert
        sendSecurityAlert(context, "NUCLEAR LOCK ACTIVATED - Security breach")
        
        // 4. Wipe after 24 hours if still breached
        // devicePolicyManager.wipeData(24 * 60 * 60 * 1000) // After 24 hours
    }

    private fun sendSecurityAlert(context: Context, reason: String) {
        val customerData = SecureStorage.getCustomerData(context)
        val message = """
            🚨 SECURITY ALERT 🚨
            Device: ${customerData?.deviceImei ?: "Unknown"}
            Customer: ${customerData?.customerName ?: "Unknown"}
            Reason: $reason
            Time: ${Date()}
        """.trimIndent()
        
        // Send SMS to dealer (if SMS permission available)
        try {
            val smsManager = context.getSystemService(android.telephony.SmsManager::class.java)
            smsManager.sendTextMessage(
                customerData?.dealerPhone ?: "DEALER_NUMBER",
                null,
                message,
                null,
                null
            )
        } catch (e: Exception) {
            // Silent fail
        }
        
        // Save alert
        SecureStorage.saveSecurityAlert(context, message)
    }

    private fun tryReenableDeviceOwner(context: Context) {
        // Device Owner cannot be disabled normally
        // This is a fallback in case of system issues
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(
                DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                ComponentName(context, DeviceOwnerReceiver::class.java)
            )
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Device Owner access required for EMI security. Device will remain locked."
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        
        context.startActivity(intent)
    }

    private fun restartLockTask(context: Context) {
        // If somehow lock task exits, restart it
        val devicePolicyManager = 
            context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, DeviceOwnerReceiver::class.java)
        
        if (devicePolicyManager.isDeviceOwnerApp(context.packageName)) {
            val activity = context as? android.app.Activity
            activity?.startLockTask()
        }
    }

    // ==================== COMPANION OBJECT ====================

    companion object {
        
        fun isDeviceOwner(context: Context): Boolean {
            val devicePolicyManager = 
                context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            return devicePolicyManager.isDeviceOwnerApp(context.packageName)
        }
        
        fun getDeviceStatus(context: Context): Map<String, Any> {
            val devicePolicyManager = 
                context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val adminComponent = ComponentName(context, DeviceOwnerReceiver::class.java)
            
            val isOwner = devicePolicyManager.isDeviceOwnerApp(context.packageName)
            val isAdmin = devicePolicyManager.isAdminActive(adminComponent)
            
            return mapOf(
                "isDeviceOwner" to isOwner,
                "isDeviceAdmin" to isAdmin,
                "cameraDisabled" to (if (isAdmin) devicePolicyManager.getCameraDisabled(adminComponent) else false),
                "isLocked" to SecureStorage.isDeviceLocked(context),
                "kioskActive" to SecureStorage.isKioskModeActive(context)
            )
        }
        
        fun rebootDevice(context: Context) {
            val devicePolicyManager = 
                context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val adminComponent = ComponentName(context, DeviceOwnerReceiver::class.java)
            
            if (devicePolicyManager.isDeviceOwnerApp(context.packageName)) {
                devicePolicyManager.reboot(adminComponent)
            }
        }
        
        fun wipeDevice(context: Context, hoursDelay: Int = 0) {
            val devicePolicyManager = 
                context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val adminComponent = ComponentName(context, DeviceOwnerReceiver::class.java)
            
            if (devicePolicyManager.isDeviceOwnerApp(context.packageName)) {
                devicePolicyManager.wipeData(hoursDelay * 60 * 60 * 1000)
            }
        }
    }
}