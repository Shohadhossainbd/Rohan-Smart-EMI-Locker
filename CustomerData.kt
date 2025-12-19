
package com.rohan.smartemilocker.data.models

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import java.util.*

@Parcelize
data class CustomerData(
    // Customer Information
    val customerId: String,
    val customerName: String,
    val customerPhone: String,
    val customerAddress: String? = null,
    
    // Device Information
    val deviceImei: String,
    val deviceModel: String? = null,
    val devicePrice: Float,
    
    // Dealer Information
    val dealerId: String,
    val dealerName: String,
    val dealerPhone: String,
    val dealerAddress: String? = null,
    
    // Payment Information
    val downPayment: Float,
    val totalAmount: Float,
    val remainingAmount: Float,
    val installmentType: InstallmentType, // MONTHLY, WEEKLY, DAILY
    val installmentAmount: Float,
    val installmentCount: Int,
    val currentInstallment: Int = 1,
    
    // Dates
    val purchaseDate: Date,
    val firstInstallmentDate: Date,
    val nextInstallmentDate: Date,
    
    // Status
    val isActive: Boolean = true,
    val isLocked: Boolean = false,
    val lastPaymentDate: Date? = null,
    
    // Security
    val activationCode: String,
    val secretKey: String
) : Parcelable {
    
    fun getTotalDue(): Float {
        val missedInstallments = calculateMissedInstallments()
        return missedInstallments * installmentAmount
    }
    
    fun calculateMissedInstallments(): Int {
        val now = Calendar.getInstance().time
        val diff = now.time - nextInstallmentDate.time
        val daysMissed = diff / (1000 * 60 * 60 * 24)
        
        return when (installmentType) {
            InstallmentType.DAILY -> daysMissed.toInt()
            InstallmentType.WEEKLY -> (daysMissed / 7).toInt()
            InstallmentType.MONTHLY -> (daysMissed / 30).toInt()
        }.coerceAtLeast(0)
    }
    
    fun shouldLockDevice(): Boolean {
        return calculateMissedInstallments() > 0
    }
}

@Parcelize
enum class InstallmentType : Parcelable {
    DAILY, WEEKLY, MONTHLY
}
