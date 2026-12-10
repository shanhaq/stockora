@file:OptIn(ExperimentalMaterial3Api::class)

package com.zyvo.stockora.ui.screens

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

@Composable
fun ReturnsScreen(vm: AppViewModel, onMenu: () -> Unit, onNavigate: (String) -> Unit) {
    val returns by vm.returns.collectAsState()
    val products by vm.products.collectAsState()
    val suppliers by vm.suppliers.collectAsState()
    val shop by vm.shop.collectAsState()
    val currency = shop?.currency ?: "PKR"
    val productMap = products.associateBy { it.id }
    val supplierMap = suppliers.associateBy { it.id }
    var showNew by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val filtered = returns.filter { r ->
        val p = productMap[r.productId]
        query.isBlank() || (p?.name?.contains(query, true) == true) ||
            (supplierMap[r.supplierId]?.name?.contains(query, true) == true) ||
            r.reason.contains(query, true)
    }
    val totalUnits = returns.sumOf { it.quantity }

    ScreenScaffold(
        title = "Returns",
        subtitle = "${returns.size} records · ${qtyText(totalUnits)} units",
        onMenu = onMenu,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNew = true },
                icon = { Icon(Icons.Rounded.AssignmentReturn, null) },
                text = { Text("New return") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SearchField(query, { query = it }, "Search product, supplier or reason")
                Spacer(Modifier.height(6.dp))
            }
            if (returns.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.AssignmentReturn,
                    title = "No returns recorded",
                    hint = "Return damaged, expired or unwanted stock to the supplier from here.",
                    actionLabel = "New return", onAction = { showNew = true }
                )
            } else if (filtered.isEmpty()) {
                EmptyState(icon = Icons.Rounded.SearchOff, title = "Nothing matches",
                    hint = "Try a different search.")
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { r ->
                        val p = productMap[r.productId]
                        AppCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                p?.let { ProductThumb(it, 42) }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p?.name ?: "Deleted product",
                                        style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text(
                                        (supplierMap[r.supplierId]?.name ?: "No supplier") +
                                            " · " + formatDate(r.returnDate),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    StatusChip(
                                        when (r.reason) {
                                            RET_DAMAGED -> "DAMAGED"
                                            RET_EXPIRED -> "EXPIRED"
                                            else -> "TO SUPPLIER"
                                        },
                                        if (r.reason == RET_SUPPLIER) MaterialTheme.colorScheme.primary else WarnColor
                                    )
                                }
                                Text("-${qtyText(r.quantity)} ${p?.unit ?: ""}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error)
                            }
                            if (r.note.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(r.note, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }

    if (showNew) {
        ReturnDialog(vm, currency, onDismiss = { showNew = false })
    }
}

@Composable
fun ReturnDialog(vm: AppViewModel, currency: String, onDismiss: () -> Unit) {
    val products by vm.products.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var product by remember { mutableStateOf<Product?>(null) }
    var pick by remember { mutableStateOf(false) }
    var batches by remember { mutableStateOf(emptyList<InventoryBatch>()) }
    var batchId by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf(RET_SUPPLIER) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(product?.id) {
        val id = product?.id ?: return@LaunchedEffect
        batches = runCatching { vm.db.batchDao().availableForProduct(id) }.getOrDefault(emptyList())
        batchId = batches.firstOrNull()?.id ?: ""
    }
    val selectedBatch = batches.firstOrNull { it.id == batchId }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("New return") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                AppCard(onClick = { pick = true }) {
                    Text(product?.name ?: "Choose product",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (product == null) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface)
                    Text(
                        product?.let { "${batches.size} batches on hand" }
                            ?: "Tap to select the product being returned",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (product != null && batches.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("This product has no stock on hand to return.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(8.dp))
                SelectField(
                    "Batch",
                    selectedBatch?.let {
                        "${it.batchNo} · ${qtyText(it.qtyRemaining)} · ${formatDate(it.expiryDate)}"
                    } ?: "Select batch",
                    batches.map {
                        it.id to "${it.batchNo} · ${qtyText(it.qtyRemaining)} · ${formatDate(it.expiryDate)}"
                    },
                    onSelect = { batchId = it }
                )
                Spacer(Modifier.height(8.dp))
                Field(quantity, { quantity = it }, "Quantity", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        RET_SUPPLIER to "To supplier",
                        RET_DAMAGED to "Damaged",
                        RET_EXPIRED to "Expired"
                    ).forEach { (r, label) ->
                        FilterChip(selected = reason == r, onClick = { reason = r },
                            label = { Text(label) }, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Field(note, { note = it }, "Note (optional)", maxLines = 2)
                selectedBatch?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("Value at MRP: ${money(it.qtyRemaining * it.mrp, currency)} on this batch",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && product != null && selectedBatch != null && quantity.isNotBlank(),
                onClick = {
                    val qty = quantity.replace(",", "").toDoubleOrNull()
                    if (qty == null || qty <= 0) { error = "Enter a valid quantity"; return@TextButton }
                    busy = true; error = ""
                    scope.launch {
                        vm.saveReturn(
                            supplierId = selectedBatch!!.supplierId,
                            productId = product!!.id,
                            batchId = selectedBatch!!.id,
                            quantity = qty,
                            reason = reason,
                            note = note
                        ).onSuccess {
                            busy = false
                            toast(context, "Return recorded")
                            onDismiss()
                        }.onFailure {
                            busy = false
                            error = it.message ?: "Could not record return"
                        }
                    }
                }
            ) { Text(if (busy) "Saving…" else "Return") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )

    if (pick) {
        ProductPickDialog(products, "Pick product to return", onDismiss = { pick = false }) { p ->
            product = p
        }
    }
}
