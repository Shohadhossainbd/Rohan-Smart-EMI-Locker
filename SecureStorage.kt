package com.rohan.smartemilocker.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.rohan.smartemilocker.data.models.CustomerData
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Secure encrypted storage for sensitive data
 */
object SecureStorage {

    private const val PREFS_NAME = "rohan_emi_secure"
    private const val KEY_CUSTOMER_DATA = "customer_data"
    private const val KEY_DEVICE_PROVISIONED = "device_provisioned"
    private const val KEY_LAST_CHECK = "last_check"
    private const val KEY_LOCK_STATUS = "lock_status"

    private lateinit var encryptedPrefs: SharedPreferences

    fun initialize(context: Context) {
        try {
            // Create master key
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            // Initialize encrypted preferences
            encryptedPrefs = EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            // Fallback to regular preferences (less secure)
            encryptedPrefs = context.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
        }
    }

    fun saveCustomerData(context: Context, customerData: CustomerData) {
        val gson = Gson()
        val json = gson.toJson(customerData)
        
        encryptedPrefs.edit()
            .putString(KEY_CUSTOMER_DATA, json)
            .apply()
        
        // Also save SIM info
        saveSimInfo(context)
    }

    fun getCustomerData(context: Context): CustomerData? {
        val json = encryptedPrefs.getString(KEY_CUSTOMER_DATA, null) ?: return null
        
        return try {
            val gson = Gson()
            gson.fromJson(json, CustomerData::class.java)
        } catch (e: Exception) {
            null
        }
    }

    fun setDeviceProvisioned(context: Context, provisioned: Boolean) {
        encryptedPrefs.edit()
            .putBoolean(KEY_DEVICE_PROVISIONED, provisioned)
            .apply()
        
        if (provisioned) {
            // Save initial data
            saveInitialProvisioningData(context)
        }
    }

    fun isDeviceProvisioned(context: Context): Boolean {
        return encryptedPrefs.getBoolean(KEY_DEVICE_PROVISIONED, false)
    }

    fun setDeviceLocked(context: Context, locked: Boolean) {
        encryptedPrefs.edit()
            .putBoolean(KEY_LOCK_STATUS, locked)
            .apply()
    }

    fun isDeviceLocked(context: Context): Boolean {
        return encryptedPrefs.getBoolean(KEY_LOCK_STATUS, false)
    }

    fun updatePayment(context: Context, amount: Float, receiptNo: String) {
        val customerData = getCustomerData(context) ?: return
        
        // Update customer data
        val updatedData = customerData.copy(
            remainingAmount = customerData.remainingAmount - amount,
            lastPaymentDate = java.util.Date()
        )
        
        saveCustomerData(context, updatedData)
        
        // Save payment record
        savePaymentRecord(context, amount, receiptNo)
    }

    fun getRemainingAmount(context: Context): Float {
        val customerData = getCustomerData(context)
        return customerData?.remainingAmount ?: 0f
    }

    private fun saveSimInfo(context: Context) {
        try {
            val telephonyManager = 
                context.getSystemService(Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager
            
            val simSerial = telephonyManager.simSerialNumber ?: ""
            val deviceId = telephonyManager.deviceId ?: ""
            val phoneNumber = telephonyManager.line1Number ?: ""
            
            encryptedPrefs.edit()
                .putString("sim_serial", simSerial)
                .putString("device_id", deviceId)
                .putString("phone_number", phoneNumber)
                .apply()
        } catch (e: SecurityException) {
            // Permission not granted
        }
    }

    private fun saveInitialProvisioningData(context: Context) {
        encryptedPrefs.edit()
            .putLong("provisioning_date", System.currentTimeMillis())
            .putLong(KEY_LAST_CHECK, System.currentTimeMillis())
            .putBoolean(KEY_LOCK_STATUS, false)
            .apply()
    }

    private fun savePaymentRecord(context: Context, amount: Float, receiptNo: String) {
        val prefs = context.getSharedPreferences("payment_records", Context.MODE_PRIVATE)
        
        val record = """
            Date: ${java.util.Date()}
            Amount: ₹$amount
            Receipt: $receiptNo
            Balance: ₹${getRemainingAmount(context)}
        """.trimIndent()
        
        prefs.edit()
            .putString("payment_${System.currentTimeMillis()}", record)
            .apply()
    }

    fun getPaymentHistory(context: Context): List<String> {
        val prefs = context.getSharedPreferences("payment_records", Context.MODE_PRIVATE)
        val allEntries = prefs.all
        
        return allEntries.entries
            .filter { it.key.startsWith("payment_") }
            .map { it.value.toString() }
            .sortedDescending()
    }

    fun clearAllData(context: Context) {
        encryptedPrefs.edit().clear().apply()
        
        val regularPrefs = context.getSharedPreferences("RohanEMI", Context.MODE_PRIVATE)
        regularPrefs.edit().clear().apply()
        
        val paymentPrefs = context.getSharedPreferences("payment_records", Context.MODE_PRIVATE)
        paymentPrefs.edit().clear().apply()
    }
}
