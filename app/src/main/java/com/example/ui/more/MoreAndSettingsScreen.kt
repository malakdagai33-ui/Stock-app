package com.example.ui.more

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.AppStrings
import com.example.core.ExportAndPrintHelper
import com.example.core.Formatters
import com.example.core.ThemeMode
import com.example.data.AppPermission
import com.example.data.AuditLog
import com.example.data.Customer
import com.example.data.Expense
import com.example.data.Product
import com.example.data.Sale
import com.example.data.Shop
import com.example.data.StaffMember
import com.example.data.StockEntry
import com.example.data.Supplier
import com.example.data.UiState
import com.example.data.UserRole
import com.example.ui.SmartStockViewModel
import com.example.ui.components.StatusBadge
import com.example.ui.theme.JetBrainsMonoFamily

enum class MoreDestination {
    HUB, CUSTOMERS, SUPPLIERS, EXPENSES, FINANCIALS, REPORTS, ROLES, AUDIT_LOGS, SETTINGS
}

@Composable
fun MoreHubScreen(
    strings: AppStrings,
    currentRole: UserRole,
    permissions: Set<AppPermission>,
    userDisplayName: String,
    userEmail: String,
    onNavigate: (MoreDestination) -> Unit,
    onSignOut: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(userDisplayName.ifBlank { "Shop User" }, style = MaterialTheme.typography.titleMedium)
                        Text(userEmail, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        StatusBadge(text = "${strings.roleLabel}: ${currentRole.displayName}", isPositive = true)
                    }
                    IconButton(onClick = onSignOut, modifier = Modifier.testTag("sign_out_button")) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = strings.signOut)
                    }
                }
            }
        }

        if (AppPermission.MANAGE_CUSTOMERS in permissions) {
            item { HubTile(strings.customers, Icons.Default.People, "hub_customers") { onNavigate(MoreDestination.CUSTOMERS) } }
        }
        if (AppPermission.MANAGE_SUPPLIERS in permissions) {
            item { HubTile(strings.suppliers, Icons.Default.LocalShipping, "hub_suppliers") { onNavigate(MoreDestination.SUPPLIERS) } }
        }
        if (AppPermission.MANAGE_EXPENSES in permissions || AppPermission.STOCK_IN in permissions) {
            item { HubTile(strings.expenses, Icons.Default.Receipt, "hub_expenses") { onNavigate(MoreDestination.EXPENSES) } }
        }
        if (AppPermission.VIEW_FINANCE in permissions) {
            item { HubTile(strings.financials, Icons.Default.AccountBalanceWallet, "hub_financials") { onNavigate(MoreDestination.FINANCIALS) } }
        }
        if (AppPermission.VIEW_REPORTS in permissions) {
            item { HubTile(strings.reports, Icons.Default.Assessment, "hub_reports") { onNavigate(MoreDestination.REPORTS) } }
        }
        item { HubTile(strings.staffRoles, Icons.Default.Security, "hub_roles") { onNavigate(MoreDestination.ROLES) } }
        item { HubTile(strings.auditLogs, Icons.Default.History, "hub_audit_logs") { onNavigate(MoreDestination.AUDIT_LOGS) } }
        item { HubTile(strings.settings, Icons.Default.Settings, "hub_settings") { onNavigate(MoreDestination.SETTINGS) } }
    }
}

