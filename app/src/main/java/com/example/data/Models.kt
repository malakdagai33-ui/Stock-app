package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole(val displayName: String) {
    SUPER_ADMIN("Super Admin"),
    ADMIN("Admin"),
    CASHIER("Cashier"),
    STOCK_MANAGER("Stock Manager");

    companion object {
        fun safeValueOf(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: CASHIER
    }
}

enum class AppPermission {
    POS_SALE,
    CUSTOM_PRICE,
    STOCK_IN,
    MANAGE_PRODUCTS,
    MANAGE_CUSTOMERS,
    MANAGE_SUPPLIERS,
    VIEW_FINANCE,
    VIEW_REPORTS,
    MANAGE_EXPENSES,
    CANCEL_TRANSACTIONS,
    MANAGE_ROLES;

    companion object {
        fun defaultForRole(role: UserRole): Set<AppPermission> = when (role) {
            UserRole.SUPER_ADMIN -> entries.toSet()
            UserRole.ADMIN -> entries.toSet() - MANAGE_ROLES
            UserRole.CASHIER -> setOf(POS_SALE, MANAGE_CUSTOMERS)
            UserRole.STOCK_MANAGER -> setOf(STOCK_IN, MANAGE_PRODUCTS, MANAGE_SUPPLIERS)
        }
    }
}

enum class PaymentMethod {
    CASH, CREDIT, PARTIAL;

    companion object {
        fun safeValueOf(raw: String?): PaymentMethod =
            entries.firstOrNull { it.name == raw } ?: CASH
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class Shop(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "SmartStock Shop",
    val defaultCurrency: String = "AFN",
    val usdToAfnRate: Double = 70.0,
    val lowStockDefaultThreshold: Long = 10L,
    val memberUids: List<String> = emptyList(),
    val lastBackupAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StaffMember(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val userUid: String = "",
    val name: String = "",
    val email: String = "",
    val role: String = UserRole.CASHIER.name,
    val permissions: List<String> = emptyList(),
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val sku: String = "",
    val category: String = "General",
    val unit: String = "Piece",
    val purchasePriceAfn: Double = 0.0,
    val sellingPriceAfn: Double = 0.0,
    val currency: String = "AFN",
    val stockQty: Double = 0.0,
    val minStockAlert: Double = 5.0,
    val damagedQty: Double = 0.0,
    val expiredQty: Double = 0.0,
    val imageUri: String? = null,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Supplier(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val balanceAfn: Double = 0.0,
    val balanceUsd: Double = 0.0,
    val totalPurchasedAfn: Double = 0.0,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Customer(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val previousBalanceAfn: Double = 0.0,
    val balanceAfn: Double = 0.0,
    val balanceUsd: Double = 0.0,
    val totalSpentAfn: Double = 0.0,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StockEntryItem(
    val productId: String = "",
    val productName: String = "",
    val sku: String = "",
    val unit: String = "Piece",
    val qty: Double = 0.0,
    val purchaseRate: Double = 0.0,
    val lineTotal: Double = 0.0
)

@Keep
@IgnoreExtraProperties
data class StockEntry(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val invoiceNumber: String = "",
    val clientRequestId: String = "",
    val supplierId: String = "",
    val supplierName: String = "",
    val purchaseDateMillis: Long = 0L,
    val currency: String = "AFN",
    val exchangeRate: Double = 70.0,
    val items: List<Map<String, Any>> = emptyList(),
    val subtotal: Double = 0.0,
    val discount: Double = 0.0,
    val additionalExpenses: Double = 0.0,
    val grandTotal: Double = 0.0,
    val paidAmount: Double = 0.0,
    val remainingBalance: Double = 0.0,
    val status: String = "CONFIRMED",
    val notes: String? = null,
    val createdByUid: String = "",
    val createdByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedItems(): List<StockEntryItem> = items.map { map ->
        StockEntryItem(
            productId = map["productId"] as? String ?: "",
            productName = map["productName"] as? String ?: "",
            sku = map["sku"] as? String ?: "",
            unit = map["unit"] as? String ?: "Piece",
            qty = (map["qty"] as? Number)?.toDouble() ?: 0.0,
            purchaseRate = (map["purchaseRate"] as? Number)?.toDouble() ?: 0.0,
            lineTotal = (map["lineTotal"] as? Number)?.toDouble() ?: 0.0
        )
    }
}

@Keep
@IgnoreExtraProperties
data class SaleItem(
    val productId: String = "",
    val productName: String = "",
    val sku: String = "",
    val unit: String = "Piece",
    val qty: Double = 1.0,
    val unitPrice: Double = 0.0,
    val costPrice: Double = 0.0,
    val discount: Double = 0.0,
    val lineTotal: Double = 0.0
)

@Keep
@IgnoreExtraProperties
data class Sale(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val invoiceNumber: String = "",
    val clientRequestId: String = "",
    val customerId: String? = null,
    val customerName: String = "",
    val currency: String = "AFN",
    val exchangeRate: Double = 70.0,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val items: List<Map<String, Any>> = emptyList(),
    val subtotal: Double = 0.0,
    val itemDiscountsTotal: Double = 0.0,
    val invoiceDiscount: Double = 0.0,
    val grandTotal: Double = 0.0,
    val paidAmount: Double = 0.0,
    val remainingBalance: Double = 0.0,
    val estimatedProfitAfn: Double = 0.0,
    val status: String = "CONFIRMED",
    val notes: String? = null,
    val createdByUid: String = "",
    val createdByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedItems(): List<SaleItem> = items.map { map ->
        SaleItem(
            productId = map["productId"] as? String ?: "",
            productName = map["productName"] as? String ?: "",
            sku = map["sku"] as? String ?: "",
            unit = map["unit"] as? String ?: "Piece",
            qty = (map["qty"] as? Number)?.toDouble() ?: 0.0,
            unitPrice = (map["unitPrice"] as? Number)?.toDouble() ?: 0.0,
            costPrice = (map["costPrice"] as? Number)?.toDouble() ?: 0.0,
            discount = (map["discount"] as? Number)?.toDouble() ?: 0.0,
            lineTotal = (map["lineTotal"] as? Number)?.toDouble() ?: 0.0
        )
    }
}

@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val entryType: String = "",
    val partyType: String = "",
    val partyId: String? = null,
    val partyName: String = "",
    val referenceId: String? = null,
    val referenceNumber: String = "",
    val currency: String = "AFN",
    val amount: Double = 0.0,
    val amountAfn: Double = 0.0,
    val direction: String = "IN",
    val notes: String? = null,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StockMovement(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val productId: String = "",
    val productName: String = "",
    val movementType: String = "",
    val qtyDelta: Double = 0.0,
    val qtyAfter: Double = 0.0,
    val referenceId: String? = null,
    val referenceNumber: String = "",
    val reason: String? = null,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val category: String = "General",
    val amount: Double = 0.0,
    val currency: String = "AFN",
    val amountAfn: Double = 0.0,
    val expenseDateMillis: Long = 0L,
    val description: String = "",
    val status: String = "ACTIVE",
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val actorUid: String = "",
    val actorName: String = "",
    val actorRole: String = "",
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
