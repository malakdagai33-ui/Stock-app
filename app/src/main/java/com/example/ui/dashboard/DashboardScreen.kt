package com.example.ui.dashboard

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
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.AppPermission
import com.example.data.Sale
import com.example.data.Shop
import com.example.data.StockEntry
import com.example.data.UiState
import com.example.ui.DashboardMetrics
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.MetricCard
import com.example.ui.components.SalesPurchasesChart
import com.example.ui.components.StatusBadge
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ProfitGreen
import com.example.ui.theme.WarningAmber
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    strings: AppStrings,
    shop: Shop?,
    activeCurrency: String,
    metrics: DashboardMetrics,
    salesState: UiState<List<Sale>>,
    stockEntriesState: UiState<List<StockEntry>>,
    permissions: Set<AppPermission>,
    onGoPos: () -> Unit,
    onGoStockIn: () -> Unit,
    onGoProducts: () -> Unit,
    onGoInventory: () -> Unit
) {
    val rate = shop?.usdToAfnRate ?: 70.0
    val sales = (salesState as? UiState.Success)?.data.orEmpty()
        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
    val entries = (stockEntriesState as? UiState.Success)?.data.orEmpty()
        .sortedByDescending { it.createdAt?.toDate()?.time ?: it.purchaseDateMillis }

    val chartData = remember(sales, entries, activeCurrency, rate) {
        val dayFmt = SimpleDateFormat("EEE", Locale.US)
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, -5)

        val labels = mutableListOf<String>()
        val sVals = mutableListOf<Double>()
        val pVals = mutableListOf<Double>()
        repeat(6) {
            val dayStart = cal.timeInMillis
            val dayEnd = dayStart + 86_400_000L
            labels += dayFmt.format(Date(dayStart))
            val daySaleAfn = sales.filter {
                it.status == "CONFIRMED" && (it.createdAt?.toDate()?.time ?: 0L) in dayStart until dayEnd
            }.sumOf { Formatters.convertToAfn(it.grandTotal, it.currency, it.exchangeRate) }
            val dayPurchAfn = entries.filter {
                it.status == "CONFIRMED" && (it.createdAt?.toDate()?.time ?: it.purchaseDateMillis) in dayStart until dayEnd
            }.sumOf { Formatters.convertToAfn(it.grandTotal, it.currency, it.exchangeRate) }

            sVals += Formatters.convertFromAfn(daySaleAfn, activeCurrency, rate)
            pVals += Formatters.convertFromAfn(dayPurchAfn, activeCurrency, rate)
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        Triple(labels, sVals, pVals)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Quick Actions
        item {
            Text(strings.quickActions, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (AppPermission.POS_SALE in permissions) {
                    Button(
                        onClick = onGoPos,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("quick_new_sale_button")
                    ) {
                        Icon(Icons.Default.PointOfSale, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.newSale, maxLines = 1)
                    }
                }
                if (AppPermission.STOCK_IN in permissions) {
                    FilledTonalButton(
                        onClick = onGoStockIn,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("quick_stock_in_button")
                    ) {
                        Icon(Icons.Default.AddBox, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.newStockIn, maxLines = 1)
                    }
                }
                if (AppPermission.MANAGE_PRODUCTS in permissions) {
                    FilledTonalButton(
                        onClick = onGoProducts,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("quick_add_product_button")
                    ) {
                        Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.products, maxLines = 1)
                    }
                }
            }
        }

        // KPI Grid Row 1
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    title = strings.totalProducts,
                    value = metrics.totalProducts.toString(),
                    icon = Icons.Default.Inventory2,
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                    onClick = onGoProducts
                )
                MetricCard(
                    title = strings.totalStockQty,
                    value = Formatters.formatQty(metrics.totalStockQty),
                    icon = Icons.Default.Warehouse,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f),
                    onClick = onGoInventory
                )
            }
        }

        // KPI Grid Row 2
        item {
            val salesDisplay = Formatters.convertFromAfn(metrics.todaysSalesAfn, activeCurrency, rate)
            val purchDisplay = Formatters.convertFromAfn(metrics.todaysPurchasesAfn, activeCurrency, rate)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    title = strings.todaysSales,
                    value = Formatters.formatMoney(salesDisplay, activeCurrency),
                    icon = Icons.Default.PointOfSale,
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = strings.todaysPurchases,
                    value = Formatters.formatMoney(purchDisplay, activeCurrency),
                    icon = Icons.Default.ShoppingBag,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Today's Profit & Low Stock KPIs
        item {
            val profitDisplay = Formatters.convertFromAfn(metrics.todaysProfitAfn, activeCurrency, rate)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    title = strings.todaysProfit,
                    value = Formatters.formatMoney(profitDisplay, activeCurrency),
                    icon = Icons.AutoMirrored.Filled.TrendingUp,
                    accentColor = ProfitGreen,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = strings.lowStockAlerts,
                    value = metrics.lowStockProducts.size.toString(),
                    icon = Icons.Default.WarningAmber,
                    accentColor = if (metrics.lowStockProducts.isNotEmpty()) WarningAmber else ProfitGreen,
                    modifier = Modifier.weight(1f),
                    onClick = onGoInventory
                )
            }
        }

        // 6-day Chart
        item {
            SalesPurchasesChart(
                labels = chartData.first,
                salesValues = chartData.second,
                purchaseValues = chartData.third,
                salesLabel = strings.todaysSales,
                purchasesLabel = strings.todaysPurchases
            )
        }

        // Low Stock Alerts Strip
        if (metrics.lowStockProducts.isNotEmpty()) {
            item {
                Text(strings.lowStockAlerts, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(metrics.lowStockProducts, key = { it.id }) { prod ->
                        Card(
                            onClick = onGoStockIn,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                            modifier = Modifier.width(190.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(prod.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "${Formatters.formatQty(prod.stockQty)} / ${Formatters.formatQty(prod.minStockAlert)} ${prod.unit}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Sales
        item {
            Text(strings.recentSales, style = MaterialTheme.typography.titleMedium)
        }
        if (sales.isEmpty()) {
            item {
                EmptyStateBanner(
                    title = strings.noDataYet,
                    subtitle = strings.emptyCartSubtitle,
                    actionLabel = if (AppPermission.POS_SALE in permissions) strings.newSale else null,
                    onAction = if (AppPermission.POS_SALE in permissions) onGoPos else null
                )
            }
        } else {
            items(sales.take(5), key = { it.id }) { sale ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${sale.invoiceNumber} • ${sale.customerName}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                Formatters.formatDateTime(sale.createdAt?.toDate()?.time ?: 0L),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                Formatters.formatMoney(sale.grandTotal, sale.currency),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily)
                            )
                            Spacer(Modifier.height(4.dp))
                            StatusBadge(
                                text = if (sale.status == "CONFIRMED") strings.confirmed else strings.cancelled,
                                isPositive = sale.status == "CONFIRMED"
                            )
                        }
                    }
                }
            }
        }

        // Recent Stock Entries
        item {
            Spacer(Modifier.height(4.dp))
            Text(strings.recentStockEntries, style = MaterialTheme.typography.titleMedium)
        }
        if (entries.isEmpty()) {
            item {
                Text(
                    strings.noDataYet,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(entries.take(5), key = { it.id }) { entry ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${entry.invoiceNumber} • ${entry.supplierName}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                Formatters.formatDate(entry.purchaseDateMillis),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                Formatters.formatMoney(entry.grandTotal, entry.currency),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily)
                            )
                            Spacer(Modifier.height(4.dp))
                            StatusBadge(
                                text = "${entry.parsedItems().size} items",
                                isPositive = true
                            )
                        }
                    }
                }
            }
        }
    }
}
