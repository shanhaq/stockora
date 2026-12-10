package com.zyvo.stockora

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zyvo.stockora.data.*
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.DividerLine
import com.zyvo.stockora.ui.components.formatDate
import com.zyvo.stockora.ui.screens.*
import com.zyvo.stockora.ui.theme.StockoraTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: AppViewModel = viewModel()
            val prefs by vm.prefsState.collectAsState()
            val ready by vm.ready.collectAsState()
            val dark = when (prefs.themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            StockoraTheme(darkTheme = dark) {
                if (!ready) {
                    SplashScreen()
                } else if (!prefs.isLoggedIn) {
                    AuthScreen(vm)
                } else {
                    AppShell(vm)
                }
            }
        }
    }
}

@Composable
private fun SplashScreen() {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Inventory2, null, modifier = Modifier.size(52.dp),
                tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text("STOCKORA", style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Inventory & Expiry Management",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppShell(vm: AppViewModel) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val me by vm.currentUser.collectAsState()
    val shop by vm.shop.collectAsState()
    val prefs by vm.prefsState.collectAsState()
    val unread by vm.unreadCount.collectAsState()
    val syncUi by vm.syncUi.collectAsState()
    val permissions = me?.permissionSet() ?: emptySet()

    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }

    // Notification permission (Android 13+)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val notifPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }
        LaunchedEffect(Unit) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val items = buildList {
        add(NavItem("dashboard", "Dashboard", Icons.Rounded.Dashboard, true))
        add(NavItem("products", "Products", Icons.Rounded.Inventory2, true))
        add(NavItem("stock", "Stock", Icons.Rounded.SwapVert, true))
        add(NavItem("expiry", "Expiry", Icons.Rounded.EventBusy, true))
        add(NavItem("alerts", "Alerts", Icons.Rounded.WarningAmber, true))
        add(NavItem("purchases", "Purchases", Icons.Rounded.ReceiptLong,
            permissions.contains(PERM_PURCHASES)))
        add(NavItem("suppliers", "Suppliers", Icons.Rounded.LocalShipping,
            permissions.contains(PERM_SUPPLIERS)))
        add(NavItem("returns", "Returns", Icons.Rounded.AssignmentReturn,
            permissions.contains(PERM_RETURNS)))
        add(NavItem("reports", "Reports", Icons.Rounded.BarChart,
            permissions.contains(PERM_REPORTS)))
        add(NavItem("notifications", "Notifications", Icons.Rounded.NotificationsNone, true))
        add(NavItem("users", "Team & devices", Icons.Rounded.Group, true))
        add(NavItem("settings", "Settings", Icons.Rounded.Settings, true))
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.background) {
                // Header
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                                )
                            )
                        )
                        .padding(16.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(44.dp).clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    (me?.name ?: shop?.name ?: "S").trim().take(1).uppercase(),
                                    color = Color.White, fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(shop?.name ?: "STOCKORA",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White, maxLines = 1)
                                Text(me?.name ?: prefs.userName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.85f))
                                Text(me?.role ?: prefs.role,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.75f))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    when {
                                        syncUi.syncing -> "Syncing…"
                                        prefs.supabaseConfigured -> "Cloud on"
                                        else -> "Offline mode"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                            Box(
                                Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text("v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White)
                            }
                        }
                    }
                }

                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState())
                ) {
                    items.filter { it.visible }.forEach { item ->
                        val selected = currentRoute == item.route ||
                            (item.route == "dashboard" && currentRoute == null)
                        NavigationDrawerItem(
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(item.label) },
                            selected = selected,
                            badge = if (item.route == "notifications" && unread > 0) {
                                { Text(unread.toString()) }
                            } else null,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    }
                }

                DividerLine()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (prefs.lastSyncAt > 0) "Last sync ${formatDate(prefs.lastSyncAt)}"
                        else "Not synced yet",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        scope.launch { drawerState.close() }
                        navController.navigate("settings")
                    }) { Text("Settings") }
                }
            }
        }
    ) {
        NavHost(
            navController = navController,
            startDestination = "dashboard",
            modifier = Modifier.fillMaxSize()
        ) {
            composable("dashboard") {
                DashboardScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable("products") {
                ProductsScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable(
                "product_edit?productId={productId}",
                arguments = listOf(navArgument("productId") {
                    type = NavType.StringType; defaultValue = ""
                })
            ) { entry ->
                val pid = entry.arguments?.getString("productId")?.takeIf { it.isNotBlank() }
                ProductEditScreen(
                    vm, pid,
                    onBack = { navController.popBackStack() },
                    onDone = { navController.popBackStack() }
                )
            }
            composable(
                "product_detail/{productId}",
                arguments = listOf(navArgument("productId") { type = NavType.StringType })
            ) { entry ->
                ProductDetailScreen(
                    vm,
                    entry.arguments?.getString("productId") ?: "",
                    onBack = { navController.popBackStack() },
                    onNavigate = { navController.navigate(it) }
                )
            }
            composable("scanner") {
                ScannerScreen(vm,
                    onBack = { navController.popBackStack() },
                    onNavigate = { navController.navigate(it) })
            }
            composable("stock") {
                StockScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable("expiry") {
                ExpiryScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable("alerts") {
                AlertsScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable("purchases") {
                PurchaseListScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable("purchase_edit") {
                PurchaseEditScreen(vm,
                    onBack = { navController.popBackStack() },
                    onDone = { navController.popBackStack() })
            }
            composable(
                "purchase_detail/{invoiceId}",
                arguments = listOf(navArgument("invoiceId") { type = NavType.StringType })
            ) { entry ->
                PurchaseDetailScreen(
                    vm,
                    entry.arguments?.getString("invoiceId") ?: "",
                    onBack = { navController.popBackStack() }
                )
            }
            composable("suppliers") {
                SuppliersScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable("returns") {
                ReturnsScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable("reports") {
                ReportsScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable("notifications") {
                NotificationsScreen(vm,
                    onBack = { navController.popBackStack() },
                    onNavigate = { navController.navigate(it) })
            }
            composable("users") {
                UsersScreen(vm, onMenu = openDrawer) { navController.navigate(it) }
            }
            composable("settings") {
                SettingsScreen(vm,
                    onMenu = openDrawer,
                    onBack = { navController.popBackStack() })
            }
        }
    }
}

private data class NavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val visible: Boolean
)
