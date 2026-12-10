@file:OptIn(ExperimentalMaterial3Api::class)

package com.zyvo.stockora.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyvo.stockora.BuildConfig
import com.zyvo.stockora.data.*
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(vm: AppViewModel, onMenu: () -> Unit, onBack: () -> Unit) {
    val shop by vm.shop.collectAsState()
    val prefs by vm.prefsState.collectAsState()
    val me by vm.currentUser.collectAsState()
    val categories by vm.categories.collectAsState()
    val syncUi by vm.syncUi.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("PKR") }
    var shopBusy by remember { mutableStateOf(false) }
    var shopMsg by remember { mutableStateOf("") }

    var supabaseUrl by remember { mutableStateOf("") }
    var anonKey by remember { mutableStateOf("") }
    var cloudMsg by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }

    var catName by remember { mutableStateOf("") }
    var catEdit by remember { mutableStateOf<Category?>(null) }
    var catDelete by remember { mutableStateOf<Category?>(null) }
    var showLogout by remember { mutableStateOf(false) }

    LaunchedEffect(shop?.id) {
        shop?.let {
            name = it.name; ownerName = it.ownerName; phone = it.phone
            address = it.address; currency = it.currency
        }
    }
    LaunchedEffect(prefs.supabaseUrl, prefs.anonKey) {
        supabaseUrl = prefs.supabaseUrl
        anonKey = prefs.anonKey
    }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                vm.exportBackup(uri)
                    .onSuccess { toast(context, "Backup saved ($it records)") }
                    .onFailure { toast(context, it.message ?: "Backup failed") }
            }
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                vm.importBackup(uri)
                    .onSuccess { toast(context, "Backup restored") }
                    .onFailure { toast(context, it.message ?: "Restore failed") }
            }
        }
    }

    ScreenScaffold(
        title = "Settings",
        subtitle = shop?.name ?: "Store configuration",
        onMenu = onMenu,
        onBack = onBack
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ------------------------------------------------------------ shop
            SectionTitle("Shop profile")
            AppCard {
                Field(name, { name = it }, "Shop name")
                Spacer(Modifier.height(8.dp))
                Field(ownerName, { ownerName = it }, "Owner name")
                Spacer(Modifier.height(8.dp))
                Field(phone, { phone = it }, "Phone", keyboardType = KeyboardType.Phone)
                Spacer(Modifier.height(8.dp))
                Field(address, { address = it }, "Address", maxLines = 2)
                Spacer(Modifier.height(8.dp))
                SelectField(
                    "Currency", currency,
                    listOf("PKR", "INR", "USD", "AED", "SAR", "GBP", "EUR", "BDT").map { it to it },
                    onSelect = { currency = it }
                )
                if (shopMsg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(shopMsg, style = MaterialTheme.typography.bodySmall,
                        color = if (shopMsg.startsWith("Saved")) OkColor else MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    "Save shop profile",
                    onClick = {
                        shopBusy = true; shopMsg = ""
                        scope.launch {
                            vm.saveShop(name, address, phone, currency, ownerName)
                                .onSuccess { shopMsg = "Saved" }
                                .onFailure { shopMsg = it.message ?: "Could not save" }
                            shopBusy = false
                        }
                    },
                    loading = shopBusy,
                    enabled = name.isNotBlank()
                )
            }

            // ------------------------------------------------------------ cloud
            SectionTitle("Cloud sync")
            AppCard {
                Text(
                    if (prefs.supabaseConfigured) "Connected to Supabase"
                    else "Not configured — the app works fully offline until you add your project URL and anon key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (prefs.supabaseConfigured) OkColor else WarnColor
                )
                Spacer(Modifier.height(10.dp))
                Field(supabaseUrl, { supabaseUrl = it }, "Project URL  (https://xxxx.supabase.co)",
                    keyboardType = KeyboardType.Uri)
                Spacer(Modifier.height(8.dp))
                Field(
                    anonKey, { anonKey = it }, "Anon / public key",
                    visualTransformation = if (showKey)
                        androidx.compose.ui.text.input.VisualTransformation.None
                    else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    trailing = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle key visibility")
                        }
                    }
                )
                if (cloudMsg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(cloudMsg, style = MaterialTheme.typography.bodySmall,
                        color = if (cloudMsg.startsWith("Saved")) OkColor else MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            cloudMsg = ""
                            scope.launch {
                                vm.saveSupabase(supabaseUrl, anonKey)
                                    .onSuccess { cloudMsg = "Saved — run a sync now" }
                                    .onFailure { cloudMsg = it.message ?: "Could not save" }
                            }
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(22.dp)
                    ) { Text("Save keys") }
                    Button(
                        enabled = !syncUi.syncing && prefs.isLoggedIn,
                        onClick = {
                            scope.launch {
                                vm.syncNow()
                                    .onSuccess { toast(context, "Synced successfully") }
                                    .onFailure { toast(context, it.message ?: "Sync failed") }
                            }
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(22.dp)
                    ) {
                        if (syncUi.syncing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary)
                        } else Text("Sync now")
                    }
                }
                if (prefs.lastSyncAt > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text("Last sync: ${formatDateTime(prefs.lastSyncAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline)
                }
                if (syncUi.error.isNotBlank()) {
                    Text(syncUi.error, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error)
                }
            }

            // ------------------------------------------------------- appearance
            SectionTitle("Appearance & alerts")
            AppCard {
                Text("Theme", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (m, label) ->
                        FilterChip(
                            selected = prefs.themeMode == m,
                            onClick = { scope.launch { vm.setTheme(m) } },
                            label = { Text(label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Expiry alert window", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7, 15, 30, 60, 90).forEach { d ->
                        FilterChip(
                            selected = prefs.alertDays == d,
                            onClick = { scope.launch { vm.setAlertDays(d) } },
                            label = { Text("${d}d") }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Batches expiring inside this window raise alerts and dashboard warnings.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline)
            }

            // -------------------------------------------------------- categories
            SectionTitle("Categories", "${categories.size}")
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Field(catName, { catName = it }, "New category", modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = catName.isNotBlank(),
                        onClick = {
                            val n = catName.trim()
                            scope.launch {
                                vm.saveCategory(n, null)
                                    .onSuccess {
                                        catName = ""
                                        toast(context, "Category added")
                                    }
                                    .onFailure { toast(context, it.message ?: "Could not add") }
                            }
                        },
                        shape = RoundedCornerShape(20.dp)
                    ) { Text("Add") }
                }
                if (categories.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("No categories yet. Group products so reports and filters stay tidy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Spacer(Modifier.height(6.dp))
                    categories.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.name, style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f))
                            IconButton(onClick = { catEdit = c }) {
                                Icon(Icons.Rounded.Edit, "Rename",
                                    tint = MaterialTheme.colorScheme.outline)
                            }
                            IconButton(onClick = { catDelete = c }) {
                                Icon(Icons.Rounded.DeleteOutline, "Delete",
                                    tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // ------------------------------------------------------------ backup
            SectionTitle("Backup & restore")
            AppCard {
                Text("Export a full JSON backup of products, batches, purchases, returns and settings. Keep it somewhere safe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            backupLauncher.launch(
                                "stockora-backup-${
                                    java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                                        .format(java.util.Date())
                                }.json"
                            )
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(22.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text("Export")
                    }
                    OutlinedButton(
                        onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(22.dp)
                    ) {
                        Icon(Icons.Rounded.FileUpload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text("Restore")
                    }
                }
            }

            // ----------------------------------------------------------- account
            SectionTitle("Account")
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarCircle(me?.name ?: "?")
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(me?.name ?: prefs.userName,
                            style = MaterialTheme.typography.titleMedium)
                        Text(me?.email ?: prefs.userEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        StatusChip(me?.role ?: prefs.role, MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Sign out", onClick = { showLogout = true })
            }

            // ------------------------------------------------------------- about
            SectionTitle("About")
            AppCard {
                Text("STOCKORA", style = MaterialTheme.typography.titleMedium)
                Text("Inventory & expiry management for shops",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text("Version ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Offline-first · Room + Supabase sync · role-based access",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = 10.sp
                )
            }
            item0Spacer()
        }
    }

    if (catEdit != null) {
        CategoryDialog(
            title = "Rename category",
            initial = catEdit!!.name,
            onDismiss = { catEdit = null },
            onSave = { newName ->
                val existing = catEdit ?: return@CategoryDialog
                scope.launch {
                    vm.saveCategory(newName, existing)
                        .onSuccess {
                            catEdit = null
                            toast(context, "Category renamed")
                        }
                        .onFailure { toast(context, it.message ?: "Could not rename") }
                }
            }
        )
    }
    if (catDelete != null) {
        ConfirmDialog(
            title = "Delete category?",
            text = "‘${catDelete!!.name}’ will be removed. Products in it are kept and become uncategorised.",
            confirmLabel = "Delete", danger = true,
            onConfirm = {
                scope.launch {
                    vm.deleteCategory(catDelete!!)
                        .onSuccess {
                            toast(context, "Category deleted")
                            catDelete = null
                        }
                        .onFailure { toast(context, it.message ?: "Could not delete") }
                }
            },
            onDismiss = { catDelete = null }
        )
    }
    if (showLogout) {
        ConfirmDialog(
            title = "Sign out?",
            text = "You will return to the login screen. Local data stays on this device and syncs again after you sign in.",
            confirmLabel = "Sign out", danger = true,
            onConfirm = {
                scope.launch {
                    vm.logout()
                    toast(context, "Signed out")
                }
            },
            onDismiss = { showLogout = false }
        )
    }
}

@Composable
private fun CategoryDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Field(value, { value = it }, "Name") },
        confirmButton = {
            TextButton(
                enabled = value.isNotBlank(),
                onClick = { onSave(value.trim()) }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun item0Spacer() {
    Spacer(Modifier.height(24.dp))
}
