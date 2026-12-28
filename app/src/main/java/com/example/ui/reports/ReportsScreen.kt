package com.example.ui.reports

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.AppStrings
import com.example.core.ExportAndPrintHelper
import com.example.core.Formatters
import com.example.data.Customer
import com.example.data.Expense
import com.example.data.Product
import com.example.data.Sale
import com.example.data.Shop
import com.example.data.StockEntry
import com.example.data.Supplier
import com.example.data.UiState
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Calendar

enum class ReportType(val label: String) {
    DAILY_SALES("Daily Sales"),
    WEEKLY_MONTHLY_SALES("Weekly & Monthly"),
    PURCHASES("Purchases"),
    PRODUCT_SALES("Product-Wise Sales"),
    PROFIT("Profit & Loss"),
    INVENTORY("Inventory"),
    CUSTOMER_BALANCES("Customer Balances"),
    SUPPLIER_BALANCES("Supplier Balances"),
    EXPENSES("Expenses")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    strings: AppStrings,
    shop: Shop?,
    activeCurrency: String,
    productsState: UiState<List<Product>>,
    salesState: UiState<List<Sale>>,
    stockEntriesState: UiState<List<StockEntry>>,
    customersState: UiState<List<Customer>>,
    suppliersState: UiState<List<Supplier>>,
    expensesState: UiState<List<Expense>>,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val rate = shop?.usdToAfnRate ?: 70.0
    var selectedType by remember { mutableStateOf(ReportType.DAILY_SALES) }

    val products = (productsState as? UiState.Success)?.data.orEmpty()
    val sales = (salesState as? UiState.Success)?.data.orEmpty().filter { it.status == "CONFIRMED" }
    val entries = (stockEntriesState as? UiState.Success)?.data.orEmpty().filter { it.status == "CONFIRMED" }
    val customers = (customersState as? UiState.Success)?.data.orEmpty()
    val suppliers = (suppliersState as? UiState.Success)?.data.orEmpty()
    val expenses = (expensesState as? UiState.Success)?.data.orEmpty().filter { it.status == "ACTIVE" }

