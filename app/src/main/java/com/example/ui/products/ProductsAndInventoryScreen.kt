package com.example.ui.products

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.AppPermission
import com.example.data.Product
import com.example.data.Shop
import com.example.data.StockMovement
import com.example.data.UiState
import com.example.ui.SmartStockViewModel
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.MetricCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ProfitGreen
import com.example.ui.theme.WarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductsAndInventoryScreen(
    strings: AppStrings,
    shop: Shop?,
    activeCurrency: String,
    productsState: UiState<List<Product>>,
    movementsState: UiState<List<StockMovement>>,
    permissions: Set<AppPermission>,
    viewModel: SmartStockViewModel
) {
    val rate = shop?.usdToAfnRate ?: 70.0
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var showCreateProductDialog by remember { mutableStateOf(false) }
    var adjustingProduct by remember { mutableStateOf<Product?>(null) }
    var showLowStockOnly by remember { mutableStateOf(false) }
    var movementFilter by remember { mutableStateOf("ALL") }

    val canManageProducts = AppPermission.MANAGE_PRODUCTS in permissions
    val products = (productsState as? UiState.Success)?.data.orEmpty()
    val movements = (movementsState as? UiState.Success)?.data.orEmpty()
        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

    val filteredProducts = remember(products, searchQuery, showLowStockOnly) {
        products.filter { p ->
            val q = searchQuery.trim()
            val matchesSearch = q.isEmpty() ||
                p.name.contains(q, ignoreCase = true) ||
                p.sku.contains(q, ignoreCase = true) ||
                p.category.contains(q, ignoreCase = true)
            val matchesLow = !showLowStockOnly || (p.active && p.stockQty <= p.minStockAlert)
            matchesSearch && matchesLow
        }.sortedByDescending { it.active }
    }

    Scaffold(
        floatingActionButton = {
            if (canManageProducts && selectedTab == 0) {
                FloatingActionButton(
                    onClick = {
                        editingProduct = null
                        showCreateProductDialog = true
                    },
                    modifier = Modifier.testTag("fab_add_product")
                ) {
                    Icon(Icons.Default.Add, contentDescription = strings.addProduct)
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(strings.products) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(strings.navInventory) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(strings.stockInHistory) }
                )
            }

            when (selectedTab) {
                0 -> {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(strings.searchProductsHint) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("product_search_input")
                            )
                            Surface(
                                onClick = { showScanner = true },
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .size(54.dp)
                                    .testTag("product_scan_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        FilterChip(
                            selected = showLowStockOnly,
                            onClick = { showLowStockOnly = !showLowStockOnly },
                            label = { Text(strings.lowStockAlerts) },
                            modifier = Modifier.height(48.dp)
                        )
                    }

                    when (productsState) {
                        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        is UiState.Error -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                            Text(productsState.message, color = MaterialTheme.colorScheme.error)
                        }
                        is UiState.Success -> {
                            if (filteredProducts.isEmpty()) {
                                Box(Modifier.padding(16.dp)) {
                                    EmptyStateBanner(
                                        title = strings.noDataYet,
                                        subtitle = strings.searchProductsHint,
                                        actionLabel = if (canManageProducts) strings.addProduct else null,
                                        onAction = if (canManageProducts) { { showCreateProductDialog = true } } else null
                                    )
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(filteredProducts, key = { it.id }) { prod ->
                                        ProductItemCard(
                                            product = prod,
                                            activeCurrency = activeCurrency,
                                            rate = rate,
                                            strings = strings,
                                            canEdit = canManageProducts,
                                            onEdit = {
                                                editingProduct = prod
                                                showCreateProductDialog = true
                                            },
                                            onAdjust = { adjustingProduct = prod },
                                            onToggleActive = { viewModel.toggleProductActive(prod) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    val activeProds = products.filter { it.active }
                    val valuationAfn = activeProds.sumOf { it.stockQty * it.purchasePriceAfn }
                    val retailValAfn = activeProds.sumOf { it.stockQty * it.sellingPriceAfn }
                    val totalDamaged = products.sumOf { it.damagedQty }
                    val totalExpired = products.sumOf { it.expiredQty }

                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard(
                                    title = strings.inventoryValuation,
                                    value = Formatters.formatMoney(
                                        Formatters.convertFromAfn(valuationAfn, activeCurrency, rate),
                                        activeCurrency
                                    ),
                                    subtitle = "Retail: ${Formatters.formatMoney(Formatters.convertFromAfn(retailValAfn, activeCurrency, rate), activeCurrency)}",
                                    icon = Icons.Default.Inventory,
                                    accentColor = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricCard(
                                    title = "${strings.damaged} / ${strings.expired}",
                                    value = "${Formatters.formatQty(totalDamaged)} / ${Formatters.formatQty(totalExpired)}",
                                    icon = Icons.Default.Build,
                                    accentColor = WarningAmber,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        items(activeProds, key = { it.id }) { prod ->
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
                                    Column(Modifier.weight(1f)) {
                                        Text(prod.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${prod.sku} • ${prod.category}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "Val: ${Formatters.formatMoney(Formatters.convertFromAfn(prod.stockQty * prod.purchasePriceAfn, activeCurrency, rate), activeCurrency)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StatusBadge(
                                            text = "${Formatters.formatQty(prod.stockQty)} ${prod.unit}",
                                            isPositive = prod.stockQty > prod.minStockAlert,
                                            isWarning = prod.stockQty <= prod.minStockAlert
                                        )
                                        if (canManageProducts) {
                                            IconButton(onClick = { adjustingProduct = prod }) {
                                                Icon(Icons.Default.Build, contentDescription = strings.stockAdjustment)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    val filteredMovements = remember(movements, movementFilter) {
                        when (movementFilter) {
                            "IN" -> movements.filter { it.qtyDelta >= 0 }
                            "OUT" -> movements.filter { it.qtyDelta < 0 }
                            else -> movements
                        }
                    }
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("ALL" to "All", "IN" to strings.stockInHistory, "OUT" to strings.stockOutHistory).forEach { (key, label) ->
                                FilterChip(
                                    selected = movementFilter == key,
                                    onClick = { movementFilter = key },
                                    label = { Text(label) },
                                    modifier = Modifier.height(48.dp)
                                )
                            }
                        }
                        if (filteredMovements.isEmpty()) {
                            Box(Modifier.padding(16.dp)) {
                                EmptyStateBanner(title = strings.noDataYet, subtitle = strings.stockInHistory)
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredMovements, key = { it.id }) { mov ->
                                    val isPositive = mov.qtyDelta >= 0
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(mov.productName, style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    "${mov.movementType} • ${mov.referenceNumber}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (!mov.reason.isNullOrBlank()) {
                                                    Text(mov.reason, style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                StatusBadge(
                                                    text = (if (isPositive) "+" else "") + Formatters.formatQty(mov.qtyDelta),
                                                    isPositive = isPositive
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    "Bal: ${Formatters.formatQty(mov.qtyAfter)}",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                                                )
                                            }
                                        }
                                    }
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
                searchQuery = code
                showScanner = false
            },
            onDismiss = { showScanner = false }
        )
    }

    if (showCreateProductDialog) {
        ProductEditorDialog(
            strings = strings,
            existing = editingProduct,
            rate = rate,
            onDismiss = { showCreateProductDialog = false },
            onSave = { name, sku, category, unit, pPrice, sPrice, curr, initQty, minAlert, imgUri ->
                val pAfn = Formatters.convertToAfn(pPrice, curr, rate)
                val sAfn = Formatters.convertToAfn(sPrice, curr, rate)
                viewModel.saveProduct(
                    existingId = editingProduct?.id,
                    name = name,
                    sku = sku,
                    category = category,
                    unit = unit,
                    purchasePriceAfn = pAfn,
                    sellingPriceAfn = sAfn,
                    currency = curr,
                    initialStockQty = initQty,
                    minStockAlert = minAlert,
                    imageUri = imgUri,
                    active = editingProduct?.active ?: true,
                    onSuccess = { showCreateProductDialog = false }
                )
            }
        )
    }

    adjustingProduct?.let { prod ->
        StockAdjustmentDialog(
            strings = strings,
            product = prod,
            onDismiss = { adjustingProduct = null },
            onConfirm = { type, qty, reason ->
                viewModel.adjustStock(prod.id, type, qty, reason) {
                    adjustingProduct = null
                }
            }
        )
    }
}

@Composable
private fun ProductItemCard(
    product: Product,
    activeCurrency: String,
    rate: Double,
    strings: AppStrings,
    canEdit: Boolean,
    onEdit: () -> Unit,
    onAdjust: () -> Unit,
    onToggleActive: () -> Unit
) {
    val sellDisplay = Formatters.convertFromAfn(product.sellingPriceAfn, activeCurrency, rate)
    val costDisplay = Formatters.convertFromAfn(product.purchasePriceAfn, activeCurrency, rate)
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (product.active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                if (!product.imageUri.isNullOrBlank()) {
                    AsyncImage(
                        model = product.imageUri,
                        contentDescription = product.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text(
                        text = product.name.take(2).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        product.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    StatusBadge(
                        text = if (product.active) "${Formatters.formatQty(product.stockQty)} ${product.unit}" else strings.inactive,
                        isPositive = product.active && product.stockQty > product.minStockAlert,
                        isWarning = product.active && product.stockQty <= product.minStockAlert
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "SKU: ${product.sku} • ${product.category}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Sell: ${Formatters.formatMoney(sellDisplay, activeCurrency)}  |  Cost: ${Formatters.formatMoney(costDisplay, activeCurrency)}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                    color = ProfitGreen
                )
            }
            if (canEdit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onAdjust) {
                        Icon(Icons.Default.Build, contentDescription = strings.stockAdjustment)
                    }
                    Column {
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Default.Edit, contentDescription = strings.edit)
                        }
                        IconButton(onClick = onToggleActive) {
                            Icon(
                                Icons.Default.PowerSettingsNew,
                                contentDescription = if (product.active) strings.deactivate else strings.reactivate,
                                tint = if (product.active) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductEditorDialog(
    strings: AppStrings,
    existing: Product?,
    rate: Double,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Double, Double, String, Double, Double, String?) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var sku by remember { mutableStateOf(existing?.sku ?: "SKU-${System.currentTimeMillis().toString().takeLast(6)}") }
    var category by remember { mutableStateOf(existing?.category ?: "General") }
    var unit by remember { mutableStateOf(existing?.unit ?: "Piece") }
    var currency by remember { mutableStateOf(existing?.currency ?: "AFN") }
    var purchasePrice by remember {
        mutableStateOf(
            existing?.let {
                Formatters.convertFromAfn(it.purchasePriceAfn, it.currency, rate).toString()
            } ?: "0"
        )
    }
    var sellingPrice by remember {
        mutableStateOf(
            existing?.let {
                Formatters.convertFromAfn(it.sellingPriceAfn, it.currency, rate).toString()
            } ?: "0"
        )
    }
    var initialStock by remember { mutableStateOf(existing?.stockQty?.toString() ?: "0") }
    var minAlert by remember { mutableStateOf(existing?.minStockAlert?.toString() ?: "5") }
    var imageUri by remember { mutableStateOf(existing?.imageUri) }
    var showScanner by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { imageUri = it.toString() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) strings.addProduct else strings.edit) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.productName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("product_name_input")
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = sku,
                        onValueChange = { sku = it },
                        label = { Text(strings.skuBarcode) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("product_sku_input")
                    )
                    IconButton(onClick = { showScanner = true }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text(strings.category) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text(strings.unit) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = purchasePrice,
                        onValueChange = { purchasePrice = it },
                        label = { Text("${strings.purchasePrice} ($currency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sellingPrice,
                        onValueChange = { sellingPrice = it },
                        label = { Text("${strings.sellingPrice} ($currency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (existing == null) {
                        OutlinedTextField(
                            value = initialStock,
                            onValueChange = { initialStock = it },
                            label = { Text(strings.currentStock) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = minAlert,
                        onValueChange = { minAlert = it },
                        label = { Text(strings.minStockAlert) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (imageUri == null) strings.selectPhoto else "Photo Selected ✓")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name,
                        sku,
                        category,
                        unit,
                        purchasePrice.toDoubleOrNull() ?: 0.0,
                        sellingPrice.toDoubleOrNull() ?: 0.0,
                        currency,
                        initialStock.toDoubleOrNull() ?: 0.0,
                        minAlert.toDoubleOrNull() ?: 5.0,
                        imageUri
                    )
                },
                enabled = name.isNotBlank() && sku.isNotBlank(),
                modifier = Modifier.height(48.dp).testTag("save_product_button")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text(strings.cancel)
            }
        }
    )

    if (showScanner) {
        BarcodeScannerDialog(
            title = strings.scanBarcode,
            onScanned = {
                sku = it
                showScanner = false
            },
            onDismiss = { showScanner = false }
        )
    }
}

@Composable
private fun StockAdjustmentDialog(
    strings: AppStrings,
    product: Product,
    onDismiss: () -> Unit,
    onConfirm: (String, Double, String) -> Unit
) {
    var selectedType by remember { mutableStateOf("ADJUSTMENT_ADD") }
    var qty by remember { mutableStateOf("1") }
    var reason by remember { mutableStateOf("") }
    val types = listOf(
        "ADJUSTMENT_ADD" to strings.stockAdd,
        "ADJUSTMENT_SUB" to strings.stockSubtract,
        "DAMAGED" to strings.damaged,
        "EXPIRED" to strings.expired
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.stockAdjustment}: ${product.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${strings.currentStock}: ${Formatters.formatQty(product.stockQty)} ${product.unit}",
                    style = MaterialTheme.typography.labelLarge
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    types.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (code, label) ->
                                FilterChip(
                                    selected = selectedType == code,
                                    onClick = { selectedType = code },
                                    label = { Text(label) },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = qty,
                    onValueChange = { qty = it },
                    label = { Text(strings.qty) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(strings.notes) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val q = qty.toDoubleOrNull() ?: 0.0
                    if (q > 0.0) onConfirm(selectedType, q, reason)
                },
                enabled = (qty.toDoubleOrNull() ?: 0.0) > 0.0,
                modifier = Modifier.height(48.dp)
            ) {
                Text(strings.confirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text(strings.cancel)
            }
        }
    )
}
