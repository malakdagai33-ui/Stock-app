package com.example.ui.parties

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.Customer
import com.example.data.LedgerEntry
import com.example.data.Sale
import com.example.data.Shop
import com.example.data.StockEntry
import com.example.data.Supplier
import com.example.data.UiState
import com.example.ui.SmartStockViewModel
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.StatusBadge
import com.example.ui.theme.JetBrainsMonoFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomersScreen(
    strings: AppStrings,
    shop: Shop?,
    customersState: UiState<List<Customer>>,
    salesState: UiState<List<Sale>>,
    ledgerState: UiState<List<LedgerEntry>>,
    viewModel: SmartStockViewModel,
    onBack: () -> Unit
) {
    val rate = shop?.usdToAfnRate ?: 70.0
    val customers = (customersState as? UiState.Success)?.data.orEmpty()
    val sales = (salesState as? UiState.Success)?.data.orEmpty()
    val ledgers = (ledgerState as? UiState.Success)?.data.orEmpty()

    var showEditor by remember { mutableStateOf(false) }
    var editingCustomer by remember { mutableStateOf<Customer?>(null) }
    var paymentCustomer by remember { mutableStateOf<Customer?>(null) }
    var ledgerCustomer by remember { mutableStateOf<Customer?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.customers) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editingCustomer = null; showEditor = true },
                modifier = Modifier.testTag("fab_add_customer")
            ) {
                Icon(Icons.Default.Add, contentDescription = strings.customers)
            }
        }
    ) { padding ->
        if (customers.isEmpty()) {
            Box(Modifier.padding(padding).padding(16.dp)) {
                EmptyStateBanner(
                    title = strings.noDataYet,
                    subtitle = strings.customers,
                    actionLabel = "+ ${strings.customer}",
                    onAction = { editingCustomer = null; showEditor = true }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(customers, key = { it.id }) { cust ->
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
                                    Text(cust.name, style = MaterialTheme.typography.titleMedium)
                                    if (cust.phone.isNotBlank()) {
                                        Text(cust.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (cust.address.isNotBlank()) {
                                        Text(cust.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    StatusBadge(
                                        text = "${Formatters.formatMoney(cust.balanceAfn, "AFN")} / ${Formatters.formatMoney(cust.balanceUsd, "USD")}",
                                        isPositive = cust.balanceAfn <= 0.0 && cust.balanceUsd <= 0.0,
                                        isWarning = cust.balanceAfn > 0.0 || cust.balanceUsd > 0.0
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Spent: ${Formatters.formatMoney(cust.totalSpentAfn, "AFN")}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { paymentCustomer = cust },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Default.Payments, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.recordPayment)
                                }
                                OutlinedButton(
                                    onClick = { ledgerCustomer = cust },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(strings.ledger)
                                }
                                IconButton(onClick = { editingCustomer = cust; showEditor = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = strings.edit)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        var name by remember { mutableStateOf(editingCustomer?.name ?: "") }
        var phone by remember { mutableStateOf(editingCustomer?.phone ?: "") }
        var address by remember { mutableStateOf(editingCustomer?.address ?: "") }
        var prevBal by remember { mutableStateOf(editingCustomer?.previousBalanceAfn?.toString() ?: "0") }

        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (editingCustomer == null) "+ ${strings.customer}" else strings.edit) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(strings.customer) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.phone) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(strings.address) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (editingCustomer == null) {
                        OutlinedTextField(
                            value = prevBal,
                            onValueChange = { prevBal = it },
                            label = { Text("${strings.previousBalance} (AFN)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveCustomer(editingCustomer?.id, name, phone, address, prevBal.toDoubleOrNull() ?: 0.0) {
                            showEditor = false
                        }
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.height(48.dp)
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
            }
        )
    }

    paymentCustomer?.let { cust ->
        PartyPaymentDialog(
            title = "${strings.recordPayment}: ${cust.name}",
            strings = strings,
            onDismiss = { paymentCustomer = null },
            onConfirm = { amount, currency, notes ->
                viewModel.recordCustomerPayment(cust.id, amount, currency, rate, notes) {
                    paymentCustomer = null
                }
            }
        )
    }

    ledgerCustomer?.let { cust ->
        val partyLedgers = ledgers.filter { it.partyId == cust.id }
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        val partySales = sales.filter { it.customerId == cust.id }
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        AlertDialog(
            onDismissRequest = { ledgerCustomer = null },
            title = { Text("${cust.name} • ${strings.ledger}") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(320.dp)) {
                    items(partySales, key = { "s_${it.id}" }) { s ->
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${s.invoiceNumber} (${s.paymentMethod})", style = MaterialTheme.typography.bodySmall)
                                Text(Formatters.formatMoney(s.grandTotal, s.currency), style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily))
                            }
                        }
                    }
                    items(partyLedgers, key = { "l_${it.id}" }) { l ->
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${l.entryType} • ${l.referenceNumber}", style = MaterialTheme.typography.bodySmall)
                                Text(Formatters.formatMoney(l.amount, l.currency), style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { ledgerCustomer = null }, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuppliersScreen(
    strings: AppStrings,
    shop: Shop?,
    suppliersState: UiState<List<Supplier>>,
    stockEntriesState: UiState<List<StockEntry>>,
    ledgerState: UiState<List<LedgerEntry>>,
    viewModel: SmartStockViewModel,
    onBack: () -> Unit
) {
    val rate = shop?.usdToAfnRate ?: 70.0
    val suppliers = (suppliersState as? UiState.Success)?.data.orEmpty()
    val entries = (stockEntriesState as? UiState.Success)?.data.orEmpty()
    val ledgers = (ledgerState as? UiState.Success)?.data.orEmpty()

    var showEditor by remember { mutableStateOf(false) }
    var editingSupplier by remember { mutableStateOf<Supplier?>(null) }
    var paymentSupplier by remember { mutableStateOf<Supplier?>(null) }
    var ledgerSupplier by remember { mutableStateOf<Supplier?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.suppliers) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editingSupplier = null; showEditor = true },
                modifier = Modifier.testTag("fab_add_supplier")
            ) {
                Icon(Icons.Default.Add, contentDescription = strings.suppliers)
            }
        }
    ) { padding ->
        if (suppliers.isEmpty()) {
            Box(Modifier.padding(padding).padding(16.dp)) {
                EmptyStateBanner(
                    title = strings.noDataYet,
                    subtitle = strings.suppliers,
                    actionLabel = "+ ${strings.supplier}",
                    onAction = { editingSupplier = null; showEditor = true }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(suppliers, key = { it.id }) { sup ->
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
                                    Text(sup.name, style = MaterialTheme.typography.titleMedium)
                                    if (sup.phone.isNotBlank()) Text(sup.phone, style = MaterialTheme.typography.bodySmall)
                                    if (sup.address.isNotBlank()) Text(sup.address, style = MaterialTheme.typography.bodySmall)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    StatusBadge(
                                        text = "${Formatters.formatMoney(sup.balanceAfn, "AFN")} / ${Formatters.formatMoney(sup.balanceUsd, "USD")}",
                                        isPositive = sup.balanceAfn <= 0.0 && sup.balanceUsd <= 0.0,
                                        isWarning = sup.balanceAfn > 0.0 || sup.balanceUsd > 0.0
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Bought: ${Formatters.formatMoney(sup.totalPurchasedAfn, "AFN")}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { paymentSupplier = sup }, modifier = Modifier.height(48.dp)) {
                                    Icon(Icons.Default.Payments, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.recordPayment)
                                }
                                OutlinedButton(onClick = { ledgerSupplier = sup }, modifier = Modifier.height(48.dp)) {
                                    Text(strings.ledger)
                                }
                                IconButton(onClick = { editingSupplier = sup; showEditor = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = strings.edit)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        var name by remember { mutableStateOf(editingSupplier?.name ?: "") }
        var phone by remember { mutableStateOf(editingSupplier?.phone ?: "") }
        var address by remember { mutableStateOf(editingSupplier?.address ?: "") }

        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (editingSupplier == null) "+ ${strings.supplier}" else strings.edit) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(strings.supplier) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.phone) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(strings.address) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.saveSupplier(editingSupplier?.id, name, phone, address) { showEditor = false } },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.height(48.dp)
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
            }
        )
    }

    paymentSupplier?.let { sup ->
        PartyPaymentDialog(
            title = "${strings.recordPayment}: ${sup.name}",
            strings = strings,
            onDismiss = { paymentSupplier = null },
            onConfirm = { amount, currency, notes ->
                viewModel.recordSupplierPayment(sup.id, amount, currency, rate, notes) {
                    paymentSupplier = null
                }
            }
        )
    }

    ledgerSupplier?.let { sup ->
        val partyLedgers = ledgers.filter { it.partyId == sup.id }
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        val partyEntries = entries.filter { it.supplierId == sup.id }
            .sortedByDescending { it.purchaseDateMillis }
        AlertDialog(
            onDismissRequest = { ledgerSupplier = null },
            title = { Text("${sup.name} • ${strings.ledger}") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(320.dp)) {
                    items(partyEntries, key = { "e_${it.id}" }) { e ->
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${e.invoiceNumber} • ${Formatters.formatDate(e.purchaseDateMillis)}", style = MaterialTheme.typography.bodySmall)
                                Text(Formatters.formatMoney(e.grandTotal, e.currency), style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily))
                            }
                        }
                    }
                    items(partyLedgers, key = { "l_${it.id}" }) { l ->
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${l.entryType} • ${l.referenceNumber}", style = MaterialTheme.typography.bodySmall)
                                Text(Formatters.formatMoney(l.amount, l.currency), style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { ledgerSupplier = null }, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun PartyPaymentDialog(
    title: String,
    strings: AppStrings,
    onDismiss: () -> Unit,
    onConfirm: (Double, String, String) -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("AFN") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("AFN", "USD").forEach { c ->
                        FilterChip(
                            selected = currency == c,
                            onClick = { currency = c },
                            label = { Text(c) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("${strings.amount} ($currency)") },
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
            }
        },
        confirmButton = {
            val amt = amountText.toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onConfirm(amt, currency, notes) },
                enabled = amt > 0.0,
                modifier = Modifier.height(48.dp)
            ) { Text(strings.confirm) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
        }
    )
}
