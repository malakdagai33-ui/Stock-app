package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.Formatters
import com.example.data.AppPermission
import com.example.data.AuditLog
import com.example.data.Customer
import com.example.data.Expense
import com.example.data.LedgerEntry
import com.example.data.PaymentMethod
import com.example.data.Product
import com.example.data.Sale
import com.example.data.SaleLineInput
import com.example.data.Shop
import com.example.data.SmartStockReadRepository
import com.example.data.SmartStockTxRepository
import com.example.data.StaffMember
import com.example.data.StockEntry
import com.example.data.StockEntryLineInput
import com.example.data.StockMovement
import com.example.data.Supplier
import com.example.data.UiState
import com.example.data.UserRole
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID

data class PosCartLine(
    val product: Product,
    val qty: Double = 1.0,
    val unitPrice: Double,
    val itemDiscount: Double = 0.0
)

data class StockInDraftLine(
    val product: Product,
    val qty: Double = 1.0,
    val purchaseRate: Double
)

data class DashboardMetrics(
    val totalProducts: Int = 0,
    val totalStockQty: Double = 0.0,
    val todaysSalesAfn: Double = 0.0,
    val todaysPurchasesAfn: Double = 0.0,
    val todaysProfitAfn: Double = 0.0,
    val lowStockProducts: List<Product> = emptyList(),
    val inventoryValuationAfn: Double = 0.0,
    val cashBalanceAfn: Double = 0.0,
    val receivablesAfn: Double = 0.0,
    val payablesAfn: Double = 0.0,
    val todaysExpensesAfn: Double = 0.0
)

