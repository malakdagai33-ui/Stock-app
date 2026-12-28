package com.example.data

import com.example.core.Formatters
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class StockEntryLineInput(
    val productId: String,
    val qty: Double,
    val purchaseRate: Double
)

data class SaleLineInput(
    val productId: String,
    val qty: Double,
    val unitPrice: Double,
    val itemDiscount: Double
)

class SmartStockTxRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUid(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before writing.")

    private fun shopRef(shopId: String) = db.collection("shops").document(shopId)

    @Suppress("UNCHECKED_CAST")
    private fun memberUidsOf(shopSnap: com.google.firebase.firestore.DocumentSnapshot, shopId: String): List<String> {
        val raw = shopSnap.get("memberUids") as? List<*>
        val list = raw?.mapNotNull { it as? String }?.filter { it.isNotBlank() } ?: emptyList()
        return if (list.contains(shopId)) list else (listOf(shopId) + list).distinct().take(20)
    }

    private fun appendAuditLog(
        tx: Transaction,
        shopId: String,
        memberUids: List<String>,
        actorUid: String,
        actorName: String,
        actorRole: String,
        action: String,
        entityType: String,
        entityId: String,
        summary: String
    ) {
        val logRef = shopRef(shopId).collection("audit_logs").document()
        tx.set(
            logRef,
            mapOf(
                "ownerId" to shopId,
                "memberUids" to memberUids,
                "actorUid" to actorUid,
                "actorName" to actorName.ifBlank { "User" }.take(100),
                "actorRole" to actorRole.take(40),
                "action" to action.take(60),
                "entityType" to entityType.take(40),
                "entityId" to entityId.take(128),
                "summary" to summary.take(300),
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
    }

    suspend fun saveProduct(
        shopId: String,
        existingId: String?,
        name: String,
        sku: String,
        category: String,
        unit: String,
        purchasePriceAfn: Double,
        sellingPriceAfn: Double,
        currency: String,
        initialStockQty: Double,
        minStockAlert: Double,
        imageUri: String?,
        active: Boolean,
        actorName: String,
        actorRole: String
    ): Result<String> {
        val cleanName = name.trim().take(120)
        val cleanSku = sku.trim().take(64)
        val path = "shops/$shopId/products"
        return try {
            require(cleanName.isNotEmpty()) { "Product name is required" }
            require(cleanSku.isNotEmpty()) { "Barcode / SKU is required" }
            require(purchasePriceAfn >= 0.0 && sellingPriceAfn >= 0.0) { "Prices cannot be negative" }
            require(initialStockQty >= 0.0 && minStockAlert >= 0.0) { "Stock quantities cannot be negative" }
            val uid = requireUid()
            val productId = existingId?.takeIf { it.isNotBlank() } ?: db.collection("tmp").document().id
            db.runTransaction { tx ->
                val shopSnap = tx.get(shopRef(shopId))
                val members = memberUidsOf(shopSnap, shopId)
                val prodRef = shopRef(shopId).collection("products").document(productId)
                if (existingId.isNullOrBlank()) {
                    val payload = mapOf(
                        "ownerId" to shopId,
                        "memberUids" to members,
                        "name" to cleanName,
                        "sku" to cleanSku,
                        "category" to category.trim().ifBlank { "General" }.take(60),
                        "unit" to unit.trim().ifBlank { "Piece" }.take(30),
                        "purchasePriceAfn" to purchasePriceAfn,
                        "sellingPriceAfn" to sellingPriceAfn,
                        "currency" to currency,
                        "stockQty" to initialStockQty,
                        "minStockAlert" to minStockAlert,
                        "damagedQty" to 0.0,
                        "expiredQty" to 0.0,
                        "imageUri" to imageUri?.takeIf { it.isNotBlank() }?.take(500),
                        "active" to active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }
                    tx.set(prodRef, payload)
                    appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "CREATE_PRODUCT", "PRODUCT", productId, "Created $cleanName ($cleanSku)")
                } else {
                    val updates = mutableMapOf<String, Any>(
                        "name" to cleanName,
                        "sku" to cleanSku,
                        "category" to category.trim().ifBlank { "General" }.take(60),
                        "unit" to unit.trim().ifBlank { "Piece" }.take(30),
                        "purchasePriceAfn" to purchasePriceAfn,
                        "sellingPriceAfn" to sellingPriceAfn,
                        "currency" to currency,
                        "minStockAlert" to minStockAlert,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (!imageUri.isNullOrBlank()) {
                        updates["imageUri"] = imageUri.take(500)
                    }
                    tx.update(prodRef, updates)
                    appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "UPDATE_PRODUCT", "PRODUCT", productId, "Updated $cleanName")
                }
            }.await()
            Result.success(productId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleProductActive(
        shopId: String,
        productId: String,
        active: Boolean,
        productName: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.UPDATE, "shops/$shopId/products/$productId") {
        val uid = requireUid()
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val prodRef = shopRef(shopId).collection("products").document(productId)
            tx.update(prodRef, mapOf("active" to active, "updatedAt" to FieldValue.serverTimestamp()))
            val verb = if (active) "REACTIVATE_PRODUCT" else "DEACTIVATE_PRODUCT"
            appendAuditLog(tx, shopId, members, uid, actorName, actorRole, verb, "PRODUCT", productId, "$verb: $productName")
        }.await()
    }

    suspend fun saveSupplier(
        shopId: String,
        existingId: String?,
        name: String,
        phone: String,
        address: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.WRITE, "shops/$shopId/suppliers") {
        val cleanName = name.trim().take(100)
        require(cleanName.isNotEmpty()) { "Supplier name is required" }
        val uid = requireUid()
        val id = existingId?.takeIf { it.isNotBlank() } ?: db.collection("tmp").document().id
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val ref = shopRef(shopId).collection("suppliers").document(id)
            if (existingId.isNullOrBlank()) {
                tx.set(
                    ref,
                    mapOf(
                        "ownerId" to shopId,
                        "memberUids" to members,
                        "name" to cleanName,
                        "phone" to phone.trim().take(40),
                        "address" to address.trim().take(200),
                        "balanceAfn" to 0.0,
                        "balanceUsd" to 0.0,
                        "totalPurchasedAfn" to 0.0,
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "CREATE_SUPPLIER", "SUPPLIER", id, "Added supplier $cleanName")
            } else {
                tx.update(
                    ref,
                    mapOf(
                        "name" to cleanName,
                        "phone" to phone.trim().take(40),
                        "address" to address.trim().take(200),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "UPDATE_SUPPLIER", "SUPPLIER", id, "Updated supplier $cleanName")
            }
        }.await()
    }

    suspend fun saveCustomer(
        shopId: String,
        existingId: String?,
        name: String,
        phone: String,
        address: String,
        previousBalanceAfn: Double,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.WRITE, "shops/$shopId/customers") {
        val cleanName = name.trim().take(100)
        require(cleanName.isNotEmpty()) { "Customer name is required" }
        val uid = requireUid()
        val id = existingId?.takeIf { it.isNotBlank() } ?: db.collection("tmp").document().id
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val ref = shopRef(shopId).collection("customers").document(id)
            if (existingId.isNullOrBlank()) {
                tx.set(
                    ref,
                    mapOf(
                        "ownerId" to shopId,
                        "memberUids" to members,
                        "name" to cleanName,
                        "phone" to phone.trim().take(40),
                        "address" to address.trim().take(200),
                        "previousBalanceAfn" to previousBalanceAfn,
                        "balanceAfn" to previousBalanceAfn,
                        "balanceUsd" to 0.0,
                        "totalSpentAfn" to 0.0,
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "CREATE_CUSTOMER", "CUSTOMER", id, "Added customer $cleanName")
            } else {
                tx.update(
                    ref,
                    mapOf(
                        "name" to cleanName,
                        "phone" to phone.trim().take(40),
                        "address" to address.trim().take(200),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "UPDATE_CUSTOMER", "CUSTOMER", id, "Updated customer $cleanName")
            }
        }.await()
    }

    suspend fun confirmStockEntry(
        shopId: String,
        clientRequestId: String,
        supplierId: String,
        invoiceNumber: String,
        purchaseDateMillis: Long,
        currency: String,
        exchangeRate: Double,
        lines: List<StockEntryLineInput>,
        discount: Double,
        additionalExpenses: Double,
        paidAmount: Double,
        notes: String?,
        actorName: String,
        actorRole: String
    ): Result<String> {
        val path = "shops/$shopId/stock_entries/$clientRequestId"
        return try {
            require(lines.isNotEmpty() && lines.size <= 100) { "Add between 1 and 100 items" }
            require(supplierId.isNotBlank()) { "Select a supplier" }
            require(exchangeRate > 0.0) { "Exchange rate must be positive" }
            require(discount >= 0.0 && additionalExpenses >= 0.0 && paidAmount >= 0.0) { "Amounts cannot be negative" }
            val uid = requireUid()
            val safeInvoice = invoiceNumber.trim().ifBlank { "PO-${System.currentTimeMillis().toString().takeLast(6)}" }.take(60)

            db.runTransaction { tx ->
                val entryRef = shopRef(shopId).collection("stock_entries").document(clientRequestId)
                if (tx.get(entryRef).exists()) {
                    return@runTransaction
                }
                val shopSnap = tx.get(shopRef(shopId))
                val members = memberUidsOf(shopSnap, shopId)
                val supplierRef = shopRef(shopId).collection("suppliers").document(supplierId)
                val supplierSnap = tx.get(supplierRef)
                require(supplierSnap.exists()) { "Supplier not found" }

                val productSnaps = lines.map { line ->
                    val ref = shopRef(shopId).collection("products").document(line.productId)
                    val snap = tx.get(ref)
                    require(snap.exists()) { "Product not found: ${line.productId}" }
                    ref to snap
                }

                var subtotal = 0.0
                val builtItems = mutableListOf<Map<String, Any>>()
                val movementUpdates = mutableListOf<Triple<String, String, Pair<Double, Double>>>()

                lines.forEachIndexed { idx, line ->
                    require(line.qty > 0.0 && line.purchaseRate >= 0.0) { "Invalid quantity or purchase rate" }
                    val (_, pSnap) = productSnaps[idx]
                    val pName = pSnap.getString("name") ?: "Product"
                    val pSku = pSnap.getString("sku") ?: ""
                    val pUnit = pSnap.getString("unit") ?: "Piece"
                    val oldQty = (pSnap.get("stockQty") as? Number)?.toDouble() ?: 0.0
                    val newQty = oldQty + line.qty
                    val lineTotal = line.qty * line.purchaseRate
                    subtotal += lineTotal
                    builtItems.add(
                        mapOf(
                            "productId" to line.productId,
                            "productName" to pName,
                            "sku" to pSku,
                            "unit" to pUnit,
                            "qty" to line.qty,
                            "purchaseRate" to line.purchaseRate,
                            "lineTotal" to lineTotal
                        )
                    )
                    movementUpdates.add(Triple(line.productId, pName, line.qty to newQty))
                }

                val grandTotal = (subtotal - discount + additionalExpenses).coerceAtLeast(0.0)
                val remaining = (grandTotal - paidAmount).coerceAtLeast(0.0)
                val grandTotalAfn = Formatters.convertToAfn(grandTotal, currency, exchangeRate)
                val paidAfn = Formatters.convertToAfn(paidAmount, currency, exchangeRate)
                val remainingAfn = Formatters.convertToAfn(remaining, currency, exchangeRate)

                // Writes after all reads
                lines.forEachIndexed { idx, line ->
                    val (pRef, pSnap) = productSnaps[idx]
                    val oldQty = (pSnap.get("stockQty") as? Number)?.toDouble() ?: 0.0
                    val rateAfn = Formatters.convertToAfn(line.purchaseRate, currency, exchangeRate)
                    tx.update(
                        pRef,
                        mapOf(
                            "stockQty" to (oldQty + line.qty),
                            "purchasePriceAfn" to rateAfn,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val oldBalAfn = (supplierSnap.get("balanceAfn") as? Number)?.toDouble() ?: 0.0
                val oldBalUsd = (supplierSnap.get("balanceUsd") as? Number)?.toDouble() ?: 0.0
                val oldTotalPurchased = (supplierSnap.get("totalPurchasedAfn") as? Number)?.toDouble() ?: 0.0
                val supplierName = supplierSnap.getString("name") ?: "Supplier"
                val newBalAfn = if (currency == "AFN") oldBalAfn + remaining else oldBalAfn
                val newBalUsd = if (currency == "USD") oldBalUsd + remaining else oldBalUsd

                tx.update(
                    supplierRef,
                    mapOf(
                        "balanceAfn" to newBalAfn,
                        "balanceUsd" to newBalUsd,
                        "totalPurchasedAfn" to (oldTotalPurchased + grandTotalAfn),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val entryPayload = mapOf(
                    "ownerId" to shopId,
                    "memberUids" to members,
                    "invoiceNumber" to safeInvoice,
                    "clientRequestId" to clientRequestId,
                    "supplierId" to supplierId,
                    "supplierName" to supplierName,
                    "purchaseDateMillis" to purchaseDateMillis,
                    "currency" to currency,
                    "exchangeRate" to exchangeRate,
                    "items" to builtItems,
                    "subtotal" to subtotal,
                    "discount" to discount,
                    "additionalExpenses" to additionalExpenses,
                    "grandTotal" to grandTotal,
                    "paidAmount" to paidAmount,
                    "remainingBalance" to remaining,
                    "status" to "CONFIRMED",
                    "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
                    "createdByUid" to uid,
                    "createdByName" to actorName.ifBlank { "Staff" }.take(100),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                tx.set(entryRef, entryPayload)

                movementUpdates.forEach { (prodId, prodName, qtyPair) ->
                    val movRef = shopRef(shopId).collection("stock_movements").document()
                    tx.set(
                        movRef,
                        mapOf(
                            "ownerId" to shopId,
                            "memberUids" to members,
                            "productId" to prodId,
                            "productName" to prodName,
                            "movementType" to "STOCK_IN",
                            "qtyDelta" to qtyPair.first,
                            "qtyAfter" to qtyPair.second,
                            "referenceId" to clientRequestId,
                            "referenceNumber" to safeInvoice,
                            "reason" to "Purchase from $supplierName",
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (paidAmount > 0.0) {
                    val ledgerRef = shopRef(shopId).collection("ledger_entries").document()
                    tx.set(
                        ledgerRef,
                        mapOf(
                            "ownerId" to shopId,
                            "memberUids" to members,
                            "entryType" to "PURCHASE_OUTFLOW",
                            "partyType" to "SUPPLIER",
                            "partyId" to supplierId,
                            "partyName" to supplierName,
                            "referenceId" to clientRequestId,
                            "referenceNumber" to safeInvoice,
                            "currency" to currency,
                            "amount" to paidAmount,
                            "amountAfn" to paidAfn,
                            "direction" to "OUT",
                            "notes" to "Paid on purchase $safeInvoice (Remaining: ${Formatters.formatMoney(remainingAfn, "AFN")})",
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                appendAuditLog(
                    tx, shopId, members, uid, actorName, actorRole,
                    "CONFIRM_STOCK_IN", "STOCK_ENTRY", clientRequestId,
                    "Confirmed Stock In $safeInvoice from $supplierName (${Formatters.formatMoney(grandTotal, currency)})"
                )
            }.await()
            Result.success(clientRequestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun confirmSale(
        shopId: String,
        clientRequestId: String,
        customerId: String?,
        customerName: String?,
        currency: String,
        exchangeRate: Double,
        paymentMethod: PaymentMethod,
        lines: List<SaleLineInput>,
        invoiceDiscount: Double,
        paidAmountInput: Double,
        notes: String?,
        actorName: String,
        actorRole: String
    ): Result<String> {
        val path = "shops/$shopId/sales/$clientRequestId"
        return try {
            require(lines.isNotEmpty() && lines.size <= 100) { "Cart must have 1 to 100 items" }
            require(exchangeRate > 0.0) { "Exchange rate must be positive" }
            require(invoiceDiscount >= 0.0 && paidAmountInput >= 0.0) { "Amounts cannot be negative" }
            if (paymentMethod != PaymentMethod.CASH) {
                require(!customerId.isNullOrBlank()) { "Select a customer for Credit or Partial payment sales" }
            }
            val uid = requireUid()
            val invoiceNumber = "INV-${System.currentTimeMillis().toString().takeLast(6)}"

            db.runTransaction { tx ->
                val saleRef = shopRef(shopId).collection("sales").document(clientRequestId)
                if (tx.get(saleRef).exists()) {
                    return@runTransaction
                }
                val shopSnap = tx.get(shopRef(shopId))
                val members = memberUidsOf(shopSnap, shopId)

                val customerSnap = if (!customerId.isNullOrBlank()) {
                    val cRef = shopRef(shopId).collection("customers").document(customerId)
                    val snap = tx.get(cRef)
                    require(snap.exists()) { "Customer not found" }
                    cRef to snap
                } else null

                val productSnaps = lines.map { line ->
                    val ref = shopRef(shopId).collection("products").document(line.productId)
                    val snap = tx.get(ref)
                    require(snap.exists()) { "Product not found" }
                    ref to snap
                }

                var subtotal = 0.0
                var itemDiscountsTotal = 0.0
                var totalCostAfn = 0.0
                val builtItems = mutableListOf<Map<String, Any>>()
                val stockDeductions = mutableListOf<Triple<String, String, Pair<Double, Double>>>()

                lines.forEachIndexed { idx, line ->
                    require(line.qty > 0.0 && line.unitPrice >= 0.0 && line.itemDiscount >= 0.0) { "Invalid cart item values" }
                    val (_, pSnap) = productSnaps[idx]
                    val active = pSnap.getBoolean("active") ?: true
                    val pName = pSnap.getString("name") ?: "Product"
                    require(active) { "$pName is inactive" }
                    val currentStock = (pSnap.get("stockQty") as? Number)?.toDouble() ?: 0.0
                    require(currentStock >= line.qty) { "Insufficient stock for $pName (available: ${Formatters.formatQty(currentStock)})" }

                    val pSku = pSnap.getString("sku") ?: ""
                    val pUnit = pSnap.getString("unit") ?: "Piece"
                    val costPriceAfn = (pSnap.get("purchasePriceAfn") as? Number)?.toDouble() ?: 0.0
                    val costInCurrency = Formatters.convertFromAfn(costPriceAfn, currency, exchangeRate)
                    val gross = line.qty * line.unitPrice
                    val netLine = (gross - line.itemDiscount).coerceAtLeast(0.0)
                    subtotal += gross
                    itemDiscountsTotal += line.itemDiscount
                    totalCostAfn += (costPriceAfn * line.qty)
                    val newStock = currentStock - line.qty

                    builtItems.add(
                        mapOf(
                            "productId" to line.productId,
                            "productName" to pName,
                            "sku" to pSku,
                            "unit" to pUnit,
                            "qty" to line.qty,
                            "unitPrice" to line.unitPrice,
                            "costPrice" to costInCurrency,
                            "discount" to line.itemDiscount,
                            "lineTotal" to netLine
                        )
                    )
                    stockDeductions.add(Triple(line.productId, pName, (-line.qty) to newStock))
                }

                val grandTotal = (subtotal - itemDiscountsTotal - invoiceDiscount).coerceAtLeast(0.0)
                val paidAmount = when (paymentMethod) {
                    PaymentMethod.CASH -> grandTotal
                    PaymentMethod.CREDIT -> 0.0
                    PaymentMethod.PARTIAL -> paidAmountInput.coerceIn(0.0, grandTotal)
                }
                val remainingBalance = (grandTotal - paidAmount).coerceAtLeast(0.0)
                val grandTotalAfn = Formatters.convertToAfn(grandTotal, currency, exchangeRate)
                val estimatedProfitAfn = grandTotalAfn - totalCostAfn

                // All reads done; perform writes
                lines.forEachIndexed { idx, line ->
                    val (pRef, pSnap) = productSnaps[idx]
                    val currentStock = (pSnap.get("stockQty") as? Number)?.toDouble() ?: 0.0
                    tx.update(
                        pRef,
                        mapOf(
                            "stockQty" to (currentStock - line.qty),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val resolvedCustomerName = customerSnap?.second?.getString("name")
                    ?: customerName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "Walk-in Customer"

                if (customerSnap != null) {
                    val (cRef, cSnap) = customerSnap
                    val oldBalAfn = (cSnap.get("balanceAfn") as? Number)?.toDouble() ?: 0.0
                    val oldBalUsd = (cSnap.get("balanceUsd") as? Number)?.toDouble() ?: 0.0
                    val oldSpent = (cSnap.get("totalSpentAfn") as? Number)?.toDouble() ?: 0.0
                    val newBalAfn = if (currency == "AFN") oldBalAfn + remainingBalance else oldBalAfn
                    val newBalUsd = if (currency == "USD") oldBalUsd + remainingBalance else oldBalUsd
                    tx.update(
                        cRef,
                        mapOf(
                            "balanceAfn" to newBalAfn,
                            "balanceUsd" to newBalUsd,
                            "totalSpentAfn" to (oldSpent + grandTotalAfn),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val salePayload = mapOf(
                    "ownerId" to shopId,
                    "memberUids" to members,
                    "invoiceNumber" to invoiceNumber,
                    "clientRequestId" to clientRequestId,
                    "customerId" to customerId?.takeIf { it.isNotBlank() },
                    "customerName" to resolvedCustomerName.take(100),
                    "currency" to currency,
                    "exchangeRate" to exchangeRate,
                    "paymentMethod" to paymentMethod.name,
                    "items" to builtItems,
                    "subtotal" to subtotal,
                    "itemDiscountsTotal" to itemDiscountsTotal,
                    "invoiceDiscount" to invoiceDiscount,
                    "grandTotal" to grandTotal,
                    "paidAmount" to paidAmount,
                    "remainingBalance" to remainingBalance,
                    "estimatedProfitAfn" to estimatedProfitAfn,
                    "status" to "CONFIRMED",
                    "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
                    "createdByUid" to uid,
                    "createdByName" to actorName.ifBlank { "Cashier" }.take(100),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                tx.set(saleRef, salePayload)

                stockDeductions.forEach { (prodId, prodName, qtyPair) ->
                    val movRef = shopRef(shopId).collection("stock_movements").document()
                    tx.set(
                        movRef,
                        mapOf(
                            "ownerId" to shopId,
                            "memberUids" to members,
                            "productId" to prodId,
                            "productName" to prodName,
                            "movementType" to "SALE_OUT",
                            "qtyDelta" to qtyPair.first,
                            "qtyAfter" to qtyPair.second,
                            "referenceId" to clientRequestId,
                            "referenceNumber" to invoiceNumber,
                            "reason" to "POS Sale to $resolvedCustomerName",
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (paidAmount > 0.0) {
                    val paidAfn = Formatters.convertToAfn(paidAmount, currency, exchangeRate)
                    val ledgerRef = shopRef(shopId).collection("ledger_entries").document()
                    tx.set(
                        ledgerRef,
                        mapOf(
                            "ownerId" to shopId,
                            "memberUids" to members,
                            "entryType" to "SALE_INCOME",
                            "partyType" to if (customerId != null) "CUSTOMER" else "CASHBOX",
                            "partyId" to customerId,
                            "partyName" to resolvedCustomerName,
                            "referenceId" to clientRequestId,
                            "referenceNumber" to invoiceNumber,
                            "currency" to currency,
                            "amount" to paidAmount,
                            "amountAfn" to paidAfn,
                            "direction" to "IN",
                            "notes" to "POS ${paymentMethod.name} sale $invoiceNumber",
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        ).filterValues { it != null }
                    )
                }

                appendAuditLog(
                    tx, shopId, members, uid, actorName, actorRole,
                    "CREATE_SALE", "SALE", clientRequestId,
                    "Confirmed Sale $invoiceNumber (${Formatters.formatMoney(grandTotal, currency)})"
                )
            }.await()
            Result.success(clientRequestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelSale(
        shopId: String,
        saleId: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.UPDATE, "shops/$shopId/sales/$saleId") {
        val uid = requireUid()
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val saleRef = shopRef(shopId).collection("sales").document(saleId)
            val saleSnap = tx.get(saleRef)
            val sale = saleSnap.toObject(Sale::class.java) ?: error("Sale not found")
            require(sale.status == "CONFIRMED") { "Sale is already cancelled" }

            val items = sale.parsedItems()
            val productSnaps = items.map { item ->
                val ref = shopRef(shopId).collection("products").document(item.productId)
                ref to tx.get(ref)
            }
            val customerSnap = sale.customerId?.takeIf { it.isNotBlank() }?.let { cid ->
                val cRef = shopRef(shopId).collection("customers").document(cid)
                cRef to tx.get(cRef)
            }

            tx.update(saleRef, mapOf("status" to "CANCELLED", "updatedAt" to FieldValue.serverTimestamp()))

            items.forEachIndexed { idx, item ->
                val (pRef, pSnap) = productSnaps[idx]
                if (pSnap.exists()) {
                    val curQty = (pSnap.get("stockQty") as? Number)?.toDouble() ?: 0.0
                    val restoredQty = curQty + item.qty
                    tx.update(pRef, mapOf("stockQty" to restoredQty, "updatedAt" to FieldValue.serverTimestamp()))
                    val movRef = shopRef(shopId).collection("stock_movements").document()
                    tx.set(
                        movRef,
                        mapOf(
                            "ownerId" to shopId,
                            "memberUids" to members,
                            "productId" to item.productId,
                            "productName" to item.productName,
                            "movementType" to "SALE_CANCEL_RESTORE",
                            "qtyDelta" to item.qty,
                            "qtyAfter" to restoredQty,
                            "referenceId" to saleId,
                            "referenceNumber" to sale.invoiceNumber,
                            "reason" to "Cancelled sale ${sale.invoiceNumber}",
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            if (customerSnap != null && customerSnap.second.exists()) {
                val (cRef, cSnap) = customerSnap
                val oldBalAfn = (cSnap.get("balanceAfn") as? Number)?.toDouble() ?: 0.0
                val oldBalUsd = (cSnap.get("balanceUsd") as? Number)?.toDouble() ?: 0.0
                val oldSpent = (cSnap.get("totalSpentAfn") as? Number)?.toDouble() ?: 0.0
                val grandAfn = Formatters.convertToAfn(sale.grandTotal, sale.currency, sale.exchangeRate)
                val newBalAfn = if (sale.currency == "AFN") oldBalAfn - sale.remainingBalance else oldBalAfn
                val newBalUsd = if (sale.currency == "USD") oldBalUsd - sale.remainingBalance else oldBalUsd
                tx.update(
                    cRef,
                    mapOf(
                        "balanceAfn" to newBalAfn,
                        "balanceUsd" to newBalUsd,
                        "totalSpentAfn" to (oldSpent - grandAfn).coerceAtLeast(0.0),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (sale.paidAmount > 0.0) {
                val paidAfn = Formatters.convertToAfn(sale.paidAmount, sale.currency, sale.exchangeRate)
                val ledgerRef = shopRef(shopId).collection("ledger_entries").document()
                tx.set(
                    ledgerRef,
                    mapOf(
                        "ownerId" to shopId,
                        "memberUids" to members,
                        "entryType" to "SALE_REVERSAL",
                        "partyType" to if (sale.customerId != null) "CUSTOMER" else "CASHBOX",
                        "partyId" to sale.customerId,
                        "partyName" to sale.customerName,
                        "referenceId" to saleId,
                        "referenceNumber" to sale.invoiceNumber,
                        "currency" to sale.currency,
                        "amount" to sale.paidAmount,
                        "amountAfn" to paidAfn,
                        "direction" to "OUT",
                        "notes" to "Reversal of cancelled sale ${sale.invoiceNumber}",
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }
                )
            }

            appendAuditLog(
                tx, shopId, members, uid, actorName, actorRole,
                "CANCEL_SALE", "SALE", saleId,
                "Cancelled sale ${sale.invoiceNumber} & restored stock"
            )
        }.await()
    }

    suspend fun adjustStock(
        shopId: String,
        productId: String,
        movementType: String,
        qty: Double,
        reason: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.UPDATE, "shops/$shopId/products/$productId") {
        require(qty > 0.0) { "Adjustment quantity must be greater than zero" }
        val uid = requireUid()
        val refCode = "ADJ-${UUID.randomUUID().toString().take(6).uppercase()}"
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val prodRef = shopRef(shopId).collection("products").document(productId)
            val pSnap = tx.get(prodRef)
            require(pSnap.exists()) { "Product not found" }
            val pName = pSnap.getString("name") ?: "Product"
            val oldStock = (pSnap.get("stockQty") as? Number)?.toDouble() ?: 0.0
            val oldDamaged = (pSnap.get("damagedQty") as? Number)?.toDouble() ?: 0.0
            val oldExpired = (pSnap.get("expiredQty") as? Number)?.toDouble() ?: 0.0

            val delta = if (movementType == "ADJUSTMENT_ADD") qty else -qty
            val newStock = oldStock + delta
            require(newStock >= 0.0) { "Cannot reduce stock below 0" }

            val updates = mutableMapOf<String, Any>(
                "stockQty" to newStock,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (movementType == "DAMAGED") updates["damagedQty"] = oldDamaged + qty
            if (movementType == "EXPIRED") updates["expiredQty"] = oldExpired + qty
            tx.update(prodRef, updates)

            val movRef = shopRef(shopId).collection("stock_movements").document()
            tx.set(
                movRef,
                mapOf(
                    "ownerId" to shopId,
                    "memberUids" to members,
                    "productId" to productId,
                    "productName" to pName,
                    "movementType" to movementType,
                    "qtyDelta" to delta,
                    "qtyAfter" to newStock,
                    "referenceNumber" to refCode,
                    "reason" to reason.trim().ifBlank { movementType }.take(300),
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "ADJUST_STOCK", "PRODUCT", productId, "$movementType $qty for $pName")
        }.await()
    }

    suspend fun recordCustomerPayment(
        shopId: String,
        customerId: String,
        amount: Double,
        currency: String,
        exchangeRate: Double,
        notes: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.UPDATE, "shops/$shopId/customers/$customerId") {
        require(amount > 0.0) { "Payment amount must be positive" }
        val uid = requireUid()
        val refNo = "CPAY-${System.currentTimeMillis().toString().takeLast(6)}"
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val cRef = shopRef(shopId).collection("customers").document(customerId)
            val cSnap = tx.get(cRef)
            require(cSnap.exists()) { "Customer not found" }
            val cName = cSnap.getString("name") ?: "Customer"
            val balAfn = (cSnap.get("balanceAfn") as? Number)?.toDouble() ?: 0.0
            val balUsd = (cSnap.get("balanceUsd") as? Number)?.toDouble() ?: 0.0
            val newBalAfn = if (currency == "AFN") balAfn - amount else balAfn
            val newBalUsd = if (currency == "USD") balUsd - amount else balUsd

            tx.update(cRef, mapOf("balanceAfn" to newBalAfn, "balanceUsd" to newBalUsd, "updatedAt" to FieldValue.serverTimestamp()))
            val amountAfn = Formatters.convertToAfn(amount, currency, exchangeRate)
            val ledgerRef = shopRef(shopId).collection("ledger_entries").document()
            tx.set(
                ledgerRef,
                mapOf(
                    "ownerId" to shopId,
                    "memberUids" to members,
                    "entryType" to "CUSTOMER_PAYMENT",
                    "partyType" to "CUSTOMER",
                    "partyId" to customerId,
                    "partyName" to cName,
                    "referenceNumber" to refNo,
                    "currency" to currency,
                    "amount" to amount,
                    "amountAfn" to amountAfn,
                    "direction" to "IN",
                    "notes" to notes.trim().takeIf { it.isNotEmpty() }?.take(500),
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
            )
            appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "CUSTOMER_PAYMENT", "CUSTOMER", customerId, "Received ${Formatters.formatMoney(amount, currency)} from $cName")
        }.await()
    }

    suspend fun recordSupplierPayment(
        shopId: String,
        supplierId: String,
        amount: Double,
        currency: String,
        exchangeRate: Double,
        notes: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.UPDATE, "shops/$shopId/suppliers/$supplierId") {
        require(amount > 0.0) { "Payment amount must be positive" }
        val uid = requireUid()
        val refNo = "SPAY-${System.currentTimeMillis().toString().takeLast(6)}"
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val sRef = shopRef(shopId).collection("suppliers").document(supplierId)
            val sSnap = tx.get(sRef)
            require(sSnap.exists()) { "Supplier not found" }
            val sName = sSnap.getString("name") ?: "Supplier"
            val balAfn = (sSnap.get("balanceAfn") as? Number)?.toDouble() ?: 0.0
            val balUsd = (sSnap.get("balanceUsd") as? Number)?.toDouble() ?: 0.0
            val newBalAfn = if (currency == "AFN") balAfn - amount else balAfn
            val newBalUsd = if (currency == "USD") balUsd - amount else balUsd

            tx.update(sRef, mapOf("balanceAfn" to newBalAfn, "balanceUsd" to newBalUsd, "updatedAt" to FieldValue.serverTimestamp()))
            val amountAfn = Formatters.convertToAfn(amount, currency, exchangeRate)
            val ledgerRef = shopRef(shopId).collection("ledger_entries").document()
            tx.set(
                ledgerRef,
                mapOf(
                    "ownerId" to shopId,
                    "memberUids" to members,
                    "entryType" to "SUPPLIER_PAYMENT",
                    "partyType" to "SUPPLIER",
                    "partyId" to supplierId,
                    "partyName" to sName,
                    "referenceNumber" to refNo,
                    "currency" to currency,
                    "amount" to amount,
                    "amountAfn" to amountAfn,
                    "direction" to "OUT",
                    "notes" to notes.trim().takeIf { it.isNotEmpty() }?.take(500),
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
            )
            appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "SUPPLIER_PAYMENT", "SUPPLIER", supplierId, "Paid ${Formatters.formatMoney(amount, currency)} to $sName")
        }.await()
    }

    suspend fun recordExpense(
        shopId: String,
        category: String,
        amount: Double,
        currency: String,
        exchangeRate: Double,
        dateMillis: Long,
        description: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.CREATE, "shops/$shopId/expenses") {
        require(amount > 0.0) { "Expense amount must be positive" }
        val cleanDesc = description.trim().ifBlank { category }.take(300)
        val uid = requireUid()
        val expId = db.collection("tmp").document().id
        val refNo = "EXP-${System.currentTimeMillis().toString().takeLast(6)}"
        val amountAfn = Formatters.convertToAfn(amount, currency, exchangeRate)
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val expRef = shopRef(shopId).collection("expenses").document(expId)
            tx.set(
                expRef,
                mapOf(
                    "ownerId" to shopId,
                    "memberUids" to members,
                    "category" to category.trim().ifBlank { "General" }.take(60),
                    "amount" to amount,
                    "currency" to currency,
                    "amountAfn" to amountAfn,
                    "expenseDateMillis" to dateMillis,
                    "description" to cleanDesc,
                    "status" to "ACTIVE",
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val ledgerRef = shopRef(shopId).collection("ledger_entries").document()
            tx.set(
                ledgerRef,
                mapOf(
                    "ownerId" to shopId,
                    "memberUids" to members,
                    "entryType" to "EXPENSE",
                    "partyType" to "EXPENSE",
                    "partyName" to category.trim().ifBlank { "General" }.take(100),
                    "referenceId" to expId,
                    "referenceNumber" to refNo,
                    "currency" to currency,
                    "amount" to amount,
                    "amountAfn" to amountAfn,
                    "direction" to "OUT",
                    "notes" to cleanDesc,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "RECORD_EXPENSE", "EXPENSE", expId, "Expense ${Formatters.formatMoney(amount, currency)} ($category)")
        }.await()
    }

    suspend fun reverseExpense(
        shopId: String,
        expenseId: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.UPDATE, "shops/$shopId/expenses/$expenseId") {
        val uid = requireUid()
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val expRef = shopRef(shopId).collection("expenses").document(expenseId)
            val exp = tx.get(expRef).toObject(Expense::class.java) ?: error("Expense not found")
            require(exp.status == "ACTIVE") { "Expense already reversed" }
            tx.update(expRef, mapOf("status" to "REVERSED", "updatedAt" to FieldValue.serverTimestamp()))
            val ledgerRef = shopRef(shopId).collection("ledger_entries").document()
            tx.set(
                ledgerRef,
                mapOf(
                    "ownerId" to shopId,
                    "memberUids" to members,
                    "entryType" to "EXPENSE_REVERSAL",
                    "partyType" to "EXPENSE",
                    "partyName" to exp.category,
                    "referenceId" to expenseId,
                    "referenceNumber" to "REV-${expenseId.take(6).uppercase()}",
                    "currency" to exp.currency,
                    "amount" to exp.amount,
                    "amountAfn" to exp.amountAfn,
                    "direction" to "IN",
                    "notes" to "Reversed expense: ${exp.description}",
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "REVERSE_EXPENSE", "EXPENSE", expenseId, "Reversed expense ${exp.description}")
        }.await()
    }

    suspend fun saveStaffMember(
        shopId: String,
        existingId: String?,
        name: String,
        email: String,
        role: UserRole,
        permissions: Set<AppPermission>,
        active: Boolean,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.WRITE, "shops/$shopId/staff") {
        val uid = requireUid()
        val id = existingId?.takeIf { it.isNotBlank() } ?: db.collection("tmp").document().id
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            val ref = shopRef(shopId).collection("staff").document(id)
            if (existingId.isNullOrBlank()) {
                tx.set(
                    ref,
                    mapOf(
                        "ownerId" to shopId,
                        "memberUids" to members,
                        "userUid" to "",
                        "name" to name.trim().take(100),
                        "email" to email.trim().take(150),
                        "role" to role.name,
                        "permissions" to permissions.map { it.name },
                        "active" to active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "CREATE_STAFF", "STAFF", id, "Added ${role.displayName}: $name")
            } else {
                tx.update(
                    ref,
                    mapOf(
                        "name" to name.trim().take(100),
                        "email" to email.trim().take(150),
                        "role" to role.name,
                        "permissions" to permissions.map { it.name },
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "UPDATE_STAFF", "STAFF", id, "Updated role for $name to ${role.displayName}")
            }
        }.await()
    }

    suspend fun updateShopSettings(
        shopId: String,
        shopName: String,
        defaultCurrency: String,
        usdToAfnRate: Double,
        lowStockThreshold: Long,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.UPDATE, "shops/$shopId") {
        require(shopName.trim().isNotEmpty() && usdToAfnRate > 0.0) { "Invalid shop settings" }
        val uid = requireUid()
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            tx.update(
                shopRef(shopId),
                mapOf(
                    "name" to shopName.trim().take(100),
                    "defaultCurrency" to defaultCurrency,
                    "usdToAfnRate" to usdToAfnRate,
                    "lowStockDefaultThreshold" to lowStockThreshold.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "UPDATE_SETTINGS", "SHOP", shopId, "Updated shop rate: 1 USD = $usdToAfnRate AFN")
        }.await()
    }

    suspend fun markBackupCompleted(
        shopId: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> = runSafeTx(OperationType.UPDATE, "shops/$shopId") {
        val uid = requireUid()
        db.runTransaction { tx ->
            val shopSnap = tx.get(shopRef(shopId))
            val members = memberUidsOf(shopSnap, shopId)
            tx.update(
                shopRef(shopId),
                mapOf(
                    "lastBackupAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            appendAuditLog(tx, shopId, members, uid, actorName, actorRole, "EXPORT_BACKUP", "SHOP", shopId, "Generated full JSON backup")
        }.await()
    }

    private suspend inline fun runSafeTx(
        op: OperationType,
        path: String,
        crossinline block: suspend () -> Unit
    ): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }
}
