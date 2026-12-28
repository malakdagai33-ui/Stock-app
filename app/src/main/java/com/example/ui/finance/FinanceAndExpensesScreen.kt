package com.example.ui.finance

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Receipt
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.AppPermission
import com.example.data.Expense
import com.example.data.LedgerEntry
import com.example.data.Shop
import com.example.data.UiState
import com.example.ui.DashboardMetrics
import com.example.ui.SmartStockViewModel
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.MetricCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ProfitGreen
import com.example.ui.theme.WarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    strings: AppStrings,
    shop: Shop?,
    activeCurrency: String,
    expensesState: UiState<List<Expense>>,
    permissions: Set<AppPermission>,
    viewModel: SmartStockViewModel,
    onBack: () -> Unit
) {
    val rate = shop?.usdToAfnRate ?: 70.0
    val expenses = (expensesState as? UiState.Success)?.data.orEmpty()
        .sortedByDescending { it.expenseDateMillis }
    val canManage = AppPermission.MANAGE_EXPENSES in permissions || AppPermission.STOCK_IN in permissions
    val canReverse = AppPermission.CANCEL_TRANSACTIONS in permissions

    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.expenses) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            if (canManage) {
                FloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = strings.addExpense)
                }
            }
        }
    ) { padding ->
        if (expenses.isEmpty()) {
            Box(Modifier.padding(padding).padding(16.dp)) {
                EmptyStateBanner(
                    title = strings.noDataYet,
                    subtitle = strings.expenses,
                    actionLabel = if (canManage) strings.addExpense else null,
                    onAction = if (canManage) { { showAddDialog = true } } else null
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val activeTotalAfn = expenses.filter { it.status == "ACTIVE" }.sumOf { it.amountAfn }
                item {
                    MetricCard(
                        title = strings.expenses,
                        value = Formatters.formatMoney(
                            Formatters.convertFromAfn(activeTotalAfn, activeCurrency, rate),
                            activeCurrency
                        ),
                        icon = Icons.Default.Receipt,
                        accentColor = WarningAmber
                    )
                }
                items(expenses, key = { it.id }) { exp ->
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${exp.category} • ${exp.description}", style = MaterialTheme.typography.titleSmall)
                                Text(Formatters.formatDate(exp.expenseDateMillis), style = MaterialTheme.typography.bodySmall)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    Formatters.formatMoney(exp.amount, exp.currency),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily)
                                )
                                StatusBadge(
                                    text = if (exp.status == "ACTIVE") strings.confirmed else strings.reversed,
                                    isPositive = exp.status == "ACTIVE"
                                )
                                if (canReverse && exp.status == "ACTIVE") {
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedButton(
                                        onClick = { viewModel.reverseExpense(exp.id) },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(strings.cancelTransaction)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var category by remember { mutableStateOf("Rent & Utilities") }
        var amountText by remember { mutableStateOf("") }
        var currency by remember { mutableStateOf(activeCurrency) }
        var description by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(strings.addExpense) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text(strings.category) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("AFN", "USD").forEach { c ->
                            FilterChip(selected = currency == c, onClick = { currency = c }, label = { Text(c) }, modifier = Modifier.height(48.dp))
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
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text(strings.description) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                val amt = amountText.toDoubleOrNull() ?: 0.0
                Button(
                    onClick = {
                        viewModel.recordExpense(category, amt, currency, rate, System.currentTimeMillis(), description) {
                            showAddDialog = false
                        }
                    },
                    enabled = amt > 0.0,
                    modifier = Modifier.height(48.dp)
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinancialsScreen(
    strings: AppStrings,
    shop: Shop?,
    activeCurrency: String,
    metrics: DashboardMetrics,
    ledgerState: UiState<List<LedgerEntry>>,
    onBack: () -> Unit
) {
    val rate = shop?.usdToAfnRate ?: 70.0
    val ledgers = (ledgerState as? UiState.Success)?.data.orEmpty()
        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

    fun display(afn: Double) = Formatters.formatMoney(Formatters.convertFromAfn(afn, activeCurrency, rate), activeCurrency)

    val netDailyProfitAfn = metrics.todaysProfitAfn - metrics.todaysExpensesAfn

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.financials) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        title = strings.cashBalance,
                        value = display(metrics.cashBalanceAfn),
                        icon = Icons.Default.AccountBalanceWallet,
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = strings.netProfit,
                        value = display(netDailyProfitAfn),
                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                        accentColor = ProfitGreen,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        title = strings.customerReceivables,
                        value = display(metrics.receivablesAfn),
                        icon = Icons.Default.ArrowDownward,
                        accentColor = ProfitGreen,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = strings.supplierPayables,
                        value = display(metrics.payablesAfn),
                        icon = Icons.Default.ArrowUpward,
                        accentColor = WarningAmber,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        title = strings.dailyIncome,
                        value = display(metrics.todaysSalesAfn),
                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = strings.dailyExpenses,
                        value = display(metrics.todaysExpensesAfn),
                        icon = Icons.Default.Receipt,
                        accentColor = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                Text(strings.ledger, style = MaterialTheme.typography.titleMedium)
            }
            if (ledgers.isEmpty()) {
                item { EmptyStateBanner(title = strings.noDataYet, subtitle = strings.ledger) }
            } else {
                items(ledgers, key = { it.id }) { entry ->
                    val isIn = entry.direction == "IN"
                    Surface(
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
                                Text("${entry.entryType} • ${entry.partyName}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${entry.referenceNumber} • ${Formatters.formatDateTime(entry.createdAt?.toDate()?.time ?: 0L)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!entry.notes.isNullOrBlank()) {
                                    Text(entry.notes, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            StatusBadge(
                                text = (if (isIn) "+" else "-") + Formatters.formatMoney(entry.amount, entry.currency),
                                isPositive = isIn
                            )
                        }
                    }
                }
            }
        }
    }
}