class SmartStockViewModel(
    private val readRepo: SmartStockReadRepository,
    private val txRepo: SmartStockTxRepository,
    val currentUserId: String,
    val userDisplayName: String,
    val userEmail: String
) : ViewModel() {

    val shopId: String = currentUserId

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _roleOverride = MutableStateFlow<UserRole?>(null)
    val roleOverride: StateFlow<UserRole?> = _roleOverride.asStateFlow()

    private val _posCart = MutableStateFlow<List<PosCartLine>>(emptyList())
    val posCart: StateFlow<List<PosCartLine>> = _posCart.asStateFlow()

    private val _stockInDraft = MutableStateFlow<List<StockInDraftLine>>(emptyList())
    val stockInDraft: StateFlow<List<StockInDraftLine>> = _stockInDraft.asStateFlow()

    init {
        viewModelScope.launch {
            val initResult = readRepo.ensureShopInitialized(shopId, userDisplayName, userEmail)
            if (initResult.isFailure) {
                _bannerMessage.value = initResult.exceptionOrNull()?.localizedMessage ?: "Failed to initialize shop"
            }
        }
    }

    val shopState: StateFlow<UiState<Shop?>> = readRepo.observeShop(shopId).asUiState("shop")
    val productsState: StateFlow<UiState<List<Product>>> = readRepo.observeProducts(shopId).asUiState("products")
    val suppliersState: StateFlow<UiState<List<Supplier>>> = readRepo.observeSuppliers(shopId).asUiState("suppliers")
    val customersState: StateFlow<UiState<List<Customer>>> = readRepo.observeCustomers(shopId).asUiState("customers")
    val stockEntriesState: StateFlow<UiState<List<StockEntry>>> = readRepo.observeStockEntries(shopId).asUiState("stock_entries")
    val salesState: StateFlow<UiState<List<Sale>>> = readRepo.observeSales(shopId).asUiState("sales")
    val ledgerState: StateFlow<UiState<List<LedgerEntry>>> = readRepo.observeLedgerEntries(shopId).asUiState("ledger_entries")
    val movementsState: StateFlow<UiState<List<StockMovement>>> = readRepo.observeStockMovements(shopId).asUiState("stock_movements")
    val expensesState: StateFlow<UiState<List<Expense>>> = readRepo.observeExpenses(shopId).asUiState("expenses")
    val staffState: StateFlow<UiState<List<StaffMember>>> = readRepo.observeStaff(shopId).asUiState("staff")
    val auditLogsState: StateFlow<UiState<List<AuditLog>>> = readRepo.observeAuditLogs(shopId).asUiState("audit_logs")

    val currentRole: StateFlow<UserRole> = combine(staffState, _roleOverride) { staffUi, overrideRole ->
        if (overrideRole != null) return@combine overrideRole
        val list = (staffUi as? UiState.Success)?.data ?: emptyList()
        val me = list.firstOrNull { it.userUid == currentUserId || it.id == currentUserId }
        if (me != null) UserRole.safeValueOf(me.role)
        else if (shopId == currentUserId) UserRole.SUPER_ADMIN
        else UserRole.CASHIER
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserRole.SUPER_ADMIN)

    val currentPermissions: StateFlow<Set<AppPermission>> = combine(staffState, _roleOverride) { staffUi, overrideRole ->
        if (overrideRole != null) return@combine AppPermission.defaultForRole(overrideRole)
        val list = (staffUi as? UiState.Success)?.data ?: emptyList()
        val me = list.firstOrNull { it.userUid == currentUserId || it.id == currentUserId }
        if (me != null && me.permissions.isNotEmpty()) {
            me.permissions.mapNotNull { name -> AppPermission.entries.firstOrNull { it.name == name } }.toSet()
        } else {
            AppPermission.defaultForRole(
                if (shopId == currentUserId) UserRole.SUPER_ADMIN else UserRole.CASHIER
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppPermission.defaultForRole(UserRole.SUPER_ADMIN))

    val dashboardMetrics: StateFlow<DashboardMetrics> = combine(
        shopState,
        productsState,
        salesState,
        stockEntriesState,
        customersState
    ) { shopUi, prodUi, salesUi, entriesUi, custUi ->
        val rate = (shopUi as? UiState.Success)?.data?.usdToAfnRate ?: 70.0
        val products = (prodUi as? UiState.Success)?.data ?: emptyList()
        val sales = (salesUi as? UiState.Success)?.data ?: emptyList()
        val entries = (entriesUi as? UiState.Success)?.data ?: emptyList()
        val customers = (custUi as? UiState.Success)?.data ?: emptyList()

        val startOfDay = startOfTodayMillis()
        val activeProducts = products.filter { it.active }
        val confirmedTodaySales = sales.filter {
            it.status == "CONFIRMED" && (it.createdAt?.toDate()?.time ?: 0L) >= startOfDay
        }
        val confirmedTodayEntries = entries.filter {
            it.status == "CONFIRMED" && (it.createdAt?.toDate()?.time ?: it.purchaseDateMillis) >= startOfDay
        }

        val todaysSalesAfn = confirmedTodaySales.sumOf {
            Formatters.convertToAfn(it.grandTotal, it.currency, it.exchangeRate)
        }
        val todaysPurchasesAfn = confirmedTodayEntries.sumOf {
            Formatters.convertToAfn(it.grandTotal, it.currency, it.exchangeRate)
        }
        val todaysProfitAfn = confirmedTodaySales.sumOf { it.estimatedProfitAfn }
        val valuationAfn = activeProducts.sumOf { it.stockQty * it.purchasePriceAfn }
        val lowStock = activeProducts.filter { it.stockQty <= it.minStockAlert }
        val receivablesAfn = customers.sumOf { it.balanceAfn + (it.balanceUsd * rate) }

        DashboardMetrics(
            totalProducts = activeProducts.size,
            totalStockQty = activeProducts.sumOf { it.stockQty },
            todaysSalesAfn = todaysSalesAfn,
            todaysPurchasesAfn = todaysPurchasesAfn,
            todaysProfitAfn = todaysProfitAfn,
            lowStockProducts = lowStock,
            inventoryValuationAfn = valuationAfn,
            receivablesAfn = receivablesAfn
        )
    }.combine(combine(shopState, suppliersState, ledgerState) { s, sup, l -> Triple(s, sup, l) }) { base, (shopUi, supUi, ledgerUi) ->
        val rate = (shopUi as? UiState.Success)?.data?.usdToAfnRate ?: 70.0
        val suppliers = (supUi as? UiState.Success)?.data ?: emptyList()
        val ledgers = (ledgerUi as? UiState.Success)?.data ?: emptyList()
        val payablesAfn = suppliers.sumOf { it.balanceAfn + (it.balanceUsd * rate) }
        val startOfDay = startOfTodayMillis()
        val cashBalance = ledgers.sumOf { entry ->
            if (entry.direction == "IN") entry.amountAfn else -entry.amountAfn
        }
        val todaysExpenses = ledgers.filter {
            (it.entryType == "EXPENSE" || it.entryType == "EXPENSE_REVERSAL") &&
                (it.createdAt?.toDate()?.time ?: 0L) >= startOfDay
        }.sumOf {
            if (it.entryType == "EXPENSE") it.amountAfn else -it.amountAfn
        }
        base.copy(payablesAfn = payablesAfn, cashBalanceAfn = cashBalance, todaysExpensesAfn = todaysExpenses)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DashboardMetrics())

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun postBanner(msg: String) {
        _bannerMessage.value = msg
    }

    fun setRolePreview(role: UserRole?) {
        _roleOverride.value = role
    }

    // --- POS Cart Actions ---
    fun addToPosCart(product: Product, displayCurrency: String, exchangeRate: Double) {
        if (!product.active) {
            _bannerMessage.value = "${product.name} is inactive"
            return
        }
        if (product.stockQty <= 0.0) {
            _bannerMessage.value = "${product.name} is out of stock"
            return
        }
        _posCart.update { current ->
            val existing = current.indexOfFirst { it.product.id == product.id }
            if (existing >= 0) {
                val item = current[existing]
                val nextQty = item.qty + 1.0
                if (nextQty > product.stockQty) {
                    _bannerMessage.value = "Max stock reached (${Formatters.formatQty(product.stockQty)})"
                    return@update current
                }
                current.toMutableList().apply { this[existing] = item.copy(qty = nextQty) }
            } else {
                val priceInCurrency = Formatters.convertFromAfn(product.sellingPriceAfn, displayCurrency, exchangeRate)
                current + PosCartLine(product = product, qty = 1.0, unitPrice = priceInCurrency)
            }
        }
    }

    fun addBarcodeToPosCart(code: String, displayCurrency: String, exchangeRate: Double): Boolean {
        val products = (productsState.value as? UiState.Success)?.data ?: return false
        val match = products.firstOrNull { it.sku.equals(code.trim(), ignoreCase = true) && it.active }
        return if (match != null) {
            addToPosCart(match, displayCurrency, exchangeRate)
            true
        } else {
            _bannerMessage.value = "No active product with barcode: $code"
            false
        }
    }

    fun updatePosLineQty(productId: String, newQty: Double) {
        if (newQty <= 0.0) {
            removePosLine(productId)
            return
        }
        _posCart.update { list ->
            list.map { line ->
                if (line.product.id == productId) {
                    val capped = newQty.coerceAtMost(line.product.stockQty)
                    line.copy(qty = capped)
                } else line
            }
        }
    }

    fun updatePosLinePrice(productId: String, newPrice: Double) {
        _posCart.update { list ->
            list.map { line ->
                if (line.product.id == productId) line.copy(unitPrice = newPrice.coerceAtLeast(0.0))
                else line
            }
        }
    }

    fun updatePosLineDiscount(productId: String, newDiscount: Double) {
        _posCart.update { list ->
            list.map { line ->
                if (line.product.id == productId) line.copy(itemDiscount = newDiscount.coerceAtLeast(0.0))
                else line
            }
        }
    }

    fun removePosLine(productId: String) {
        _posCart.update { list -> list.filterNot { it.product.id == productId } }
    }

    fun clearPosCart() {
        _posCart.value = emptyList()
    }

    fun recalculatePosCartCurrency(targetCurrency: String, oldCurrency: String, exchangeRate: Double) {
        if (targetCurrency == oldCurrency) return
        _posCart.update { list ->
            list.map { line ->
                val priceAfn = Formatters.convertToAfn(line.unitPrice, oldCurrency, exchangeRate)
                val discAfn = Formatters.convertToAfn(line.itemDiscount, oldCurrency, exchangeRate)
                line.copy(
                    unitPrice = Formatters.convertFromAfn(priceAfn, targetCurrency, exchangeRate),
                    itemDiscount = Formatters.convertFromAfn(discAfn, targetCurrency, exchangeRate)
                )
            }
        }
    }

    // --- Stock-In Draft Actions ---
    fun addProductToStockIn(product: Product, currency: String, exchangeRate: Double) {
        _stockInDraft.update { current ->
            val idx = current.indexOfFirst { it.product.id == product.id }
            if (idx >= 0) {
                val item = current[idx]
                current.toMutableList().apply { this[idx] = item.copy(qty = item.qty + 1.0) }
            } else {
                val rate = Formatters.convertFromAfn(product.purchasePriceAfn, currency, exchangeRate)
                current + StockInDraftLine(product = product, qty = 1.0, purchaseRate = rate)
            }
        }
    }

    fun updateStockInLine(productId: String, qty: Double, rate: Double) {
        if (qty <= 0.0) {
            _stockInDraft.update { it.filterNot { line -> line.product.id == productId } }
            return
        }
        _stockInDraft.update { list ->
            list.map { line ->
                if (line.product.id == productId) line.copy(qty = qty, purchaseRate = rate.coerceAtLeast(0.0))
                else line
            }
        }
    }

    fun removeStockInLine(productId: String) {
        _stockInDraft.update { list -> list.filterNot { it.product.id == productId } }
    }

    fun clearStockInDraft() {
        _stockInDraft.value = emptyList()
    }

    // --- Transactions ---
    fun saveProduct(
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
        active: Boolean = true,
        onSuccess: () -> Unit = {}
    ) = launchTx(onSuccess) {
        txRepo.saveProduct(
            shopId, existingId, name, sku, category, unit,
            purchasePriceAfn, sellingPriceAfn, currency, initialStockQty,
            minStockAlert, imageUri, active, userDisplayName, currentRole.value.name
        ).map { Unit }
    }

    fun toggleProductActive(product: Product) = launchTx {
        txRepo.toggleProductActive(
            shopId, product.id, !product.active, product.name, userDisplayName, currentRole.value.name
        )
    }

    fun saveSupplier(existingId: String?, name: String, phone: String, address: String, onSuccess: () -> Unit = {}) = launchTx(onSuccess) {
        txRepo.saveSupplier(shopId, existingId, name, phone, address, userDisplayName, currentRole.value.name)
    }

    fun saveCustomer(existingId: String?, name: String, phone: String, address: String, previousBalanceAfn: Double, onSuccess: () -> Unit = {}) = launchTx(onSuccess) {
        txRepo.saveCustomer(shopId, existingId, name, phone, address, previousBalanceAfn, userDisplayName, currentRole.value.name)
    }

    fun confirmStockEntry(
        supplierId: String,
        invoiceNumber: String,
        purchaseDateMillis: Long,
        currency: String,
        exchangeRate: Double,
        discount: Double,
        additionalExpenses: Double,
        paidAmount: Double,
        notes: String?,
        onConfirmed: (String) -> Unit
    ) {
        val lines = _stockInDraft.value.map {
            StockEntryLineInput(it.product.id, it.qty, it.purchaseRate)
        }
        val reqId = "po_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        viewModelScope.launch {
            if (_busy.value) return@launch
            _busy.value = true
            val res = txRepo.confirmStockEntry(
                shopId, reqId, supplierId, invoiceNumber, purchaseDateMillis,
                currency, exchangeRate, lines, discount, additionalExpenses,
                paidAmount, notes, userDisplayName, currentRole.value.name
            )
            _busy.value = false
            res.onSuccess { id ->
                clearStockInDraft()
                onConfirmed(id)
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Stock In failed"
            }
        }
    }

    fun confirmSale(
        customerId: String?,
        customerName: String?,
        currency: String,
        exchangeRate: Double,
        paymentMethod: PaymentMethod,
        invoiceDiscount: Double,
        paidAmount: Double,
        notes: String?,
        onConfirmed: (String) -> Unit
    ) {
        val lines = _posCart.value.map {
            SaleLineInput(it.product.id, it.qty, it.unitPrice, it.itemDiscount)
        }
        val reqId = "sale_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        viewModelScope.launch {
            if (_busy.value) return@launch
            _busy.value = true
            val res = txRepo.confirmSale(
                shopId, reqId, customerId, customerName, currency, exchangeRate,
                paymentMethod, lines, invoiceDiscount, paidAmount, notes,
                userDisplayName, currentRole.value.name
            )
            _busy.value = false
            res.onSuccess { id ->
                clearPosCart()
                onConfirmed(id)
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Sale failed"
            }
        }
    }

    fun cancelSale(saleId: String) = launchTx {
        txRepo.cancelSale(shopId, saleId, userDisplayName, currentRole.value.name)
    }

    fun adjustStock(productId: String, type: String, qty: Double, reason: String, onSuccess: () -> Unit = {}) = launchTx(onSuccess) {
        txRepo.adjustStock(shopId, productId, type, qty, reason, userDisplayName, currentRole.value.name)
    }

    fun recordCustomerPayment(customerId: String, amount: Double, currency: String, exchangeRate: Double, notes: String, onSuccess: () -> Unit = {}) = launchTx(onSuccess) {
        txRepo.recordCustomerPayment(shopId, customerId, amount, currency, exchangeRate, notes, userDisplayName, currentRole.value.name)
    }

    fun recordSupplierPayment(supplierId: String, amount: Double, currency: String, exchangeRate: Double, notes: String, onSuccess: () -> Unit = {}) = launchTx(onSuccess) {
        txRepo.recordSupplierPayment(shopId, supplierId, amount, currency, exchangeRate, notes, userDisplayName, currentRole.value.name)
    }

    fun recordExpense(category: String, amount: Double, currency: String, exchangeRate: Double, dateMillis: Long, description: String, onSuccess: () -> Unit = {}) = launchTx(onSuccess) {
        txRepo.recordExpense(shopId, category, amount, currency, exchangeRate, dateMillis, description, userDisplayName, currentRole.value.name)
    }

    fun reverseExpense(expenseId: String) = launchTx {
        txRepo.reverseExpense(shopId, expenseId, userDisplayName, currentRole.value.name)
    }

    fun saveStaffMember(existingId: String?, name: String, email: String, role: UserRole, permissions: Set<AppPermission>, active: Boolean, onSuccess: () -> Unit = {}) = launchTx(onSuccess) {
        txRepo.saveStaffMember(shopId, existingId, name, email, role, permissions, active, userDisplayName, currentRole.value.name)
    }

    fun updateShopSettings(shopName: String, defaultCurrency: String, usdToAfnRate: Double, lowStockThreshold: Long, onSuccess: () -> Unit = {}) = launchTx(onSuccess) {
        txRepo.updateShopSettings(shopId, shopName, defaultCurrency, usdToAfnRate, lowStockThreshold, userDisplayName, currentRole.value.name)
    }

    fun markBackupCompleted(onSuccess: () -> Unit = {}) = launchTx(onSuccess) {
        txRepo.markBackupCompleted(shopId, userDisplayName, currentRole.value.name)
    }

    private fun launchTx(onSuccess: () -> Unit = {}, block: suspend () -> Result<Unit>) {
        viewModelScope.launch {
            _busy.value = true
            val res = block()
            _busy.value = false
            res.onSuccess { onSuccess() }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Operation failed"
            }
        }
    }

    private fun <T> Flow<T>.asUiState(label: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("SmartStockVM", "Error observing $label", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    private fun startOfTodayMillis(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
