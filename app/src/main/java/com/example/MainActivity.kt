package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.core.AppLanguage
import com.example.core.AppPreferences
import com.example.core.PreferencesManager
import com.example.core.ThemeMode
import com.example.core.stringsFor
import com.example.data.SmartStockReadRepository
import com.example.data.SmartStockTxRepository
import com.example.data.UiState
import com.example.ui.SmartStockViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.components.CurrencyToggleChip
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.finance.ExpensesScreen
import com.example.ui.finance.FinancialsScreen
import com.example.ui.more.AuditLogsScreen
import com.example.ui.more.MoreDestination
import com.example.ui.more.MoreHubScreen
import com.example.ui.more.RolesScreen
import com.example.ui.more.SettingsScreen
import com.example.ui.parties.CustomersScreen
import com.example.ui.parties.SuppliersScreen
import com.example.ui.pos.PosScreen
import com.example.ui.products.ProductsAndInventoryScreen
import com.example.ui.reports.ReportsScreen
import com.example.ui.stockin.StockInScreen
import com.example.ui.theme.SmartStockTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class MainTab {
    DASHBOARD, POS, STOCK_IN, INVENTORY, MORE
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefsManager = PreferencesManager(applicationContext)
        setContent {
            val prefs by prefsManager.preferencesFlow.collectAsStateWithLifecycle(initialValue = AppPreferences())
            val scope = rememberCoroutineScope()
            val darkTheme = when (prefs.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            val layoutDirection = if (prefs.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                SmartStockTheme(darkTheme = darkTheme) {
                    SmartStockApp(
                        prefs = prefs,
                        onSelectLanguage = { lang -> scope.launch { prefsManager.setLanguage(lang) } },
                        onSelectTheme = { mode -> scope.launch { prefsManager.setThemeMode(mode) } },
                        onSelectCurrency = { curr -> scope.launch { prefsManager.setActiveCurrency(curr) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun SmartStockApp(
    prefs: AppPreferences,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectCurrency: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    val strings = remember(prefs.language) { stringsFor(prefs.language) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        if (currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            strings = strings,
            currentLanguage = prefs.language,
            themeMode = prefs.themeMode,
            onSelectLanguage = onSelectLanguage,
            onToggleTheme = {
                onSelectTheme(if (prefs.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK)
            },
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            val viewModel: SmartStockViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        SmartStockViewModel(
                            readRepo = SmartStockReadRepository(db),
                            txRepo = SmartStockTxRepository(db),
                            currentUserId = uid,
                            userDisplayName = user.displayName ?: "Owner",
                            userEmail = user.email ?: ""
                        )
                    }
                }
            )
            MainWorkspace(
                viewModel = viewModel,
                prefs = prefs,
                strings = strings,
                onSelectLanguage = onSelectLanguage,
                onSelectTheme = onSelectTheme,
                onSelectCurrency = onSelectCurrency,
                onSignOut = {
                    signOut(credentialManager, scope) {
                        currentUser = null
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainWorkspace(
    viewModel: SmartStockViewModel,
    prefs: AppPreferences,
    strings: com.example.core.AppStrings,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectCurrency: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val shopState by viewModel.shopState.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val suppliersState by viewModel.suppliersState.collectAsStateWithLifecycle()
    val customersState by viewModel.customersState.collectAsStateWithLifecycle()
    val stockEntriesState by viewModel.stockEntriesState.collectAsStateWithLifecycle()
    val salesState by viewModel.salesState.collectAsStateWithLifecycle()
    val ledgerState by viewModel.ledgerState.collectAsStateWithLifecycle()
    val movementsState by viewModel.movementsState.collectAsStateWithLifecycle()
    val expensesState by viewModel.expensesState.collectAsStateWithLifecycle()
    val staffState by viewModel.staffState.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val metrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val currentRole by viewModel.currentRole.collectAsStateWithLifecycle()
    val roleOverride by viewModel.roleOverride.collectAsStateWithLifecycle()
    val permissions by viewModel.currentPermissions.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()

    val shop = (shopState as? UiState.Success)?.data
    val rate = shop?.usdToAfnRate ?: 70.0
    var activeTab by rememberSaveable { mutableStateOf(MainTab.DASHBOARD) }
    var moreDest by rememberSaveable { mutableStateOf(MoreDestination.HUB) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(bannerMessage) {
        bannerMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    if (activeTab == MainTab.MORE && moreDest != MoreDestination.HUB) {
        BackHandler { moreDest = MoreDestination.HUB }
    } else if (activeTab != MainTab.DASHBOARD) {
        BackHandler { activeTab = MainTab.DASHBOARD }
    }

    val navItems = listOf(
        Triple(MainTab.DASHBOARD, strings.navDashboard, Icons.Default.Dashboard),
        Triple(MainTab.POS, strings.navPos, Icons.Default.PointOfSale),
        Triple(MainTab.STOCK_IN, strings.navStockIn, Icons.Default.AddBox),
        Triple(MainTab.INVENTORY, strings.navInventory, Icons.Default.Inventory2),
        Triple(MainTab.MORE, strings.navMore, Icons.Default.GridView)
    )

    val showTopBar = !(activeTab == MainTab.MORE && moreDest != MoreDestination.HUB)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (showTopBar) {
                    TopAppBar(
                        title = {
                            Text(
                                text = shop?.name ?: strings.appName,
                                style = MaterialTheme.typography.titleLarge
                            )
                        },
                        actions = {
                            CurrencyToggleChip(
                                activeCurrency = prefs.activeCurrency,
                                onSelect = { newCurr ->
                                    viewModel.recalculatePosCartCurrency(newCurr, prefs.activeCurrency, rate)
                                    onSelectCurrency(newCurr)
                                }
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                    )
                }
            },
            bottomBar = {
                if (!useRail && showTopBar) {
                    NavigationBar {
                        navItems.forEach { (tab, label, icon) ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = {
                                    activeTab = tab
                                    if (tab == MainTab.MORE) moreDest = MoreDestination.HUB
                                },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && showTopBar) {
                    NavigationRail {
                        navItems.forEach { (tab, label, icon) ->
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = {
                                    activeTab = tab
                                    if (tab == MainTab.MORE) moreDest = MoreDestination.HUB
                                },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (activeTab) {
                        MainTab.DASHBOARD -> DashboardScreen(
                            strings = strings,
                            shop = shop,
                            activeCurrency = prefs.activeCurrency,
                            metrics = metrics,
                            salesState = salesState,
                            stockEntriesState = stockEntriesState,
                            permissions = permissions,
                            onGoPos = { activeTab = MainTab.POS },
                            onGoStockIn = { activeTab = MainTab.STOCK_IN },
                            onGoProducts = { activeTab = MainTab.INVENTORY },
                            onGoInventory = { activeTab = MainTab.INVENTORY }
                        )

                        MainTab.POS -> PosScreen(
                            strings = strings,
                            shop = shop,
                            activeCurrency = prefs.activeCurrency,
                            productsState = productsState,
                            customersState = customersState,
                            salesState = salesState,
                            permissions = permissions,
                            viewModel = viewModel
                        )

                        MainTab.STOCK_IN -> StockInScreen(
                            strings = strings,
                            shop = shop,
                            activeCurrency = prefs.activeCurrency,
                            productsState = productsState,
                            suppliersState = suppliersState,
                            stockEntriesState = stockEntriesState,
                            permissions = permissions,
                            viewModel = viewModel
                        )

                        MainTab.INVENTORY -> ProductsAndInventoryScreen(
                            strings = strings,
                            shop = shop,
                            activeCurrency = prefs.activeCurrency,
                            productsState = productsState,
                            movementsState = movementsState,
                            permissions = permissions,
                            viewModel = viewModel
                        )

                        MainTab.MORE -> when (moreDest) {
                            MoreDestination.HUB -> MoreHubScreen(
                                strings = strings,
                                currentRole = currentRole,
                                permissions = permissions,
                                userDisplayName = viewModel.userDisplayName,
                                userEmail = viewModel.userEmail,
                                onNavigate = { moreDest = it },
                                onSignOut = onSignOut
                            )

                            MoreDestination.CUSTOMERS -> CustomersScreen(
                                strings = strings,
                                shop = shop,
                                customersState = customersState,
                                salesState = salesState,
                                ledgerState = ledgerState,
                                viewModel = viewModel,
                                onBack = { moreDest = MoreDestination.HUB }
                            )

                            MoreDestination.SUPPLIERS -> SuppliersScreen(
                                strings = strings,
                                shop = shop,
                                suppliersState = suppliersState,
                                stockEntriesState = stockEntriesState,
                                ledgerState = ledgerState,
                                viewModel = viewModel,
                                onBack = { moreDest = MoreDestination.HUB }
                            )

                            MoreDestination.EXPENSES -> ExpensesScreen(
                                strings = strings,
                                shop = shop,
                                activeCurrency = prefs.activeCurrency,
                                expensesState = expensesState,
                                permissions = permissions,
                                viewModel = viewModel,
                                onBack = { moreDest = MoreDestination.HUB }
                            )

                            MoreDestination.FINANCIALS -> FinancialsScreen(
                                strings = strings,
                                shop = shop,
                                activeCurrency = prefs.activeCurrency,
                                metrics = metrics,
                                ledgerState = ledgerState,
                                onBack = { moreDest = MoreDestination.HUB }
                            )

                            MoreDestination.REPORTS -> ReportsScreen(
                                strings = strings,
                                shop = shop,
                                activeCurrency = prefs.activeCurrency,
                                productsState = productsState,
                                salesState = salesState,
                                stockEntriesState = stockEntriesState,
                                customersState = customersState,
                                suppliersState = suppliersState,
                                expensesState = expensesState,
                                onBack = { moreDest = MoreDestination.HUB }
                            )

                            MoreDestination.ROLES -> RolesScreen(
                                strings = strings,
                                staffState = staffState,
                                currentRole = currentRole,
                                roleOverride = roleOverride,
                                permissions = permissions,
                                viewModel = viewModel,
                                onBack = { moreDest = MoreDestination.HUB }
                            )

                            MoreDestination.AUDIT_LOGS -> AuditLogsScreen(
                                strings = strings,
                                auditLogsState = auditLogsState,
                                onBack = { moreDest = MoreDestination.HUB }
                            )

                            MoreDestination.SETTINGS -> SettingsScreen(
                                strings = strings,
                                shop = shop,
                                currentLanguage = prefs.language,
                                themeMode = prefs.themeMode,
                                products = (productsState as? UiState.Success)?.data.orEmpty(),
                                suppliers = (suppliersState as? UiState.Success)?.data.orEmpty(),
                                customers = (customersState as? UiState.Success)?.data.orEmpty(),
                                sales = (salesState as? UiState.Success)?.data.orEmpty(),
                                stockEntries = (stockEntriesState as? UiState.Success)?.data.orEmpty(),
                                expenses = (expensesState as? UiState.Success)?.data.orEmpty(),
                                onSelectLanguage = onSelectLanguage,
                                onSelectTheme = onSelectTheme,
                                viewModel = viewModel,
                                onBack = { moreDest = MoreDestination.HUB }
                            )
                        }
                    }
                }
            }
        }
    }
}
