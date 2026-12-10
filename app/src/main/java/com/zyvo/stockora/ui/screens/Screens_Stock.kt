@file:OptIn(ExperimentalMaterial3Api::class)

package com.zyvo.stockora.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zyvo.stockora.data.*
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StockScreen(vm: AppViewModel, onMenu: () -> Unit, onNavigate: (String) -> Unit) {
    val shop by vm.shop.collectAsState()
    val products by vm.products.collectAsState()
    val batches by vm.batches.collectAsState()
    val movements by vm.movements.collectAsState()
    val currency = shop?.currency ?: "PKR"
    val productMap = products.associateBy { it.id }
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(0) }
    var showIn by remember { mutableStateOf(false) }
    var showOut by remember { mutableStateOf(false) }
    var adjust by remember { mutableStateOf<InventoryBatch?>(null) }

    val filteredBatches = batches.filter { b ->
        val p = productMap[b.productId]
        query.isBlank() || (p?.name?.contains(query, true) == true) ||
            b.batchNo.contains(query, true) || (p?.barcode?.contains(query) == true)
    }
    val filteredMoves = movements.filter { m ->
        val p = productMap[m.productId]
        query.isBlank() || m.type.contains(query, true) ||
            (p?.name?.contains(query, true) == true) || m.note.contains(query, true)
    }

    ScreenScaffold(
        title = "Stock",
        subtitle = "${qtyText(products.sumOf { it.stockQty })} units · ${batches.size} active batches",
        onMenu = onMenu,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showIn = true },
                icon = { Icon(Icons.Rounded.AddBox, null) },
                text = { Text("Receive") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showIn = true },
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.Rounded.ArrowDownward, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp)); Text("Stock in")
                }
                OutlinedButton(
                    onClick = { showOut = true },
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.Rounded.ArrowUpward, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp)); Text("Stock out")
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.padding(horizontal = 16.dp)) {
                SearchField(query, { query = it }, "Search product, batch, barcode")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = tab == 0, onClick = { tab = 0 },
                        label = { Text("Batches (${batches.size})") })
                    FilterChip(selected = tab == 1, onClick = { tab = 1 },
                        label = { Text("Movements") })
                }
                Spacer(Modifier.height(4.dp))
            }

            if (tab == 0) {
                if (batches.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.Layers,
                        title = "No stock yet",
                        hint = "Receive stock through a purchase or the Stock in button to create your first batch.",
                        actionLabel = "Stock in", onAction = { showIn = true }
                    )
                } else if (filteredBatches.isEmpty()) {
                    EmptyState(icon = Icons.Rounded.SearchOff, title = "Nothing matches",
                        hint = "Try a different search.")
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredBatches, key = { it.id }) { b ->
                            val p = productMap[b.productId]
                            val expired = b.expiryDate != null && b.expiryDate < System.currentTimeMillis()
                            AppCard(onClick = { adjust = b }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    p?.let { ProductThumb(it, 44) }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(p?.name ?: "Unknown product",
                                            style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                        Text(
                                            "Batch ${b.batchNo} · ${formatDate(b.purchaseDate)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(5.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("${qtyText(b.qtyRemaining)} ${p?.unit ?: "pcs"}",
                                                style = MaterialTheme.typography.labelLarge)
                                            when {
                                                expired -> StatusChip("EXPIRED", MaterialTheme.colorScheme.error)
                                                b.expiryDate != null -> {
                                                    val d = daysLeft(b.expiryDate)
                                                    StatusChip(
                                                        if (d != null && d <= 30) "EXP ${d}d" else "EXP ${formatDate(b.expiryDate)}",
                                                        if (d != null && d <= 30) WarnColor else MaterialTheme.colorScheme.outline
                                                    )
                                                }
                                                else -> StatusChip("NO EXPIRY", MaterialTheme.colorScheme.outline)
                                            }
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(money(b.mrp, currency),
                                            style = MaterialTheme.typography.titleMedium)
                                        Text("MRP", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline)
                                    }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(72.dp)) }
                    }
                }
            } else {
                if (movements.isEmpty()) {
                    EmptyState(icon = Icons.Rounded.SwapVert, title = "No movements yet",
                        hint = "Every stock in, out, damage and adjustment is recorded here.")
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            TextButton(onClick = { onNavigate("reports") }) {
                                Icon(Icons.Rounded.BarChart, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Full movement report")
                            }
                        }
                        items(filteredMoves, key = { it.id }) { m ->
                            val product = productMap[m.productId]
                            val positive = m.quantity > 0
                            AppCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(38.dp)
                                            .background(
                                                (if (positive) OkColor else MaterialTheme.colorScheme.error)
                                                    .copy(alpha = 0.12f),
                                                RoundedCornerShape(10.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (positive) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                                            contentDescription = null,
                                            tint = if (positive) OkColor else MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(11.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(product?.name ?: "Deleted product",
                                            style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                        Text(
                                            "${m.type} · ${formatDateTime(m.createdAt)}" +
                                                if (m.note.isNotBlank()) " · ${m.note}" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2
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
                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }

    if (showIn) StockInDialog(vm, onDismiss = { showIn = false })
    if (showOut) StockOutDialog(vm, onDismiss = { showOut = false })
    adjust?.let { batch ->
        StockAdjustDialog(vm, batch, onDismiss = { adjust = null })
    }
}

@Composable
fun StockInDialog(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    initialProduct: Product? = null
) {
    val products by vm.products.collectAsState()
    val suppliers by vm.suppliers.collectAsState()
    val prefs by vm.prefsState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var product by remember { mutableStateOf(initialProduct) }
    var pick by remember { mutableStateOf(false) }
    var quantity by remember { mutableStateOf("") }
    var batchNo by remember {
        mutableStateOf("B-" + SimpleDateFormat("yyMMdd", Locale.US).format(Date()))
    }
    var expiry by remember { mutableStateOf<Long?>(null) }
    var supplierId by remember { mutableStateOf(initialProduct?.defaultSupplierId ?: "") }
    var mrp by remember {
        mutableStateOf(
            initialProduct?.mrp?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: ""
        )
    }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Stock in") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                AppCard(onClick = { pick = true }) {
                    Text(
                        if (product == null) "Choose product" else product!!.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (product == null) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        product?.let { "${qtyText(it.stockQty)} ${it.unit} in stock · MRP ${money(it.mrp, "PKR")}" }
                            ?: "Tap to select which product is being received",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(quantity, { quantity = it }, "Quantity",
                        modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                    Field(batchNo, { batchNo = it }, "Batch no",
                        modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                DatePickerField("Expiry date", expiry) { expiry = it }
                if (expiry != null) {
                    TextButton(onClick = { expiry = null }) { Text("Clear expiry") }
                }
                Spacer(Modifier.height(4.dp))
                SelectField(
                    "Supplier",
                    suppliers.firstOrNull { it.id == supplierId }?.name ?: "No supplier",
                    listOf("" to "No supplier") + suppliers.map { it.id to it.name },
                    onSelect = { supplierId = it }
                )
                Spacer(Modifier.height(8.dp))
                Field(mrp, { mrp = it }, "MRP per unit", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                Field(note, { note = it }, "Note (optional)", maxLines = 2)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && product != null && quantity.isNotBlank(),
                onClick = {
                    val qty = quantity.replace(",", "").toDoubleOrNull()
                    if (qty == null || qty <= 0) { error = "Enter a valid quantity"; return@TextButton }
                    busy = true; error = ""
                    scope.launch {
                        vm.stockIn(
                            productId = product!!.id,
                            quantity = qty,
                            batchNo = batchNo,
                            expiryDate = expiry,
                            supplierId = supplierId.ifBlank { null },
                            mrp = mrp.replace(",", "").toDoubleOrNull() ?: product!!.mrp,
                            note = note
                        ).onSuccess {
                            busy = false
                            toast(context, "Stock received")
                            onDismiss()
                        }.onFailure {
                            busy = false
                            error = it.message ?: "Could not receive stock"
                        }
                    }
                }
            ) { Text(if (busy) "Saving…" else "Receive") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )

    if (pick) {
        ProductPickDialog(products, "Stock in — pick product", onDismiss = { pick = false }) { p ->
            product = p
            if (supplierId.isBlank()) supplierId = p.defaultSupplierId ?: ""
            mrp = if (p.mrp % 1.0 == 0.0) p.mrp.toLong().toString() else p.mrp.toString()
        }
    }
}

@Composable
fun StockOutDialog(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    initialProduct: Product? = null
) {
    val products by vm.products.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var product by remember { mutableStateOf(initialProduct) }
    var pick by remember { mutableStateOf(false) }
    var quantity by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(MOVE_OUT) }
    var batchId by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var available by remember { mutableStateOf(emptyList<InventoryBatch>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(product?.id) {
        val id = product?.id ?: return@LaunchedEffect
        available = runCatching { vm.db.batchDao().availableForProduct(id) }.getOrDefault(emptyList())
    }

    val totalAvailable = available.sumOf { it.qtyRemaining }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Stock out") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                AppCard(onClick = { pick = true }) {
                    Text(if (product == null) "Choose product" else product!!.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (product == null) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface)
                    Text(
                        product?.let { "${qtyText(totalAvailable)} ${it.unit} available in batches" }
                            ?: "Tap to select which product is going out",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(MOVE_OUT to "Out", MOVE_DAMAGE to "Damage", MOVE_EXPIRED to "Expired").forEach { (t, label) ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Field(quantity, { quantity = it }, "Quantity", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                SelectField(
                    "Batch",
                    available.firstOrNull { it.id == batchId }?.let {
                        "${it.batchNo} · ${qtyText(it.qtyRemaining)} · ${formatDate(it.expiryDate)}"
                    } ?: "Auto (earliest expiry first)",
                    listOf("" to "Auto (earliest expiry first)") + available.map {
                        it.id to "${it.batchNo} · ${qtyText(it.qtyRemaining)} · ${formatDate(it.expiryDate)}"
                    },
                    onSelect = { batchId = it }
                )
                Spacer(Modifier.height(8.dp))
                Field(note, { note = it }, "Note (optional)", maxLines = 2)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && product != null && quantity.isNotBlank(),
                onClick = {
                    val qty = quantity.replace(",", "").toDoubleOrNull()
                    if (qty == null || qty <= 0) { error = "Enter a valid quantity"; return@TextButton }
                    busy = true; error = ""
                    scope.launch {
                        vm.stockOut(
                            productId = product!!.id,
                            quantity = qty,
                            type = type,
                            batchId = batchId.ifBlank { null },
                            note = note
                        ).onSuccess {
                            busy = false
                            toast(context, "Stock updated")
                            onDismiss()
                        }.onFailure {
                            busy = false
                            error = it.message ?: "Could not update stock"
                        }
                    }
                }
            ) { Text(if (busy) "Saving…" else "Confirm") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )

    if (pick) {
        ProductPickDialog(products, "Stock out — pick product", onDismiss = { pick = false }) { p ->
            product = p
            batchId = ""
        }
    }
}

@Composable
fun StockAdjustDialog(vm: AppViewModel, batch: InventoryBatch, onDismiss: () -> Unit) {
    val products by vm.products.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val product = products.firstOrNull { it.id == batch.productId }

    var newQty by remember { mutableStateOf(qtyText(batch.qtyRemaining)) }
    var countMode by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Adjust batch") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                FieldRow("Product", product?.name ?: "Unknown")
                FieldRow("Batch", batch.batchNo)
                FieldRow("Expiry", formatDate(batch.expiryDate))
                FieldRow("Current quantity", "${qtyText(batch.qtyRemaining)} ${product?.unit ?: "pcs"}")
                Spacer(Modifier.height(10.dp))
                Field(newQty, { newQty = it }, "New quantity", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = countMode, onCheckedChange = { countMode = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Physical count (reconcile)", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(8.dp))
                Field(note, { note = it }, "Reason / note", maxLines = 2)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    val qty = newQty.replace(",", "").toDoubleOrNull()
                    if (qty == null || qty < 0) { error = "Enter a valid quantity"; return@TextButton }
                    busy = true; error = ""
                    scope.launch {
                        vm.setBatchQuantity(batch.id, qty, countMode, note)
                            .onSuccess {
                                busy = false
                                toast(context, "Batch adjusted")
                                onDismiss()
                            }
                            .onFailure {
                                busy = false
                                error = it.message ?: "Could not adjust"
                            }
                    }
                }
            ) { Text(if (busy) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
}
