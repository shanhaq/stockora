@file:OptIn(ExperimentalMaterial3Api::class)

package com.zyvo.stockora.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zyvo.stockora.data.*
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun NotificationsScreen(vm: AppViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val notifications by vm.notifications.collectAsState()
    val unread by vm.unreadCount.collectAsState()
    val scope = rememberCoroutineScope()

    ScreenScaffold(
        title = "Notifications",
        subtitle = if (unread > 0) "$unread unread" else "All caught up",
        onBack = onBack,
        actions = {
            if (unread > 0) {
                TextButton(onClick = { scope.launch { vm.markAllRead() } }) {
                    Text("Read all")
                }
            }
        }
    ) { padding ->
        if (notifications.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.NotificationsNone,
                title = "No notifications",
                hint = "Expiry, low stock, purchases and sync updates will appear here."
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(notifications, key = { it.id }) { n ->
                    val (icon, tint) = notifStyle(n.type)
                    AppCard(
                        onClick = {
                            scope.launch { vm.markRead(n.id) }
                            when (n.referenceType) {
                                "product" -> onNavigate("product_detail/${n.referenceId}")
                                "invoice" -> onNavigate("purchase_detail/${n.referenceId}")
                                "sync" -> onNavigate("settings")
                            }
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(40.dp)
                                    .clip(CircleShape)
                                    .background(tint.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    n.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (n.isRead) FontWeight.Normal else FontWeight.SemiBold
                                )
                                if (n.body.isNotBlank()) {
                                    Text(n.body, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(formatDateTime(n.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline)
                            }
                            if (!n.isRead) {
                                Box(
                                    Modifier.size(9.dp).clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

private fun notifStyle(type: String): Pair<ImageVector, Color> = when (type) {
    NOTIF_EXPIRY -> Icons.Rounded.EventBusy to Color(0xFFB06E00)
    NOTIF_EXPIRED -> Icons.Rounded.EventBusy to Color(0xFFB3261E)
    NOTIF_LOW_STOCK -> Icons.Rounded.TrendingDown to Color(0xFFB06E00)
    NOTIF_PURCHASE -> Icons.Rounded.ReceiptLong to Color(0xFF0E7C66)
    NOTIF_ADJUSTMENT -> Icons.Rounded.SwapVert to Color(0xFF0E7C66)
    NOTIF_SYNC -> Icons.Rounded.CloudOff to Color(0xFFB3261E)
    else -> Icons.Rounded.Info to Color(0xFF6B7370)
}
