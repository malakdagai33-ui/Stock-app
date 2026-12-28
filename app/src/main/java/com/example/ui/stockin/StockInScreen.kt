package com.example.ui.stockin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppStrings
import com.example.core.ExportAndPrintHelper
import com.example.core.Formatters
import com.example.data.AppPermission
import com.example.data.Product
import com.example.data.Shop
import com.example.data.StockEntry
import com.example.data.Supplier
import com.example.data.UiState
import com.example.ui.SmartStockViewModel
import com.example.ui.StockInDraftLine
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.ReceiptPreviewDialog
import com.example.ui.components.StatusBadge
import com.example.ui.theme.JetBrainsMonoFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockInScreen(
    strings: AppStrings,
    shop: Shop?,
    activeCurrency: String,
    productsState: UiState<List<Product>>,
    suppliersState: UiState<List<Supplier>>,
    stockEntriesState: UiState<List<StockEntry>>,
    permissions: Set<AppPermission>,
    viewModel: SmartStockViewModel
) {
    val rate = shop?.usdToAfnRate ?: 70.0
    val draft by viewModel.stockInDraft.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedSupplier by remember { mutableStateOf<Supplier?>(null) }
    var invoiceNumber by remember { mutableStateOf("PO-${System.currentTimeMillis().toString().takeLast(5)}") }
    var discountText by remember { mutableStateOf("0") }
    var extraExpensesText by remember { mutableStateOf("0") }
    var paidAmountText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }
    var showAddSupplier by remember { mutableStateOf(false) }
    var editingLine by remember { mutableStateOf<StockInDraftLine?>(null) }
    var receiptEntry by remember { mutableStateOf<StockEntry?>(null) }
    var pendingReceiptEntryId by remember { mutableStateOf<String?>(null) }

    val canStockIn = AppPermission.STOCK_IN in permissions
    val products = (productsState as? UiState.Success)?.data.orEmpty().filter { it.active }
    val suppliers = (suppliersState as? UiState.Success)?.data.orEmpty().filter { it.active }
    val entries = (stockEntriesState as? UiState.Success)?.data.orEmpty()
        .sortedByDescending { it.createdAt?.toDate()?.time ?: it.purchaseDateMillis }

    LaunchedEffect(entries, pendingReceiptEntryId) {
        val targetId = pendingReceiptEntryId ?: return@LaunchedEffect
        val match = entries.firstOrNull { it.id == targetId }
        if (match != null) {
            receiptEntry = match
            pendingReceiptEntryId = null
        }
    }

    val subtotal = draft.sumOf { it.qty * it.purchaseRate }
    val discount = (discountText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val extraExpenses = (extraExpensesText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val grandTotal = (subtotal - discount + extraExpenses).coerceAtLeast(0.0)
    val paidAmount = (paidAmountText.toDoubleOrNull() ?: grandTotal).coerceAtLeast(0.0)
    val remaining = (grandTotal - paidAmount).coerceAtLeast(0.0)

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(strings.newStockIn) })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(strings.recentStockEntries) })
        }

        if (!canStockIn && selectedTab == 0) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(strings.accessDeniedMessage, style = MaterialTheme.typography.bodyLarge)
            }
        } else if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Supplier selector
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.selectSupplier, style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { showAddSupplier = true }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.supplier)
                        }
                    }
                    if (suppliers.isEmpty()) {
                        OutlinedButton(
                            onClick = { showAddSupplier = true },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.LocalShipping, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("+ ${strings.supplier}")
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(suppliers, key = { it.id }) { sup ->
                                FilterChip(
                                    selected = selectedSupplier?.id == sup.id,
                                    onClick = { selectedSupplier = sup },
                                    label = { Text(sup.name) },
                                    modifier = Modifier.height(48.dp)
                                )
                            }
                        }
                    }
                }

                // Product picker search + scan
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(strings.searchProductsHint) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = { showScanner = true },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(54.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val filtered = products.filter {
                        searchQuery.isBlank() ||
                            it.name.contains(searchQuery, true) ||
                            it.sku.contains(searchQuery, true)
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered.take(15), key = { it.id }) { prod ->
                            Card(
                                onClick = { viewModel.addProductToStockIn(prod, activeCurrency, rate) },
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.width(156.dp)
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(prod.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                    Text(
                                        "Stock: ${Formatters.formatQty(prod.stockQty)} ${prod.unit}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                                    )
                                }
                            }
                        }
                    }
                }

                // Draft lines
                items(draft, key = { it.product.id }) { line ->
                    Surface(
                        onClick = { editingLine = line },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(line.product.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${Formatters.formatQty(line.qty)} ${line.product.unit} × ${Formatters.formatMoney(line.purchaseRate, activeCurrency)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    Formatters.formatMoney(line.qty * line.purchaseRate, activeCurrency),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily)
                                )
                                IconButton(onClick = { viewModel.removeStockInLine(line.product.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove")
                                }
                            }
                        }
                    }
                }

                // Invoice Totals & Payment
                item {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = invoiceNumber,
                                onValueChange = { invoiceNumber = it },
                                label = { Text(strings.invoiceNumber) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = discountText,
                                    onValueChange = { discountText = it },
                                    label = { Text("${strings.discount} ($activeCurrency)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = extraExpensesText,
                                    onValueChange = { extraExpensesText = it },
                                    label = { Text("${strings.additionalExpenses} ($activeCurrency)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = paidAmountText,
                                onValueChange = { paidAmountText = it },
                                label = { Text("${strings.paidAmount} ($activeCurrency)") },
                                placeholder = { Text(Formatters.formatMoney(grandTotal, activeCurrency)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text(strings.notes) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("${strings.subtotal}: ${Formatters.formatMoney(subtotal, activeCurrency)}")
                                    Text("${strings.grandTotal}: ${Formatters.formatMoney(grandTotal, activeCurrency)}", style = MaterialTheme.typography.titleMedium)
                                    Text("${strings.remainingBalance}: ${Formatters.formatMoney(remaining, activeCurrency)}")
                                }
                            }

                            Button(
                                onClick = {
                                    val sup = selectedSupplier ?: return@Button
                                    viewModel.confirmStockEntry(
                                        supplierId = sup.id,
                                        invoiceNumber = invoiceNumber,
                                        purchaseDateMillis = System.currentTimeMillis(),
                                        currency = activeCurrency,
                                        exchangeRate = rate,
                                        discount = discount,
                                        additionalExpenses = extraExpenses,
                                        paidAmount = paidAmount,
                                        notes = notes
                                    ) { createdId ->
                                        invoiceNumber = "PO-${System.currentTimeMillis().toString().takeLast(5)}"
                                        discountText = "0"; extraExpensesText = "0"; paidAmountText = ""; notes = ""
                                        pendingReceiptEntryId = createdId
                                    }
                                },
                                enabled = !busy && selectedSupplier != null && draft.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("confirm_stock_in_button")
                            ) {
                                Text(strings.confirmStockEntry)
                            }
                        }
                    }
                }
            }
        } else {
            if (entries.isEmpty()) {
                Box(Modifier.padding(16.dp)) {
                    EmptyStateBanner(title = strings.noDataYet, subtitle = strings.recentStockEntries)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${entry.invoiceNumber} • ${entry.supplierName}", style = MaterialTheme.typography.titleSmall)
                                        Text(Formatters.formatDate(entry.purchaseDateMillis), style = MaterialTheme.typography.bodySmall)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            Formatters.formatMoney(entry.grandTotal, entry.currency),
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily)
                                        )
                                        StatusBadge(text = "Bal: ${Formatters.formatMoney(entry.remainingBalance, entry.currency)}", isPositive = entry.remainingBalance <= 0.0, isWarning = entry.remainingBalance > 0.0)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { receiptEntry = entry },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.printReceipt)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showScanner) {
        BarcodeScannerDialog(
            title = strings.scanBarcode,
            onScanned = { code ->
                val match = products.firstOrNull { it.sku.equals(code, true) }
                if (match != null) viewModel.addProductToStockIn(match, activeCurrency, rate)
                else viewModel.postBanner("No product found for barcode: $code")
                showScanner = false
            },
            onDismiss = { showScanner = false }
        )
    }

    editingLine?.let { line ->
        var qtyTxt by remember { mutableStateOf(line.qty.toString()) }
        var rateTxt by remember { mutableStateOf(line.purchaseRate.toString()) }
        AlertDialog(
            onDismissRequest = { editingLine = null },
            title = { Text(line.product.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyTxt,
                        onValueChange = { qtyTxt = it },
                        label = { Text(strings.qty) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = rateTxt,
                        onValueChange = { rateTxt = it },
                        label = { Text("${strings.purchasePrice} ($activeCurrency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateStockInLine(
                            line.product.id,
                            qtyTxt.toDoubleOrNull() ?: line.qty,
                            rateTxt.toDoubleOrNull() ?: line.purchaseRate
                        )
                        editingLine = null
                    },
                    modifier = Modifier.height(48.dp)
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingLine = null }, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
            }
        )
    }

    if (showAddSupplier) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSupplier = false },
            title = { Text(strings.supplier) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(strings.supplier) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.phone) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(strings.address) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveSupplier(null, name, phone, address) { showAddSupplier = false }
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.height(48.dp)
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showAddSupplier = false }, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
            }
        )
    }

    receiptEntry?.let { entry ->
        ReceiptPreviewDialog(
            title = "${strings.invoiceNumber} ${entry.invoiceNumber}",
            subtitle = "${entry.supplierName} • ${entry.currency}",
            lines = ExportAndPrintHelper.buildPurchaseReceiptLines(entry, shop?.name ?: strings.appName),
            strings = strings,
            onDismiss = { receiptEntry = null }
        )
    }
}
