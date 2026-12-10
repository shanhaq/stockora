@file:OptIn(ExperimentalMaterial3Api::class)

package com.zyvo.stockora.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import com.zyvo.stockora.data.*
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.*
import com.zyvo.stockora.util.ExportUtil

private data class PdfJob(
    val filename: String,
    val title: String,
    val subtitle: String,
    val headers: List<String>,
    val rows: List<List<String>>
)

@Composable
fun ReportsScreen(vm: AppViewModel, onMenu: () -> Unit, onNavigate: (String) -> Unit) {
    val shop by vm.shop.collectAsState()
    val prefs by vm.prefsState.collectAsState()
    val products by vm.products.collectAsState()
    val batches by vm.batches.collectAsState()
    val invoices by vm.invoices.collectAsState()
    val suppliers by vm.suppliers.collectAsState()
    val lowStock by vm.lowStock.collectAsState()
    val currency = shop?.currency ?: "PKR"
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var fromMillis by remember {
        mutableStateOf(System.currentTimeMillis() - 29L * 86_400_000L)
    }
    var toMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var csvJob by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pdfJob by remember { mutableStateOf<PdfJob?>(null) }

    val movements by produceState(initialValue = emptyList<StockMovement>(), prefs.shopId) {
        if (prefs.shopId.isNotBlank()) {
            vm.db.movementDao().observeRecent(prefs.shopId, 1000).collect { value = it }
        }
    }
    val audit by produceState(initialValue = emptyList<AuditLog>(), prefs.shopId) {
        if (prefs.shopId.isNotBlank()) {
            vm.db.auditDao().observeRecent(prefs.shopId, 40).collect { value = it }
        }
    }

    val supplierMap = suppliers.associateBy { it.id }
    val productMap = products.associateBy { it.id }
    val rangeInvoices = invoices.filter { it.purchaseDate in fromMillis..toMillis }
    val rangeMoves = movements.filter { it.createdAt in fromMillis..toMillis }
    val purchaseTotal = rangeInvoices.sumOf { it.totalAmount }
    val unitsIn = rangeMoves.filter { it.quantity > 0 }.sumOf { it.quantity }
    val unitsOut = rangeMoves.filter { it.quantity < 0 }.sumOf { -it.quantity }
    val stockValue = batches.sumOf { it.qtyRemaining * it.mrp }
    val now = System.currentTimeMillis()
    val expiredUnits = batches.filter { it.expiryDate != null && it.expiryDate!! < now }
        .sumOf { it.qtyRemaining }

    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val job = csvJob
        if (uri != null && job != null) {
            ExportUtil.writeText(context, uri, job.second)
                .onSuccess { toast(context, "CSV saved") }
                .onFailure { toast(context, it.message ?: "Export failed") }
        }
        csvJob = null
    }
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val job = pdfJob
        if (uri != null && job != null) {
            ExportUtil.writePdf(context, uri, job.title, job.subtitle, job.headers, job.rows)
                .onSuccess { toast(context, "PDF saved") }
                .onFailure { toast(context, it.message ?: "Export failed") }
        }
        pdfJob = null
    }

    ScreenScaffold(
        title = "Reports",
        subtitle = "Stock, purchases and movement analytics",
        onMenu = onMenu
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {

            item {
                AppCard {
                    Text("Report period", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            DatePickerField("From", fromMillis) { fromMillis = it }
                        }
                        Box(Modifier.weight(1f)) {
                            DatePickerField("To", toMillis) { toMillis = it }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(7, 30, 90).forEach { days ->
                            AssistChip(
                                onClick = {
                                    fromMillis = System.currentTimeMillis() - days * 86_400_000L
                                    toMillis = System.currentTimeMillis()
                                },
                                label = { Text("Last $days days") }
                            )
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Purchases", money(purchaseTotal, currency),
                        "${rangeInvoices.size} invoices", modifier = Modifier.weight(1f))
                    StatCard("Stock value", money(stockValue, currency),
                        "${batches.size} batches", modifier = Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Units in", qtyText(unitsIn), "in period",
                        tint = OkColor, modifier = Modifier.weight(1f))
                    StatCard("Units out", qtyText(unitsOut), "in period",
                        tint = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Low stock", lowStock.size.toString(), "products",
                        tint = WarnColor, modifier = Modifier.weight(1f),
                        onClick = { onNavigate("alerts") })
                    StatCard("Expired units", qtyText(expiredUnits), "on hand",
                        tint = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f),
                        onClick = { onNavigate("expiry") })
                }
            }

            item { SectionTitle("Export") }
            item {
                AppCard {
                    ExportRow(
                        icon = Icons.Rounded.TableChart,
                        title = "Purchase register (CSV)",
                        hint = "${rangeInvoices.size} invoices in the selected period"
                    ) {
                        csvJob = "purchases-${
                            java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                                .format(java.util.Date())
                        }.csv" to
                            ExportUtil.csv(
                                listOf("Date", "Invoice", "Supplier", "Total ($currency)", "Notes"),
                                rangeInvoices.map {
                                    listOf(
                                        formatDate(it.purchaseDate),
                                        it.invoiceNo,
                                        supplierMap[it.supplierId]?.name ?: "",
                                        String.format(java.util.Locale.US, "%.2f", it.totalAmount),
                                        it.notes
                                    )
                                }
                            )
                        csvLauncher.launch(csvJob!!.first)
                    }
                    DividerLine()
                    ExportRow(
                        icon = Icons.Rounded.SwapVert,
                        title = "Stock movements (CSV)",
                        hint = "${rangeMoves.size} movements in the selected period"
                    ) {
                        csvJob = "movements-${
                            java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                                .format(java.util.Date())
                        }.csv" to
                            ExportUtil.csv(
                                listOf("Date", "Product", "Type", "Quantity", "Note"),
                                rangeMoves.map {
                                    listOf(
                                        formatDateTime(it.createdAt),
                                        productMap[it.productId]?.name ?: "Deleted product",
                                        it.type,
                                        String.format(java.util.Locale.US, "%.2f", it.quantity),
                                        it.note
                                    )
                                }
                            )
                        csvLauncher.launch(csvJob!!.first)
                    }
                    DividerLine()
                    ExportRow(
                        icon = Icons.Rounded.PictureAsPdf,
                        title = "Inventory report (PDF)",
                        hint = "${batches.size} active batches with expiry"
                    ) {
                        pdfJob = PdfJob(
                            filename = "inventory-${
                                java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                                    .format(java.util.Date())
                            }.pdf",
                            title = "Inventory report",
                            subtitle = "${shop?.name ?: "STOCKORA"} · ${formatDate(System.currentTimeMillis())} · ${money(stockValue, currency)}",
                            headers = listOf("Product", "Unit", "Batch", "Expiry", "Qty", "MRP", "Value"),
                            rows = batches.map { b ->
                                val p = productMap[b.productId]
                                listOf(
                                    p?.name ?: "Deleted product",
                                    p?.unit ?: "pcs",
                                    b.batchNo,
                                    formatDate(b.expiryDate),
                                    qtyText(b.qtyRemaining),
                                    money(b.mrp, currency),
                                    money(b.qtyRemaining * b.mrp, currency)
                                )
                            }
                        )
                        pdfLauncher.launch(pdfJob!!.filename)
                    }
                }
            }

            item { SectionTitle("Recent activity", "${audit.size}") }
            if (audit.isEmpty()) {
                item {
                    AppCard { Text("No audit records yet.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            } else {
                items(audit, key = { it.id }) { log ->
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(log.action.replace('_', ' '),
                                    style = MaterialTheme.typography.titleMedium)
                                Text(
                                    listOfNotNull(
                                        log.entity.takeIf { it.isNotBlank() },
                                        log.details.takeIf { it.isNotBlank() }
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            Text(formatDateTime(log.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ExportRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    hint: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(hint, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onClick) { Text("Export") }
    }
}