@Composable
private fun HubTile(title: String, icon: ImageVector, tag: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag(tag)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RolesScreen(
    strings: AppStrings,
    staffState: UiState<List<StaffMember>>,
    currentRole: UserRole,
    roleOverride: UserRole?,
    permissions: Set<AppPermission>,
    viewModel: SmartStockViewModel,
    onBack: () -> Unit
) {
    val staff = (staffState as? UiState.Success)?.data.orEmpty()
    val canManageRoles = AppPermission.MANAGE_ROLES in permissions || roleOverride != null
    var showAddStaff by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.staffRoles) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            if (AppPermission.MANAGE_ROLES in permissions) {
                FloatingActionButton(onClick = { showAddStaff = true }) {
                    Icon(Icons.Default.Add, contentDescription = strings.staffRoles)
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (canManageRoles) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Terminal Role Mode (${currentRole.displayName})", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                UserRole.entries.take(2).forEach { r ->
                                    FilterChip(
                                        selected = currentRole == r,
                                        onClick = { viewModel.setRolePreview(if (r == UserRole.SUPER_ADMIN) null else r) },
                                        label = { Text(r.displayName) },
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                UserRole.entries.drop(2).forEach { r ->
                                    FilterChip(
                                        selected = currentRole == r,
                                        onClick = { viewModel.setRolePreview(r) },
                                        label = { Text(r.displayName) },
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(staff, key = { it.id }) { member ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(member.name, style = MaterialTheme.typography.titleSmall)
                            Text(member.email, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${member.permissions.size} permissions",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        StatusBadge(text = UserRole.safeValueOf(member.role).displayName, isPositive = member.active)
                    }
                }
            }
        }
    }

    if (showAddStaff) {
        var name by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var selectedRole by remember { mutableStateOf(UserRole.CASHIER) }
        AlertDialog(
            onDismissRequest = { showAddStaff = false },
            title = { Text(strings.staffRoles) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    UserRole.entries.filter { it != UserRole.SUPER_ADMIN }.forEach { r ->
                        FilterChip(
                            selected = selectedRole == r,
                            onClick = { selectedRole = r },
                            label = { Text(r.displayName) },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveStaffMember(
                            null, name, email, selectedRole,
                            AppPermission.defaultForRole(selectedRole), true
                        ) { showAddStaff = false }
                    },
                    enabled = name.isNotBlank() && email.contains("@"),
                    modifier = Modifier.height(48.dp)
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showAddStaff = false }, modifier = Modifier.height(48.dp)) { Text(strings.cancel) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditLogsScreen(
    strings: AppStrings,
    auditLogsState: UiState<List<AuditLog>>,
    onBack: () -> Unit
) {
    val logs = (auditLogsState as? UiState.Success)?.data.orEmpty()
        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.auditLogs) },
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(logs, key = { it.id }) { log ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(log.action, style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily))
                            Text(
                                Formatters.formatDateTime(log.createdAt?.toDate()?.time ?: 0L),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(log.summary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${log.actorName} (${log.actorRole})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    strings: AppStrings,
    shop: Shop?,
    currentLanguage: AppLanguage,
    themeMode: ThemeMode,
    products: List<Product>,
    suppliers: List<Supplier>,
    customers: List<Customer>,
    sales: List<Sale>,
    stockEntries: List<StockEntry>,
    expenses: List<Expense>,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    viewModel: SmartStockViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var shopName by remember(shop?.name) { mutableStateOf(shop?.name ?: "SmartStock Shop") }
    var defaultCurrency by remember(shop?.defaultCurrency) { mutableStateOf(shop?.defaultCurrency ?: "AFN") }
    var rateText by remember(shop?.usdToAfnRate) { mutableStateOf((shop?.usdToAfnRate ?: 70.0).toString()) }
    var thresholdText by remember(shop?.lowStockDefaultThreshold) { mutableStateOf((shop?.lowStockDefaultThreshold ?: 10L).toString()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.settings) },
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(strings.language, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = currentLanguage == lang,
                            onClick = { onSelectLanguage(lang) },
                            label = { Text(lang.nativeName) },
                            modifier = Modifier.height(48.dp).testTag("lang_${lang.code}")
                        )
                    }
                }
            }

            item {
                Text(strings.theme, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { onSelectTheme(mode) },
                            label = { Text(mode.name) },
                            modifier = Modifier.height(48.dp).testTag("theme_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(value = shopName, onValueChange = { shopName = it }, label = { Text("Shop Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("AFN", "USD").forEach { c ->
                                FilterChip(selected = defaultCurrency == c, onClick = { defaultCurrency = c }, label = { Text(c) }, modifier = Modifier.height(48.dp))
                            }
                        }
                        OutlinedTextField(
                            value = rateText,
                            onValueChange = { rateText = it },
                            label = { Text(strings.exchangeRateLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = thresholdText,
                            onValueChange = { thresholdText = it },
                            label = { Text(strings.minStockAlert) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                viewModel.updateShopSettings(
                                    shopName = shopName,
                                    defaultCurrency = defaultCurrency,
                                    usdToAfnRate = rateText.toDoubleOrNull() ?: 70.0,
                                    lowStockThreshold = thresholdText.toLongOrNull() ?: 10L
                                ) {
                                    viewModel.postBanner("Settings saved")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text(strings.save)
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = {
                        val file = ExportAndPrintHelper.createBackupFile(
                            context, shop, products, suppliers, customers, sales, stockEntries, expenses
                        )
                        viewModel.markBackupCompleted {
                            ExportAndPrintHelper.shareFile(context, file, "application/json", strings.backupNow)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("backup_now_button")
                ) {
                    Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.backupNow)
                }
                shop?.lastBackupAt?.toDate()?.time?.let { ts ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Last backup: ${Formatters.formatDateTime(ts)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
