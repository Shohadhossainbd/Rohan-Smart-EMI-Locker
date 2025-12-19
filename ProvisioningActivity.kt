package com.rohan.smartemilocker.provisioning

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.zxing.integration.android.IntentIntegrator
import com.rohan.smartemilocker.R
import com.rohan.smartemilocker.data.SecureStorage
import com.rohan.smartemilocker.data.models.CustomerData
import com.rohan.smartemilocker.lock.LockScreenActivity
import com.rohan.smartemilocker.receiver.DeviceOwnerReceiver
import com.rohan.smartemilocker.service.DeviceMonitorService
import com.rohan.smartemilocker.utils.Constants

class ProvisioningActivity : AppCompatActivity() {
    
    private lateinit var btnScanQR: Button
    private lateinit var tvInstruction: TextView
    
    companion object {
        private const val PERMISSION_REQUEST_CODE = 100
        private const val OVERLAY_PERMISSION_REQUEST = 101
        private const val BATTERY_OPTIMIZATION_REQUEST = 102
        private const val DEVICE_ADMIN_REQUEST_CODE = 103
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_provisioning)
        
        btnScanQR = findViewById(R.id.btnScanQR)
        tvInstruction = findViewById(R.id.tvInstruction)
        
        // Check if already provisioned
        if (SecureStorage.isDeviceProvisioned(this)) {
            // Already provisioned, go to lock screen
            startActivity(Intent(this, LockScreenActivity::class.java))
            finish()
            return
        }
        
        btnScanQR.setOnClickListener {
            checkAllPermissions()
        }
        
        // Show provisioning instructions
        tvInstruction.text = """
            1. This device is being financed through Rohan Smart EMI
            2. Scan the QR code provided by your dealer
            3. The app will configure your device for EMI payments
            4. Make timely payments to keep your device unlocked
            5. Contact your dealer for any issues
        """.trimIndent()
        
