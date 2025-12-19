package com.rohan.smartemilocker.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.telephony.SmsMessage
import android.widget.Toast
import com.rohan.smartemilocker.data.SecureStorage
import com.rohan.smartemilocker.data.models.CustomerData
import com.rohan.smartemilocker.lock.LockManager
import com.rohan.smartemilocker.receiver.DeviceOwnerReceiver
import com.rohan.smartemilocker.service.DeviceMonitorService
import com.rohan.smartemilocker.utils.Constants

/**
 * Receives SMS commands from dealer to lock/unlock device
 * Commands format: 
 * - LOCK [SECRET_CODE]
 * - UNLOCK [SECRET_CODE]
 * - STATUS
 * - PAYMENT [AMOUNT] [RECEIPT_NO]
 */
class SmsCommandReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "android.provider.Telephony.SMS_RECEIVED") {
            return
        }

        // Check if device is provisioned
        if (!SecureStorage.isDeviceProvisioned(context)) {
            return
        }

        // Extract SMS
        val bundle = intent.extras ?: return
        val pdus = bundle.get("pdus") as? Array<*> ?: return
        val messages = arrayOfNulls<SmsMessage>(pdus.size)

        for (i in pdus.indices) {
            val pdu = pdus[i] as ByteArray
            messages[i] = SmsMessage.createFromPdu(pdu)
        }

        // Process each SMS
        for (sms in messages) {
            sms?.let { processSms(it, context) }
        }
    }

    private fun processSms(sms: SmsMessage, context: Context) {
        val sender = sms.originatingAddress ?: return
        val message = sms.messageBody ?: return

        // Get customer data
        val customerData = SecureStorage.getCustomerData(context) ?: return

        // Check if sender is dealer
        if (!isDealerNumber(sender, customerData.dealerPhone)) {
            return
        }

        // Parse command
        val command = parseCommand(message)

        when (command.type) {
            CommandType.LOCK -> {
                if (validateSecretCode(command.secretCode, customerData)) {
                    lockDevice(context)
                    sendConfirmationSms(context, sender, "DEVICE_LOCKED")
                }
            }
            
            CommandType.UNLOCK -> {
                if (validateSecretCode(command.secretCode, customerData)) {
                    unlockDevice(context)
                    sendConfirmationSms(context, sender, "DEVICE_UNLOCKED")
                }
            }
            
            CommandType.STATUS -> {
                sendStatusSms(context, sender)
            }
            
            CommandType.PAYMENT -> {
                if (command.amount > 0 && command.receiptNo.isNotBlank()) {
                    recordPayment(context, command.amount, command.receiptNo)
                    sendConfirmationSms(context, sender, "PAYMENT_RECORDED:${command.receiptNo}")
                }
            }
            
            CommandType.RESET -> {
                if (validateSecretCode(command.secretCode, customerData)) {
                    resetDevice(context)
                }
            }
            
            CommandType.UNKNOWN -> {
                // Unknown command
            }
        }
    }

    private fun isDealerNumber(sender: String, dealerPhone: String): Boolean {
        // Normalize phone numbers
        val normalizedSender = sender.replace(Regex("[^0-9]"), "")
        val normalizedDealer = dealerPhone.replace(Regex("[^0-9]"), "")
        
        return normalizedSender.endsWith(normalizedDealer) || 
               normalizedDealer.endsWith(normalizedSender)
    }

    private fun parseCommand(message: String): SmsCommand {
        val parts = message.trim().split(Regex("\\s+"))
        if (parts.isEmpty()) return SmsCommand(CommandType.UNKNOWN)

        return when (parts[0].uppercase()) {
            "LOCK" -> {
                if (parts.size >= 2) {
                    SmsCommand(CommandType.LOCK, secretCode = parts[1])
                } else {
                    SmsCommand(CommandType.UNKNOWN)
                }
            }
            
            "UNLOCK" -> {
                if (parts.size >= 2) {
                    SmsCommand(CommandType.UNLOCK, secretCode = parts[1])
                } else {
                    SmsCommand(CommandType.UNKNOWN)
                }
            }
            
            "STATUS" -> {
                SmsCommand(CommandType.STATUS)
            }
            
            "PAYMENT" -> {
                if (parts.size >= 3) {
                    val amount = parts[1].toFloatOrNull() ?: 0f
                    SmsCommand(CommandType.PAYMENT, amount = amount, receiptNo = parts[2])
                } else {
                    SmsCommand(CommandType.UNKNOWN)
                }
            }
            
            "RESET" -> {
                if (parts.size >= 2) {
                    SmsCommand(CommandType.RESET, secretCode = parts[1])
                } else {
                    SmsCommand(CommandType.UNKNOWN)
                }
            }
            
            else -> SmsCommand(CommandType.UNKNOWN)
        }
    }

    private fun validateSecretCode(code: String, customerData: CustomerData): Boolean {
        // In production, use secure hash comparison
        return code == customerData.secretCode || 
               code == customerData.activationCode
    }

    private fun lockDevice(context: Context) {
        LockManager.lockDevice(context)
        
        // Show notification
        Toast.makeText(context, "Device locked remotely", Toast.LENGTH_LONG).show()
    }

    private fun unlockDevice(context: Context) {
        LockManager.unlockDevice(context)
        
        // Show notification
        Toast.makeText(context, "Device unlocked remotely", Toast.LENGTH_LONG).show()
    }

    private fun sendConfirmationSms(context: Context, toNumber: String, message: String) {
        try {
            val smsManager = android.telephony.SmsManager.getDefault()
            smsManager.sendTextMessage(
                toNumber,
                null,
                message,
                null,
                null
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun sendStatusSms(context: Context, toNumber: String) {
        val customerData = SecureStorage.getCustomerData(context) ?: return
        
        val status = StringBuilder()
        status.append("STATUS_REPORT\n")
        status.append("Customer: ${customerData.customerName}\n")
        status.append("Device: ${customerData.deviceImei}\n")
        status.append("Remaining: ₹${customerData.remainingAmount}\n")
        status.append("Next Due: ${customerData.nextInstallmentDate}\n")
        status.append("Is Locked: ${LockManager.isDeviceLocked(context)}\n")
        status.append("Last Update: ${java.util.Date()}")
        
        sendConfirmationSms(context, toNumber, status.toString())
    }

    private fun recordPayment(context: Context, amount: Float, receiptNo: String) {
        // Update payment record
        val prefs = context.getSharedPreferences("RohanEMI", Context.MODE_PRIVATE)
        
        // Get current values
        val paid = prefs.getFloat("total_paid", 0f)
        val remaining = prefs.getFloat("remaining_amount", 0f)
        
        // Update
        prefs.edit()
            .putFloat("total_paid", paid + amount)
            .putFloat("remaining_amount", remaining - amount)
            .putString("last_payment_receipt", receiptNo)
            .putLong("last_payment_date", System.currentTimeMillis())
            .apply()
        
        // Check if device should be unlocked
        if ((remaining - amount) <= 0) {
            unlockDevice(context)
        }
    }

    private fun resetDevice(context: Context) {
        // Wipe all data and remove Device Owner
        DeviceOwnerReceiver.wipeDevice(context)
    }

    data class SmsCommand(
        val type: CommandType,
        val secretCode: String = "",
        val amount: Float = 0f,
        val receiptNo: String = ""
    )

    enum class CommandType {
        LOCK, UNLOCK, STATUS, PAYMENT, RESET, UNKNOWN
    }
}
