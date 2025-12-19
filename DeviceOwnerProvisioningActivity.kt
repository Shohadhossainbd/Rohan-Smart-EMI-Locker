package com.rohan.smartemilocker.provisioning

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.rohan.smartemilocker.R
import com.rohan.smartemilocker.admin.DeviceOwnerReceiver
import com.rohan.smartemilocker.data.SecureStorage
import com.rohan.smartemilocker.lock.LockScreenActivity

class DeviceOwnerProvisioningActivity : AppCompatActivity() {
    
    companion object {
        const val PROVISIONING_REQUEST_CODE = 1001
        const val QR_SCAN_REQUEST_CODE = 1002
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_provisioning)
        
        // Check if already Device Owner
        val devicePolicyManager = getSystemService(DevicePolicyManager::class.java)
        if (devicePolicyManager.isDeviceOwnerApp(packageName)) {
            // Already Device Owner, go to lock screen
            startLockScreen()
            return
        }
        
        // Check if provisioning intent
        if (intent?.action == DevicePolicyManager.ACTION_PROVISION_MANAGED_DEVICE) {
            handleProvisioningIntent(intent)
        } else {
            // Show legal agreement first
            showLegalAgreement()
        }
    }
    
    private fun showLegalAgreement() {
        AlertDialog.Builder(this)
            .setTitle("⚠️ LEGAL AGREEMENT REQUIRED ⚠️")
            .setMessage("""
                DEVICE OWNER ACTIVATION
                
                By proceeding, you grant FULL CONTROL of this device to:
                • Rohan Smart EMI System
                • Authorized dealers
                • Retail partners
                
                PERMANENT RESTRICTIONS:
                ✅ App cannot be uninstalled
                ✅ Factory reset will not remove app
                ✅ USB flashing blocked
                ✅ Developer options disabled
                ✅ Bootloader locked
                
                LEGAL TERMS:
                1. Device is under EMI financing contract
                2. Dealer retains control until final payment
                3. Non-payment = Permanent device lock
                4. Tampering = Device wipe + legal action
                
                I agree to all terms and conditions.
            """.trimIndent())
            .setPositiveButton("✅ I AGREE - ACTIVATE") { _, _ ->
                showProvisioningOptions()
            }
            .setNegativeButton("❌ DECLINE - EXIT") { _, _ ->
                finish()
            }
            .setCancelable(false)
            .show()
    }
    
    private fun showProvisioningOptions() {
        val options = arrayOf(
            "QR Code Setup (Recommended)",
            "NFC Provisioning",
            "ADB Command (Dealer Only)",
            "Wi-Fi Direct"
        )
        
        AlertDialog.Builder(this)
            .setTitle("Select Setup Method")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> startQRProvisioning()
                    1 -> startNFCProvisioning()
                    2 -> showAdbInstructions()
                    3 -> startWifiDirectProvisioning()
                }
            }
            .setNegativeButton("Cancel") { _, _ ->
                finish()
            }
            .show()
    }
    
    private fun startQRProvisioning() {
        // Show QR scanner
        val intent = Intent(this, QrScanActivity::class.java)
        startActivityForResult(intent, QR_SCAN_REQUEST_CODE)
    }
    
    private fun startNFCProvisioning() {
        val intent = Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_DEVICE).apply {
            putExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME,
                ComponentName(this@DeviceOwnerProvisioningActivity, DeviceOwnerReceiver::class.java)
            )
            // NFC provisioning extras
            putExtra(DevicePolicyManager.EXTRA_PROVISIONING_MODE, 
                DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE)
        }
        
        if (intent.resolveActivity(packageManager) != null) {
            startActivityForResult(intent, PROVISIONING_REQUEST_CODE)
        } else {
            Toast.makeText(this, "NFC provisioning not supported", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun showAdbInstructions() {
        val adbCommands = """
            🔧 DEALER ADMIN COMMANDS 🔧
            
            Prerequisites:
            1. Enable Developer Options
            2. Enable USB Debugging
            3. Connect to computer via USB
            
            Commands:
            ---------------------------------
            # Set as Device Owner
            adb shell dpm set-device-owner \
                ${packageName}/${DeviceOwnerReceiver::class.java.name}
            
            # Set as Profile Owner
            adb shell dpm set-profile-owner \
                ${packageName}/${DeviceOwnerReceiver::class.java.name}
            
            # Force provisioning
            adb shell am start \
                -a android.app.action.PROVISION_MANAGED_DEVICE \
                --es device_admin \
                ${packageName}/${DeviceOwnerReceiver::class.java.name}
            
            Note: Device will reboot after activation.
        """.trimIndent()
        
        AlertDialog.Builder(this)
            .setTitle("ADB Provisioning (Dealer Only)")
            .setMessage(adbCommands)
            .setPositiveButton("Run ADB Setup") { _, _ ->
                executeAdbProvisioning()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    
    private fun executeAdbProvisioning() {
        // Silent ADB provisioning
        val intent = Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_DEVICE).apply {
            putExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME,
                ComponentName(this@DeviceOwnerProvisioningActivity, DeviceOwnerReceiver::class.java)
            )
            // Skip all user screens
            putExtra(DevicePolicyManager.EXTRA_PROVISIONING_SKIP_USER_SETUP, true)
            putExtra(DevicePolicyManager.EXTRA_PROVISIONING_SKIP_EDUCATION_SCREENS, true)
            putExtra(DevicePolicyManager.EXTRA_PROVISIONING_SKIP_ENCRYPTION, true)
        }
        
        startActivityForResult(intent, PROVISIONING_REQUEST_CODE)
    }
    
    private fun startWifiDirectProvisioning() {
        Toast.makeText(this, "Wi-Fi Direct provisioning coming soon", Toast.LENGTH_SHORT).show()
        // Implement Wi-Fi Direct provisioning
    }
    
    private fun handleProvisioningIntent(intent: Intent) {
        // Handle incoming provisioning intent
        val component = intent.getParcelableExtra<ComponentName>(
            DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME)
        
        if (component != null && component.className == DeviceOwnerReceiver::class.java.name) {
            // Valid provisioning intent
            startActivityForResult(intent, PROVISIONING_REQUEST_CODE)
        } else {
            Toast.makeText(this, "Invalid provisioning intent", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
    
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        
        when (requestCode) {
            PROVISIONING_REQUEST_CODE -> {
                if (resultCode == Activity.RESULT_OK) {
                    // Device Owner activated successfully
                    onProvisioningSuccess()
                } else {
                    Toast.makeText(this, "Provisioning failed", Toast.LENGTH_LONG).show()
                    finish()
                }
            }
            
            QR_SCAN_REQUEST_CODE -> {
                if (resultCode == Activity.RESULT_OK) {
                    val qrData = data?.getStringExtra("QR_DATA")
                    qrData?.let { processQRData(it) }
                }
            }
        }
    }
    
    private fun processQRData(qrData: String) {
        try {
            // Parse QR data (encrypted provisioning data)
            // Format: {"customer_id":"...","dealer_id":"...","token":"..."}
            
            // For now, start Device Owner provisioning
            executeAdbProvisioning()
            
        } catch (e: Exception) {
            Toast.makeText(this, "Invalid QR code: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    
    private fun onProvisioningSuccess() {
        Toast.makeText(this, "✅ Device Owner Activated Successfully!", Toast.LENGTH_LONG).show()
        
        // Save provisioning status
        SecureStorage.setDeviceProvisioned(this, true)
        SecureStorage.setDeviceOwnerEnabled(this, true)
        
        // Start lock screen
        startLockScreen()
    }
    
    private fun startLockScreen() {
        val intent = Intent(this, LockScreenActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
        finish()
    }
}