@file:OptIn(ExperimentalMaterial3Api::class)

package com.zyvo.stockora.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zyvo.stockora.data.*
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun ExpiryScreen(vm: AppViewModel, onMenu: () -> Unit, onNavigate: (String) -> Unit) {
    val shop by vm.shop.collectAsState()
    val products by vm.products.collectAsState()
    val batches by vm.batches.collectAsState()
    val prefs by vm.prefsState.collectAsState()
    val currency = shop?.currency ?: "PKR"
    val productMap = products.associateBy { it.id }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val now = System.currentTimeMillis()
    val window = now + prefs.alertDays * 86_400_000L
    var tab by remember { mutableStateOf(0) }
    var busyId by remember { mutableStateOf("") }

    val expired = batches.filter { it.expiryDate != null && it.expiryDate!! < now }
    val expiring = batches.filter { it.expiryDate != null && it.expiryDate!! in now..window }
    val noExpiry = batches.filter { it.expiryDate == null }
    val shown = when (tab) {
        0 -> expiring
        1 -> expired
        else -> noExpiry
    }
    val expiredUnits = expired.sumOf { it.qtyRemaining }

    ScreenScaffold(
        title = "Expiry",
        subtitle = "${expiring.size} expiring in ${prefs.alertDays}d · ${expired.size} expired",
        onMenu = onMenu
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("Expiring", expiring.size.toString(),
                            "next ${prefs.alertDays} days", tint = WarnColor,
                            modifier = Modifier.weight(1f))
                        StatCard("Expired", "${qtyText(expiredUnits)} units",
                            "${expired.size} batches", tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = tab == 0, onClick = { tab = 0 },
                            label = { Text("Expiring (${expiring.size})") })
                        FilterChip(selected = tab == 1, onClick = { tab = 1 },
                            label = { Text("Expired (${expired.size})") })
                        FilterChip(selected = tab == 2, onClick = { tab = 2 },
                            label = { Text("No date (${noExpiry.size})") })
                    }
                }
            }
            if (shown.isEmpty()) {
                if (tab == 0) {
                    EmptyState(icon = Icons.Rounded.EventAvailable,
                        title = "Nothing expiring soon",
                        hint = "Batches with an expiry date inside the next ${prefs.alertDays} days appear here.")
                } else if (tab == 1) {
                    EmptyState(icon = Icons.Rounded.CheckCircle,
                        title = "No expired stock",
                        hint = "Great — every tracked batch is still within date.")
                } else {
                    EmptyState(icon = Icons.Rounded.EventAvailable,
                        title = "No undated batches",
                        hint = "Every active batch has an expiry date recorded.")
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)) {
                    items(shown.sortedBy { it.expiryDate ?: Long.MAX_VALUE }, key = { it.id }) { b ->
                        val p = productMap[b.productId]
                        val days = daysLeft(b.expiryDate)
                        val isExpired = b.expiryDate != null && b.expiryDate!! < now
                        AppCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                p?.let { ProductThumb(it, 44) }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p?.name ?: "Unknown product",
                                        style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text(
                                        "Batch ${b.batchNo} · ${qtyText(b.qtyRemaining)} ${p?.unit ?: "pcs"} · ${money(b.mrp, currency)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(5.dp))
                                    StatusChip(
                                        when {
                                            isExpired -> "EXPIRED"
                                            days != null -> "$days days left"
                                            else -> "NO EXPIRY"
                                        },
                                        if (isExpired) MaterialTheme.colorScheme.error
                                        else if (days != null && days <= 30) WarnColor
                                        else MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        busyId = b.id
                                        scope.launch {
                                            vm.stockOut(
                                                productId = b.productId,
                                                quantity = b.qtyRemaining,
                                                type = MOVE_EXPIRED,
                                                batchId = b.id,
                                                note = "Marked expired (batch ${b.batchNo})"
                                            ).onSuccess {
                                                busyId = ""
                                                toast(context, "Expired batch written off")
                                            }.onFailure {
                                                busyId = ""
                                                toast(context, it.message ?: "Could not write off")
                                            }
                                        }
                                    },
                                    enabled = busyId != b.id && b.qtyRemaining > 0,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(22.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp)); Text("Write off")
                                }
                                OutlinedButton(
                                    onClick = { onNavigate("returns") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(22.dp)
                                ) {
                                    Icon(Icons.Rounded.AssignmentReturn, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp)); Text("Return")
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
fun AlertsScreen(vm: AppViewModel, onMenu: () -> Unit, onNavigate: (String) -> Unit) {
    val shop by vm.shop.collectAsState()
    val products by vm.products.collectAsState()
    val batches by vm.batches.collectAsState()
    val lowStock by vm.lowStock.collectAsState()
    val prefs by vm.prefsState.collectAsState()
    val currency = shop?.currency ?: "PKR"
    var stockInFor by remember { mutableStateOf<Product?>(null) }

    val now = System.currentTimeMillis()
    val window = now + prefs.alertDays * 86_400_000L
    val expiringBatches = batches.filter { it.expiryDate != null && it.expiryDate!! in now..window }
    val expiredBatches = batches.filter { it.expiryDate != null && it.expiryDate!! < now }
    val outOfStock = products.filter { it.stockQty <= 0 }

    ScreenScaffold(
        title = "Alerts",
        subtitle = "${lowStock.size + expiredBatches.size + expiringBatches.size + outOfStock.size} items need attention",
        onMenu = onMenu
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Low stock", lowStock.size.toString(), "at or below minimum",
                        tint = WarnColor, modifier = Modifier.weight(1f),
                        onClick = { onNavigate("products") })
                    StatCard("Out of stock", outOfStock.size.toString(), "zero units left",
                        tint = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Expiring", expiringBatches.size.toString(),
                        "next ${prefs.alertDays} days", tint = WarnColor,
                        modifier = Modifier.weight(1f), onClick = { onNavigate("expiry") })
                    StatCard("Expired", expiredBatches.size.toString(),
                        "write off or return", tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f), onClick = { onNavigate("expiry") })
                }
            }

            item {
                OutlinedButton(
                    onClick = { onNavigate("notifications") },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)
                ) {
                    Icon(Icons.Rounded.NotificationsNone, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp)); Text("Open notification inbox")
                }
            }

            item { SectionTitle("Low stock products", "${lowStock.size}") }
            if (lowStock.isEmpty()) {
                item {
                    AppCard {
                        Text("No low-stock products. Products with a minimum level set and stock at or below it show here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(lowStock, key = { it.id }) { p ->
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProductThumb(p, 44)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Text(
                                    "${qtyText(p.stockQty)} ${p.unit} left · minimum ${qtyText(p.minStock)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WarnColor
                                )
                                Text(money(p.mrp, currency) + " MRP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { stockInFor = p }) { Text("Receive") }
                        }
                    }
                }
            }

            item { SectionTitle("Out of stock", "${outOfStock.size}") }
            if (outOfStock.isEmpty()) {
                item {
                    AppCard {
                        Text("Every product has at least some stock.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(outOfStock.take(20), key = { it.id }) { p ->
                    AppCard(onClick = { onNavigate("product_detail/${p.id}") }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProductThumb(p, 40)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Text("0 ${p.unit} · " + money(p.mrp, currency),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronRight, null,
                                tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    stockInFor?.let { p ->
        StockInDialog(vm, onDismiss = { stockInFor = null }, initialProduct = p)
    }
}

@Composable
fun ScannerScreen(vm: AppViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val products by vm.products.collectAsState()
    var showScan by remember { mutableStateOf(true) }
    var code by remember { mutableStateOf<String?>(null) }
    val match = products.firstOrNull { it.barcode != null && it.barcode.equals(code, true) }

    ScreenScaffold(
        title = "Barcode scanner",
        subtitle = "Point the camera at a barcode",
        onBack = onBack
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AppCard {
                Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(46.dp),
                    tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(10.dp))
                Text(
                    code?.let { "Scanned code: $it" } ?: "No code scanned yet",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Scanning works with EAN, UPC, Code 128/39 and QR codes. You can also type a barcode manually.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Scan a barcode", onClick = { showScan = true })
            }

            if (code != null) {
                if (match != null) {
                    AppCard(onClick = { onNavigate("product_detail/${match.id}") }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProductThumb(match, 52)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(match.name, style = MaterialTheme.typography.titleMedium)
                                Text("${qtyText(match.stockQty)} ${match.unit} in stock",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronRight, null,
                                tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                } else {
                    AppCard {
                        Text("No product uses this barcode", style = MaterialTheme.typography.titleMedium)
                        Text("Add a new product and save this code to it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton("Add product", onClick = { onNavigate("product_edit") })
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Tip: barcode scanning needs camera permission. You can always type the code instead.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }

    if (showScan) {
        BarcodeScanDialog(onDismiss = { showScan = false }, onResult = { code = it })
    }
}
