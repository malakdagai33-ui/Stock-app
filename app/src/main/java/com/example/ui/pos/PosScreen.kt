package com.example.ui.pos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppStrings
import com.example.core.ExportAndPrintHelper
import com.example.core.Formatters
import com.example.data.AppPermission
import com.example.data.Customer
import com.example.data.PaymentMethod
import com.example.data.Product
import com.example.data.Sale
import com.example.data.Shop
import com.example.data.UiState
import com.example.ui.PosCartLine
import com.example.ui.SmartStockViewModel
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.ReceiptPreviewDialog
import com.example.ui.components.StatusBadge
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ProfitGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosScreen(
    strings: AppStrings,
    shop: Shop?,
    activeCurrency: String,
    productsState: UiState<List<Product>>,
    customersState: UiState<List<Customer>>,
    salesState: UiState<List<Sale>>,
    permissions: Set<AppPermission>,
    viewModel: SmartStockViewModel
) {
    val rate = shop?.usdToAfnRate ?: 70.0
    val cart by viewModel.posCart.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var receiptSale by remember { mutableStateOf<Sale?>(null) }
    var pendingReceiptSaleId by remember { mutableStateOf<String?>(null) }
    var editingLine by remember { mutableStateOf<PosCartLine?>(null) }

    val products = (productsState as? UiState.Success)?.data.orEmpty().filter { it.active }
    val customers = (customersState as? UiState.Success)?.data.orEmpty().filter { it.active }
    val sales = (salesState as? UiState.Success)?.data.orEmpty()
        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

    LaunchedEffect(sales, pendingReceiptSaleId) {
        val targetId = pendingReceiptSaleId ?: return@LaunchedEffect
        val match = sales.firstOrNull { it.id == targetId }
        if (match != null) {
            receiptSale = match
            pendingReceiptSaleId = null
        }
    }

    val canSell = AppPermission.POS_SALE in permissions
    val canCustomPrice = AppPermission.CUSTOM_PRICE in permissions
    val canCancelSale = AppPermission.CANCEL_TRANSACTIONS in permissions

    val filteredProducts = remember(products, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) products
        else products.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.sku.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true)
        }
    }

    val subtotal = cart.sumOf { it.qty * it.unitPrice }
    val itemDiscounts = cart.sumOf { it.itemDiscount }
    val cartTotal = (subtotal - itemDiscounts).coerceAtLeast(0.0)

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(strings.navPos) })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(strings.recentSales) })
        }

        if (!canSell && selectedTab == 0) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(strings.accessDeniedMessage, style = MaterialTheme.typography.bodyLarge)
            }
        } else if (selectedTab == 0) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWide = maxWidth >= 700.dp
                if (isWide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        PosCatalogPane(
                            strings = strings,
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            onScanClick = { showScanner = true },
                            products = filteredProducts,
                            activeCurrency = activeCurrency,
                            rate = rate,
                            onAddProduct = { viewModel.addToPosCart(it, activeCurrency, rate) },
                            modifier = Modifier.weight(1.25f).fillMaxHeight()
                        )
                        PosCartPane(
                            strings = strings,
                            cart = cart,
                            activeCurrency = activeCurrency,
                            cartTotal = cartTotal,
                            canCustomPrice = canCustomPrice,
                            busy = busy,
                            onQtyChange = viewModel::updatePosLineQty,
                            onEditLine = { editingLine = it },
                            onRemoveLine = viewModel::removePosLine,
                            onCheckout = { showCheckoutDialog = true },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        PosCatalogPane(
                            strings = strings,
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            onScanClick = { showScanner = true },
                            products = filteredProducts,
                            activeCurrency = activeCurrency,
                            rate = rate,
                            onAddProduct = { viewModel.addToPosCart(it, activeCurrency, rate) },
                            modifier = Modifier.weight(1.1f).fillMaxWidth()
                        )
                        HorizontalDivider()
                        PosCartPane(
                            strings = strings,
                            cart = cart,
                            activeCurrency = activeCurrency,
                            cartTotal = cartTotal,
                            canCustomPrice = canCustomPrice,
                            busy = busy,
                            onQtyChange = viewModel::updatePosLineQty,
                            onEditLine = { editingLine = it },
                            onRemoveLine = viewModel::removePosLine,
                            onCheckout = { showCheckoutDialog = true },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
            }
        } else {
            if (sales.isEmpty()) {
                Box(Modifier.padding(16.dp)) {
                    EmptyStateBanner(title = strings.noDataYet, subtitle = strings.recentSales)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(sales, key = { it.id }) { sale ->
                        SaleHistoryCard(
                            sale = sale,
                            strings = strings,
                            canCancel = canCancelSale && sale.status == "CONFIRMED",
                            onPrintReceipt = { receiptSale = sale },
                            onCancelSale = { viewModel.cancelSale(sale.id) }
                        )
                    }
                }
            }
        }
    }

    if (showScanner) {
        BarcodeScannerDialog(
            title = strings.scanBarcode,
            onScanned = { code ->
                viewModel.addBarcodeToPosCart(code, activeCurrency, rate)
                showScanner = false
            },
            onDismiss = { showScanner = false }
        )
    }

    editingLine?.let { line ->
        EditCartLineDialog(
            strings = strings,
            line = line,
            activeCurrency = activeCurrency,
            canCustomPrice = canCustomPrice,
            onDismiss = { editingLine = null },
            onApply = { newPrice, newDisc ->
                if (canCustomPrice) viewModel.updatePosLinePrice(line.product.id, newPrice)
                viewModel.updatePosLineDiscount(line.product.id, newDisc)
                editingLine = null
            }
        )
    }

    if (showCheckoutDialog && cart.isNotEmpty()) {
        PosCheckoutDialog(
            strings = strings,
            activeCurrency = activeCurrency,
            rate = rate,
            subtotal = subtotal,
            itemDiscounts = itemDiscounts,
            customers = customers,
            busy = busy,
            onDismiss = { showCheckoutDialog = false },
            onCreateQuickCustomer = { name, phone ->
                viewModel.saveCustomer(null, name, phone, "", 0.0)
            },
            onConfirmSale = { customerId, customerName, paymentMethod, invoiceDiscount, paidAmount, notes ->
                viewModel.confirmSale(
                    customerId = customerId,
                    customerName = customerName,
                    currency = activeCurrency,
                    exchangeRate = rate,
                    paymentMethod = paymentMethod,
                    invoiceDiscount = invoiceDiscount,
                    paidAmount = paidAmount,
                    notes = notes
                ) { createdId ->
                    showCheckoutDialog = false
                    pendingReceiptSaleId = createdId
                }
            }
        )
    }

    receiptSale?.let { sale ->
        ReceiptPreviewDialog(
            title = "${strings.invoiceNumber} ${sale.invoiceNumber}",
            subtitle = "${sale.customerName} • ${sale.currency}",
            lines = ExportAndPrintHelper.buildSaleReceiptLines(sale, shop?.name ?: strings.appName),
            strings = strings,
            onDismiss = { receiptSale = null }
        )
    }
}