    val reportData = remember(selectedType, products, sales, entries, customers, suppliers, expenses, activeCurrency, rate) {
        buildReportContent(selectedType, products, sales, entries, customers, suppliers, expenses, activeCurrency, rate)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.reports) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ReportType.entries) { type ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = type },
                        label = { Text(type.label) },
                        modifier = Modifier.height(48.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val lines = listOf(reportData.headers.joinToString(" | ")) +
                            reportData.rows.map { it.joinToString(" | ") }
                        val pdf = ExportAndPrintHelper.generateTextPdfFile(
                            context,
                            "smartstock_${selectedType.name.lowercase()}",
                            "${shop?.name ?: "SmartStock"} - ${selectedType.label}",
                            reportData.summary,
                            lines
                        )
                        ExportAndPrintHelper.shareFile(context, pdf, "application/pdf", strings.exportPdf)
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_pdf_button")
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.exportPdf)
                }
                OutlinedButton(
                    onClick = {
                        val csv = ExportAndPrintHelper.generateCsvFile(
                            context,
                            "smartstock_${selectedType.name.lowercase()}",
                            reportData.headers,
                            reportData.rows
                        )
                        ExportAndPrintHelper.shareFile(context, csv, "text/csv", strings.exportExcel)
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_excel_button")
                ) {
                    Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.exportExcel)
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    text = reportData.summary,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier.padding(12.dp)
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(reportData.rows.size) { idx ->
                    val row = reportData.rows[idx]
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            row.forEachIndexed { colIdx, cell ->
                                val header = reportData.headers.getOrElse(colIdx) { "" }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(header, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(cell, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class BuiltReport(
    val summary: String,
    val headers: List<String>,
    val rows: List<List<String>>
)

private fun buildReportContent(
    type: ReportType,
    products: List<Product>,
    sales: List<Sale>,
    entries: List<StockEntry>,
    customers: List<Customer>,
    suppliers: List<Supplier>,
    expenses: List<Expense>,
    currency: String,
    rate: Double
): BuiltReport {
    fun fmtAfn(afn: Double) = Formatters.formatMoney(Formatters.convertFromAfn(afn, currency, rate), currency)
    val now = System.currentTimeMillis()
    val startOfDay = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    return when (type) {
        ReportType.DAILY_SALES -> {
            val today = sales.filter { (it.createdAt?.toDate()?.time ?: 0L) >= startOfDay }
            val totalAfn = today.sumOf { Formatters.convertToAfn(it.grandTotal, it.currency, it.exchangeRate) }
            BuiltReport(
                summary = "Today: ${today.size} sales • ${fmtAfn(totalAfn)}",
                headers = listOf("Invoice", "Customer", "Method", "Total"),
                rows = today.map { listOf(it.invoiceNumber, it.customerName, it.paymentMethod, Formatters.formatMoney(it.grandTotal, it.currency)) }
            )
        }
        ReportType.WEEKLY_MONTHLY_SALES -> {
            val weekAgo = now - 7L * 86_400_000L
            val monthAgo = now - 30L * 86_400_000L
            val weeklyAfn = sales.filter { (it.createdAt?.toDate()?.time ?: 0L) >= weekAgo }
                .sumOf { Formatters.convertToAfn(it.grandTotal, it.currency, it.exchangeRate) }
            val monthly = sales.filter { (it.createdAt?.toDate()?.time ?: 0L) >= monthAgo }
            val monthlyAfn = monthly.sumOf { Formatters.convertToAfn(it.grandTotal, it.currency, it.exchangeRate) }
            BuiltReport(
                summary = "7d: ${fmtAfn(weeklyAfn)}  |  30d: ${fmtAfn(monthlyAfn)}",
                headers = listOf("Invoice", "Date", "Customer", "Total"),
                rows = monthly.map {
                    listOf(
                        it.invoiceNumber,
                        Formatters.formatDate(it.createdAt?.toDate()?.time ?: 0L),
                        it.customerName,
                        Formatters.formatMoney(it.grandTotal, it.currency)
                    )
                }
            )
        }
        ReportType.PURCHASES -> {
            val totalAfn = entries.sumOf { Formatters.convertToAfn(it.grandTotal, it.currency, it.exchangeRate) }
            BuiltReport(
                summary = "${entries.size} purchases • Total: ${fmtAfn(totalAfn)}",
                headers = listOf("Invoice", "Supplier", "Total", "Balance"),
                rows = entries.map {
                    listOf(it.invoiceNumber, it.supplierName, Formatters.formatMoney(it.grandTotal, it.currency), Formatters.formatMoney(it.remainingBalance, it.currency))
                }
            )
        }
        ReportType.PRODUCT_SALES -> {
            val grouped = mutableMapOf<String, Pair<Double, Double>>()
            sales.forEach { sale ->
                sale.parsedItems().forEach { item ->
                    val prev = grouped[item.productName] ?: (0.0 to 0.0)
                    val revAfn = Formatters.convertToAfn(item.lineTotal, sale.currency, sale.exchangeRate)
                    grouped[item.productName] = (prev.first + item.qty) to (prev.second + revAfn)
                }
            }
            val rows = grouped.entries.sortedByDescending { it.value.second }.map { (name, stats) ->
                listOf(name, Formatters.formatQty(stats.first), fmtAfn(stats.second))
            }
            BuiltReport(
                summary = "${rows.size} products sold",
                headers = listOf("Product", "Qty Sold", "Revenue"),
                rows = rows
            )
        }
        ReportType.PROFIT -> {
            val grossSalesAfn = sales.sumOf { Formatters.convertToAfn(it.grandTotal, it.currency, it.exchangeRate) }
            val grossProfitAfn = sales.sumOf { it.estimatedProfitAfn }
            val expAfn = expenses.sumOf { it.amountAfn }
            val netProfitAfn = grossProfitAfn - expAfn
            BuiltReport(
                summary = "Gross Profit: ${fmtAfn(grossProfitAfn)} • Net: ${fmtAfn(netProfitAfn)}",
                headers = listOf("Metric", "Amount"),
                rows = listOf(
                    listOf("Total Confirmed Sales", fmtAfn(grossSalesAfn)),
                    listOf("Gross Sales Profit", fmtAfn(grossProfitAfn)),
                    listOf("Total Operating Expenses", fmtAfn(expAfn)),
                    listOf("Net Profit", fmtAfn(netProfitAfn))
                )
            )
        }
        ReportType.INVENTORY -> {
            val valAfn = products.filter { it.active }.sumOf { it.stockQty * it.purchasePriceAfn }
            BuiltReport(
                summary = "${products.size} items • Valuation: ${fmtAfn(valAfn)}",
                headers = listOf("Product", "SKU", "Stock", "Cost Val"),
                rows = products.map {
                    listOf(it.name, it.sku, "${Formatters.formatQty(it.stockQty)} ${it.unit}", fmtAfn(it.stockQty * it.purchasePriceAfn))
                }
            )
        }
        ReportType.CUSTOMER_BALANCES -> {
            val totalAfn = customers.sumOf { it.balanceAfn + it.balanceUsd * rate }
            BuiltReport(
                summary = "Total Receivables: ${fmtAfn(totalAfn)}",
                headers = listOf("Customer", "Phone", "AFN Bal", "USD Bal"),
                rows = customers.map {
                    listOf(it.name, it.phone, Formatters.formatMoney(it.balanceAfn, "AFN"), Formatters.formatMoney(it.balanceUsd, "USD"))
                }
            )
        }
        ReportType.SUPPLIER_BALANCES -> {
            val totalAfn = suppliers.sumOf { it.balanceAfn + it.balanceUsd * rate }
            BuiltReport(
                summary = "Total Payables: ${fmtAfn(totalAfn)}",
                headers = listOf("Supplier", "Phone", "AFN Bal", "USD Bal"),
                rows = suppliers.map {
                    listOf(it.name, it.phone, Formatters.formatMoney(it.balanceAfn, "AFN"), Formatters.formatMoney(it.balanceUsd, "USD"))
                }
            )
        }
        ReportType.EXPENSES -> {
            val totalAfn = expenses.sumOf { it.amountAfn }
            BuiltReport(
                summary = "${expenses.size} expenses • Total: ${fmtAfn(totalAfn)}",
                headers = listOf("Date", "Category", "Description", "Amount"),
                rows = expenses.map {
                    listOf(Formatters.formatDate(it.expenseDateMillis), it.category, it.description, Formatters.formatMoney(it.amount, it.currency))
                }
            )
        }
    }
}
