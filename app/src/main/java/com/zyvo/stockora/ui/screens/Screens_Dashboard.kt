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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zyvo.stockora.data.MOVE_OUT
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(vm: AppViewModel, onMenu: () -> Unit = {}, onNavigate: (String) -> Unit) {
    val shop by vm.shop.collectAsState()
    val user by vm.currentUser.collectAsState()
    val prefs by vm.prefsState.collectAsState()
    val products by vm.products.collectAsState()
    val batches by vm.batches.collectAsState()
    val invoices by vm.invoices.collectAsState()
    val movements by vm.movements.collectAsState()
    val suppliers by vm.suppliers.collectAsState()
    val lowStock by vm.lowStock.collectAsState()
    val syncUi by vm.syncUi.collectAsState()
    val scope = rememberCoroutineScope()

    val currency = shop?.currency ?: "PKR"
    val now = System.currentTimeMillis()
    val window = now + prefs.alertDays * 86_400_000L
    val expiring = batches.filter { it.expiryDate != null && it.expiryDate in now..window }
    val expired = batches.filter { it.expiryDate != null && it.expiryDate != null && it.expiryDate!! < now }
    val totalUnits = products.sumOf { it.stockQty }
    val productNames = products.associateBy { it.id }
    val greeting = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..20 -> "Good evening"
        else -> "Working late"
    }

    ScreenScaffold(
        title = "Dashboard",
        subtitle = shop?.name ?: "STOCKORA",
        onMenu = onMenu,
        actions = {
            IconButton(onClick = { onNavigate("notifications") }) {
                BadgedBox(badge = {
                    val unread by vm.unreadCount.collectAsState()
                    if (unread > 0) Badge { Text(unread.toString()) }
                }) { Icon(Icons.Rounded.NotificationsNone, contentDescription = "Notifications") }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onNavigate("product_edit") }) {
                Icon(Icons.Rounded.Add, contentDescription = "Add product")
            }
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                greeting + (user?.name?.let { ", ${it.split(" ").first()}" } ?: ""),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                shop?.name ?: "STOCKORA",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SyncBadge(syncUi.syncing, syncUi.lastSync, syncUi.error) {
                                    if (!prefs.supabaseConfigured) onNavigate("settings")
                                    else scope.launch { vm.syncNow() }
                                }
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color.White.copy(alpha = 0.16f))
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        "${user?.role ?: "OWNER"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                        Box(
                            Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = Color.White)
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Products", products.size.toString(),
                        "${products.count { it.active }} active", modifier = Modifier.weight(1f),
                        onClick = { onNavigate("products") })
                    StatCard("Stock units", qtyText(totalUnits),
                        "${batches.size} batches", modifier = Modifier.weight(1f),
                        onClick = { onNavigate("stock") })
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Low stock", lowStock.size.toString(), "reorder soon",
                        if (lowStock.isEmpty()) MaterialTheme.colorScheme.onBackground else WarnColor,
                        Modifier.weight(1f), onClick = { onNavigate("alerts") })
                    StatCard("Expiring · ${prefs.alertDays}d", expiring.size.toString(),
                        "batches in window",
                        if (expiring.isEmpty()) MaterialTheme.colorScheme.onBackground else WarnColor,
                        Modifier.weight(1f), onClick = { onNavigate("expiry") })
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Expired", expired.size.toString(), "qty still tracked",
                        if (expired.isEmpty()) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.error,
                        Modifier.weight(1f), onClick = { onNavigate("expiry") })
                    StatCard("Suppliers", suppliers.size.toString(), "active profiles",
                        modifier = Modifier.weight(1f), onClick = { onNavigate("suppliers") })
                }
            }

            if (expiring.isNotEmpty() || expired.isNotEmpty() || lowStock.isNotEmpty()) {
                item {
                    AppCard(onClick = { onNavigate("alerts") }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFFDE7C3)),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Rounded.PriorityHigh, null, tint = WarnColor) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Needs attention", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${lowStock.size} low stock · ${expiring.size} expiring · ${expired.size} expired",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }

            item {
                SectionTitle("Expiry watch", "View all") { onNavigate("expiry") }
            }
            if (expiring.isEmpty() && expired.isEmpty()) {
                item { AppCard { Text("No expiry risk right now — every batch has time on it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            } else {
                items((expired + expiring.sortedBy { it.expiryDate }).take(4), key = { "b-" + it.id }) { b ->
                    val p = productNames[b.productId]
                    val days = daysLeft(b.expiryDate) ?: 0
                    val tint = if (days < 0) MaterialTheme.colorScheme.error else if (days <= 7) WarnColor else OkColor
                    AppCard(onClick = { p?.let { onNavigate("product_detail/${it.id}") } }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AvatarCircle(p?.name ?: "?", 38, tint)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p?.name ?: "Product", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Batch ${b.batchNo} · ${qtyText(b.qtyRemaining)} ${p?.unit ?: "pcs"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusChip(
                                if (days < 0) "Expired" else "$days d",
                                tint
                            )
                        }
                    }
                }
            }

            item { SectionTitle("Recent movements", "Stock") { onNavigate("stock") } }
            if (movements.isEmpty()) {
                item {
                    AppCard {
                        Text("No stock movements yet — add a purchase or stock-in to begin.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(movements.take(5), key = { "m-" + it.id }) { m ->
                    val p = productNames[m.productId]
                    val positive = m.quantity > 0
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        if (positive) OkSoft else MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (positive) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                                    null, tint = if (positive) OkColor else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p?.name ?: "Product", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${m.type} · ${formatDateTime(m.createdAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                (if (positive) "+" else "") + qtyText(m.quantity),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (positive) OkColor else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            item {
                AppCard(onClick = { onNavigate("reports") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Assessment, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text("Reports & exports", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.outline)
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun SyncBadge(syncing: Boolean, lastSync: Long, error: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .let { if (!syncing) it else it }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when {
                    syncing -> Icons.Rounded.Sync
                    error.isNotBlank() -> Icons.Rounded.CloudOff
                    lastSync > 0 -> Icons.Rounded.CloudDone
                    else -> Icons.Rounded.CloudQueue
                },
                contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                when {
                    syncing -> "Syncing…"
                    lastSync > 0 -> "Synced"
                    else -> "Local only"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.let { mod ->
                    if (!syncing) mod else mod
                }
            )
        }
    }
}