@Composable
private fun PosCatalogPane(
    strings: AppStrings,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onScanClick: () -> Unit,
    products: List<Product>,
    activeCurrency: String,
    rate: Double,
    onAddProduct: (Product) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(strings.searchProductsHint) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("pos_search_input")
            )
            Surface(
                onClick = onScanClick,
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(54.dp).testTag("pos_scan_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (products.isEmpty()) {
            EmptyStateBanner(title = strings.noDataYet, subtitle = strings.searchProductsHint)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(products, key = { it.id }) { prod ->
                    val price = Formatters.convertFromAfn(prod.sellingPriceAfn, activeCurrency, rate)
                    Card(
                        onClick = { onAddProduct(prod) },
                        enabled = prod.stockQty > 0.0,
                        shape = MaterialTheme.shapes.small,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.testTag("pos_product_${prod.id}")
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                prod.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                prod.sku,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    Formatters.formatMoney(price, activeCurrency),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                                    color = ProfitGreen
                                )
                                StatusBadge(
                                    text = Formatters.formatQty(prod.stockQty),
                                    isPositive = prod.stockQty > prod.minStockAlert,
                                    isWarning = prod.stockQty <= prod.minStockAlert
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosCartPane(
    strings: AppStrings,
    cart: List<PosCartLine>,
    activeCurrency: String,
    cartTotal: Double,
    canCustomPrice: Boolean,
    busy: Boolean,
    onQtyChange: (String, Double) -> Unit,
    onEditLine: (PosCartLine) -> Unit,
    onRemoveLine: (String) -> Unit,
    onCheckout: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${strings.cart} (${cart.size})", style = MaterialTheme.typography.titleMedium)
                Text(
                    Formatters.formatMoney(cartTotal, activeCurrency),
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(8.dp))
            if (cart.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        strings.emptyCartSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(cart, key = { it.product.id }) { line ->
                        Surface(
                            onClick = { onEditLine(line) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(line.product.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                    Text(
                                        "${Formatters.formatMoney(line.unitPrice, activeCurrency)} × ${Formatters.formatQty(line.qty)}" +
                                            if (line.itemDiscount > 0) " (-${Formatters.formatMoney(line.itemDiscount, activeCurrency)})" else "",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (canCustomPrice) {
                                        Text("Tap to edit price/discount", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                IconButton(onClick = { onQtyChange(line.product.id, line.qty - 1.0) }) {
                                    Icon(Icons.Default.Remove, contentDescription = "Decrease")
                                }
                                Text(
                                    Formatters.formatQty(line.qty),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily)
                                )
                                IconButton(onClick = { onQtyChange(line.product.id, line.qty + 1.0) }) {
                                    Icon(Icons.Default.Add, contentDescription = "Increase")
                                }
                                IconButton(onClick = { onRemoveLine(line.product.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove")
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onCheckout,
                enabled = cart.isNotEmpty() && !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pos_checkout_button")
            ) {
                Icon(Icons.Default.ShoppingCartCheckout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("${strings.confirmSale} • ${Formatters.formatMoney(cartTotal, activeCurrency)}")
            }
        }
    }
}

@Composable
private fun EditCartLineDialog(
    strings: AppStrings,
    line: PosCartLine,
    activeCurrency: String,
    canCustomPrice: Boolean,
    onDismiss: () -> Unit,
    onApply: (Double, Double) -> Unit
) {
    var priceText by remember { mutableStateOf(line.unitPrice.toString()) }
    var discountText by remember { mutableStateOf(line.itemDiscount.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(line.product.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canCustomPrice) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("${strings.customPrice} ($activeCurrency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = discountText,
                    onValueChange = { discountText = it },
                    label = { Text("${strings.discount} ($activeCurrency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApply(
                        priceText.toDoubleOrNull() ?: line.unitPrice,
                        discountText.toDoubleOrNull() ?: 0.0
                    )
                },
                modifier = Modifier.height(48.dp)
            ) { Text(strings.save) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
        }
    )
}

@Composable
private fun PosCheckoutDialog(
    strings: AppStrings,
    activeCurrency: String,
    rate: Double,
    subtotal: Double,
    itemDiscounts: Double,
    customers: List<Customer>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreateQuickCustomer: (String, String) -> Unit,
    onConfirmSale: (String?, String?, PaymentMethod, Double, Double, String?) -> Unit
) {
    var paymentMethod by remember { mutableStateOf(PaymentMethod.CASH) }
    var selectedCustomer by remember { mutableStateOf<Customer?>(null) }
    var invoiceDiscountText by remember { mutableStateOf("0") }
    var notes by remember { mutableStateOf("") }
    var showNewCustomer by remember { mutableStateOf(false) }
    var newCustName by remember { mutableStateOf("") }
    var newCustPhone by remember { mutableStateOf("") }

    val invDiscount = (invoiceDiscountText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val grandTotal = (subtotal - itemDiscounts - invDiscount).coerceAtLeast(0.0)
    var paidText by remember(grandTotal, paymentMethod) {
        mutableStateOf(
            when (paymentMethod) {
                PaymentMethod.CASH -> grandTotal.toString()
                PaymentMethod.CREDIT -> "0"
                PaymentMethod.PARTIAL -> (grandTotal / 2.0).toString()
            }
        )
    }
    val paidAmount = when (paymentMethod) {
        PaymentMethod.CASH -> grandTotal
        PaymentMethod.CREDIT -> 0.0
        PaymentMethod.PARTIAL -> (paidText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, grandTotal)
    }
    val remaining = (grandTotal - paidAmount).coerceAtLeast(0.0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.confirmSale) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(strings.paymentMethod, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        PaymentMethod.CASH to strings.cash,
                        PaymentMethod.CREDIT to strings.credit,
                        PaymentMethod.PARTIAL to strings.partialPayment
                    ).forEach { (pm, label) ->
                        FilterChip(
                            selected = paymentMethod == pm,
                            onClick = { paymentMethod = pm },
                            label = { Text(label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.customer, style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { showNewCustomer = !showNewCustomer }, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.addProduct.replace("Product", "").trim().ifBlank { "+" })
                    }
                }
                if (showNewCustomer) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newCustName,
                            onValueChange = { newCustName = it },
                            label = { Text(strings.customer) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = newCustPhone,
                            onValueChange = { newCustPhone = it },
                            label = { Text(strings.phone) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (newCustName.isNotBlank()) {
                                    onCreateQuickCustomer(newCustName, newCustPhone)
                                    newCustName = ""; newCustPhone = ""; showNewCustomer = false
                                }
                            },
                            modifier = Modifier.height(48.dp)
                        ) { Text(strings.save) }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (paymentMethod == PaymentMethod.CASH) {
                        FilterChip(
                            selected = selectedCustomer == null,
                            onClick = { selectedCustomer = null },
                            label = { Text(strings.walkInCustomer) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                    customers.take(6).forEach { cust ->
                        FilterChip(
                            selected = selectedCustomer?.id == cust.id,
                            onClick = { selectedCustomer = cust },
                            label = { Text("${cust.name} (${Formatters.formatMoney(cust.balanceAfn, "AFN")})") },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = invoiceDiscountText,
                    onValueChange = { invoiceDiscountText = it },
                    label = { Text("${strings.invoiceDiscount} ($activeCurrency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (paymentMethod == PaymentMethod.PARTIAL) {
                    OutlinedTextField(
                        value = paidText,
                        onValueChange = { paidText = it },
                        label = { Text("${strings.paidAmount} ($activeCurrency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(strings.notes) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${strings.subtotal}: ${Formatters.formatMoney(subtotal, activeCurrency)}")
                        Text("${strings.grandTotal}: ${Formatters.formatMoney(grandTotal, activeCurrency)}", style = MaterialTheme.typography.titleMedium)
                        Text("${strings.paidAmount}: ${Formatters.formatMoney(paidAmount, activeCurrency)}")
                        Text("${strings.remainingBalance}: ${Formatters.formatMoney(remaining, activeCurrency)}")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirmSale(
                        selectedCustomer?.id,
                        selectedCustomer?.name ?: strings.walkInCustomer,
                        paymentMethod,
                        invDiscount,
                        paidAmount,
                        notes
                    )
                },
                enabled = !busy && (paymentMethod == PaymentMethod.CASH || selectedCustomer != null),
                modifier = Modifier.height(48.dp).testTag("pos_final_confirm_button")
            ) {
                Text(strings.confirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
        }
    )
}

@Composable
private fun SaleHistoryCard(
    sale: Sale,
    strings: AppStrings,
    canCancel: Boolean,
    onPrintReceipt: () -> Unit,
    onCancelSale: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${sale.invoiceNumber} • ${sale.customerName}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${sale.paymentMethod} • ${Formatters.formatDateTime(sale.createdAt?.toDate()?.time ?: 0L)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        Formatters.formatMoney(sale.grandTotal, sale.currency),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily)
                    )
                    StatusBadge(
                        text = if (sale.status == "CONFIRMED") strings.confirmed else strings.cancelled,
                        isPositive = sale.status == "CONFIRMED"
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPrintReceipt, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.printReceipt)
                }
                if (canCancel) {
                    OutlinedButton(
                        onClick = onCancelSale,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(strings.cancelTransaction)
                    }
                }
            }
        }
    }
}