        // Auto-check permissions on start
        checkAllPermissions()
    }
    
    private fun checkAllPermissions() {
        val permissions = mutableListOf<String>()
        
        // Camera permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) 
            != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.CAMERA)
        }
        
        // SMS permissions (for future SMS commands)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) 
            != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.RECEIVE_SMS)
        }
        
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) 
            != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.READ_SMS)
        }
        
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) 
            != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.SEND_SMS)
        }
        
        // Phone state permission (for IMEI)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) 
            != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.READ_PHONE_STATE)
        }
        
        // Check overlay permission (for kiosk mode)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.canDrawOverlays(this)) {
                requestOverlayPermission()
                return
            }
        }
        
        // Check battery optimization
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            checkBatteryOptimization()
        }
        
        if (permissions.isNotEmpty()) {
            // Request all permissions at once
            ActivityCompat.requestPermissions(
                this,
                permissions.toTypedArray(),
                PERMISSION_REQUEST_CODE
            )
        } else {
            // All permissions granted, check for overlay
            checkOverlayPermissionAndStart()
        }
    }
    
    private fun checkOverlayPermissionAndStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.canDrawOverlays(this)) {
                requestOverlayPermission()
            } else {
                // All permissions granted, ready to scan
                startQRScanner()
            }
        } else {
            // Android below 6.0, no overlay permission needed
            startQRScanner()
        }
    }
    
    private fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            intent.data = android.net.Uri.parse("package:$packageName")
            startActivityForResult(intent, OVERLAY_PERMISSION_REQUEST)
        }
    }
    
    private fun checkBatteryOptimization() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(POWER_SERVICE) as android.os.PowerManager
            if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
                showBatteryOptimizationDialog()
            }
        }
    }
    
    private fun showBatteryOptimizationDialog() {
        AlertDialog.Builder(this)
            .setTitle("Battery Optimization")
            .setMessage("For EMI Locker to work properly, please disable battery optimization for this app.")
            .setPositiveButton("Disable Now") { _, _ ->
                requestBatteryOptimizationDisable()
            }
            .setNegativeButton("Later") { _, _ ->
                // Continue anyway
                startQRScanner()
            }
            .show()
    }
    
    private fun requestBatteryOptimizationDisable() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            intent.data = android.net.Uri.parse("package:$packageName")
            startActivityForResult(intent, BATTERY_OPTIMIZATION_REQUEST)
        }
    }
    
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        
        when (requestCode) {
            PERMISSION_REQUEST_CODE -> {
                // Check if all permissions were granted
                val allGranted = grantResults.all { it == PackageManager.PERMISSION_GRANTED }
                
                if (allGranted) {
                    // Check overlay permission
                    checkOverlayPermissionAndStart()
                } else {
                    // Some permissions denied
                    showPermissionDeniedDialog()
                }
            }
        }
    }
    
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        
        when (requestCode) {
            OVERLAY_PERMISSION_REQUEST -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    if (Settings.canDrawOverlays(this)) {
                        startQRScanner()
                    } else {
                        Toast.makeText(this, "Overlay permission required for kiosk mode", Toast.LENGTH_LONG).show()
                    }
                }
            }
            
            BATTERY_OPTIMIZATION_REQUEST -> {
                // Continue regardless of result
                startQRScanner()
            }
            
            DEVICE_ADMIN_REQUEST_CODE -> {
                // Handle Device Admin activation result
                handleDeviceAdminResult()
            }
            
            else -> {
                // Handle QR scanner result
                val result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
                if (result != null) {
                    if (result.contents != null) {
                        processQRCode(result.contents)
                    } else {
                        Toast.makeText(this, "Scan cancelled", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
    
    private fun handleDeviceAdminResult() {
        val devicePolicyManager = getSystemService(DevicePolicyManager::class.java)
        val adminComponent = ComponentName(this, DeviceOwnerReceiver::class.java)
        
        if (devicePolicyManager.isAdminActive(adminComponent)) {
            // Device Admin enabled successfully
            SecureStorage.setDeviceProvisioned(this, true)
            DeviceMonitorService.startService(this)
            showSuccessDialog()
        } else {
            Toast.makeText(this, "Device Admin activation failed or was cancelled", Toast.LENGTH_LONG).show()
        }
    }
    
    private fun showPermissionDeniedDialog() {
        AlertDialog.Builder(this)
            .setTitle("Permissions Required")
            .setMessage("""
                This app requires the following permissions to function properly:
                
                • Camera - To scan QR code
                • SMS - To receive lock/unlock commands
                • Phone - To get device IMEI
                • Overlay - For kiosk mode
                
                Please grant all permissions to continue.
            """.trimIndent())
            .setPositiveButton("Grant Permissions") { _, _ ->
                checkAllPermissions()
            }
            .setNegativeButton("Exit") { _, _ ->
                finish()
            }
            .setCancelable(false)
            .show()
    }
    
    private fun startQRScanner() {
        val integrator = IntentIntegrator(this)
        integrator.setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
        integrator.setPrompt("Scan dealer's QR code")
        integrator.setCameraId(0)
        integrator.setBeepEnabled(true)
        integrator.setBarcodeImageEnabled(false)
        integrator.setOrientationLocked(true)
        integrator.initiateScan()
    }
    
    private fun processQRCode(qrData: String) {
        try {
            // Parse QR data (encrypted JSON)
            val customerData = DeviceProvisioner.parseQRData(qrData, this)
            
            // Show confirmation dialog
            showConfirmationDialog(customerData)
        } catch (e: Exception) {
            Toast.makeText(this, "Invalid QR code: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    
    private fun showConfirmationDialog(customerData: CustomerData) {
        val message = """
            Customer: ${customerData.customerName}
            Phone: ${customerData.customerPhone}
            Device IMEI: ${customerData.deviceImei}
            Device Model: ${customerData.deviceModel ?: "Unknown"}
            
            Total Amount: ₹${customerData.totalAmount}
            Down Payment: ₹${customerData.downPayment}
            EMI: ₹${customerData.installmentAmount} ${customerData.installmentType}
            First Payment: ${customerData.firstInstallmentDate}
            Total Installments: ${customerData.installmentCount}
            
            Dealer: ${customerData.dealerName}
            Dealer Contact: ${customerData.dealerPhone}
            
            By accepting, you agree:
            1. Device will lock if payments are missed
            2. Dealer can lock/unlock device remotely
            3. App requires Device Administrator privileges
            4. Make timely payments to keep device unlocked
        """.trimIndent()
        
        AlertDialog.Builder(this)
            .setTitle("Confirm EMI Setup")
            .setMessage(message)
            .setPositiveButton("Accept & Continue") { _, _ ->
                proceedWithProvisioning(customerData)
            }
            .setNegativeButton("Cancel", null)
            .setCancelable(false)
            .show()
    }
    
    private fun proceedWithProvisioning(customerData: CustomerData) {
        try {
            // Save customer data
            SecureStorage.saveCustomerData(this, customerData)
            
            // Activate Device Admin (not Device Owner for now)
            activateDeviceAdmin()
            
        } catch (e: Exception) {
            Toast.makeText(this, "Setup failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    
    private fun activateDeviceAdmin() {
        val devicePolicyManager = getSystemService(DevicePolicyManager::class.java)
        val adminComponent = ComponentName(this, DeviceOwnerReceiver::class.java)
        
        if (devicePolicyManager.isAdminActive(adminComponent)) {
            // Already activated
            SecureStorage.setDeviceProvisioned(this, true)
            DeviceMonitorService.startService(this)
            showSuccessDialog()
            return
        }
        
        // Request Device Admin activation
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
        intent.putExtra(
            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
            """
            Rohan Smart EMI Locker needs Device Administrator permission to:
            
            1. Lock device when EMI payments are overdue
            2. Prevent unauthorized uninstallation
            3. Enable kiosk mode for security
            4. Receive remote lock/unlock commands
            
            This is required for the EMI financing system to work properly.
            """.trimIndent()
        )
        
        startActivityForResult(intent, DEVICE_ADMIN_REQUEST_CODE)
    }
    
    private fun showSuccessDialog() {
        AlertDialog.Builder(this)
            .setTitle("Setup Complete!")
            .setMessage("""
                ✅ Device successfully configured for EMI payments.
                
                IMPORTANT INFORMATION:
                
                • Your device is now under EMI agreement
                • Make payments before due date to avoid locking
                • Device will automatically lock if payment is overdue
                • Dealer can lock/unlock device remotely via SMS
                • Contact your dealer for any issues
                
                Your device will now show the EMI status screen.
            """.trimIndent())
            .setPositiveButton("OK") { _, _ ->
                // Go to lock screen
                val intent = Intent(this, LockScreenActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                finish()
            }
            .setCancelable(false)
            .show()
    }
}