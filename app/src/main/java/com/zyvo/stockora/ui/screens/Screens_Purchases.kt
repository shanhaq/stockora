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

// ----------------------------------------------------------------- suppliers

@Composable
fun SuppliersScreen(vm: AppViewModel, onMenu: () -> Unit, onNavigate: (String) -> Unit) {
    val suppliers by vm.suppliers.collectAsState()
    val prefs by vm.prefsState.collectAsState()
    val me by vm.currentUser.collectAsState()
    val canManage = me?.permissionSet()?.contains(PERM_SUPPLIERS) != false
    var edit by remember { mutableStateOf<Supplier?>(null) }
    var adding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val filtered = suppliers.filter {
        query.isBlank() || it.name.contains(query, true) ||
            it.company.contains(query, true) || it.phone.contains(query)
    }

    ScreenScaffold(
        title = "Suppliers",
        subtitle = "${suppliers.size} suppliers",
        onMenu = onMenu,
        floatingActionButton = {
            if (canManage) {
                FloatingActionButton(onClick = { adding = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add supplier")
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SearchField(query, { query = it }, "Search name, company or phone")
                Spacer(Modifier.height(6.dp))
            }
            if (suppliers.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.LocalShipping,
                    title = "No suppliers yet",
                    hint = "Add the companies you buy stock from to attach purchases and returns to them.",
                    actionLabel = if (canManage) "Add supplier" else null,
                    onAction = { adding = true }
                )
            } else if (filtered.isEmpty()) {
                EmptyState(icon = Icons.Rounded.SearchOff, title = "Nothing matches",
                    hint = "Try a different search.")
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { s ->
                        AppCard(onClick = { if (canManage) edit = s else onNavigate("purchases") }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AvatarCircle(s.name)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text(
                                        listOfNotNull(
                                            s.company.takeIf { it.isNotBlank() },
                                            s.phone.takeIf { it.isNotBlank() }
                                        ).joinToString(" · ").ifBlank { "No contact details" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (canManage) {
                                    Icon(Icons.Rounded.ChevronRight, null,
                                        tint = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }

    if (adding || edit != null) {
        SupplierDialog(
            vm = vm,
            existing = edit,
            fallbackShopId = prefs.shopId,
            onDismiss = { adding = false; edit = null }
        )
    }
}

@Composable
private fun SupplierDialog(
    vm: AppViewModel,
    existing: Supplier?,
    fallbackShopId: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var company by remember { mutableStateOf(existing?.company ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var email by remember { mutableStateOf(existing?.email ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (existing == null) "Add supplier" else "Edit supplier") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                Field(name, { name = it }, "Supplier name")
                Spacer(Modifier.height(8.dp))
                Field(company, { company = it }, "Company (optional)")
                Spacer(Modifier.height(8.dp))
                Field(phone, { phone = it }, "Phone", keyboardType = KeyboardType.Phone)
                Spacer(Modifier.height(8.dp))
                Field(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
                Spacer(Modifier.height(8.dp))
                Field(address, { address = it }, "Address", maxLines = 2)
                Spacer(Modifier.height(8.dp))
                Field(notes, { notes = it }, "Notes", maxLines = 2)
                if (existing != null) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Delete supplier", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && name.isNotBlank(),
                onClick = {
                    busy = true; error = ""
                    val supplier = Supplier(
                        id = existing?.id ?: vm.newId(),
                        shopId = existing?.shopId ?: fallbackShopId,
                        name = name.trim(),
                        company = company.trim(),
                        phone = phone.trim(),
                        email = email.trim(),
                        address = address.trim(),
                        notes = notes.trim(),
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )
                    scope.launch {
                        vm.saveSupplier(supplier)
                            .onSuccess {
                                busy = false
                                toast(context, "Supplier saved")
                                onDismiss()
                            }
                            .onFailure {
                                busy = false
                                error = it.message ?: "Could not save supplier"
                            }
                    }
                }
            ) { Text(if (busy) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )

    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = "Delete supplier?",
            text = "‘${existing.name}’ will be removed from active lists. Past purchases stay for audit.",
            confirmLabel = "Delete", danger = true,
            onConfirm = {
                scope.launch {
                    vm.deleteSupplier(existing)
                        .onSuccess {
                            toast(context, "Supplier deleted")
                            onDismiss()
                        }
                        .onFailure { error = it.message ?: "Could not delete" }
                }
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

// ------------------------------------------------------------ purchase lists

@Composable
fun PurchaseListScreen(vm: AppViewModel, onMenu: () -> Unit, onNavigate: (String) -> Unit) {
    val invoices by vm.invoices.collectAsState()
    val suppliers by vm.suppliers.collectAsState()
    val shop by vm.shop.collectAsState()
    val currency = shop?.currency ?: "PKR"
    val supplierMap = suppliers.associateBy { it.id }
    var query by remember { mutableStateOf("") }

    val filtered = invoices.filter { inv ->
        query.isBlank() || inv.invoiceNo.contains(query, true) ||
            (supplierMap[inv.supplierId]?.name?.contains(query, true) == true) ||
            inv.notes.contains(query, true)
    }
    val total = invoices.sumOf { it.totalAmount }

    ScreenScaffold(
        title = "Purchases",
        subtitle = "${invoices.size} invoices · ${money(total, currency)}",
        onMenu = onMenu,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onNavigate("purchase_edit") },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text("New purchase") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SearchField(query, { query = it }, "Search invoice no, supplier or note")
                Spacer(Modifier.height(6.dp))
            }
            if (invoices.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.ReceiptLong,
                    title = "No purchase invoices",
                    hint = "Record a purchase to add stock in batches with expiry dates.",
                    actionLabel = "New purchase", onAction = { onNavigate("purchase_edit") }
                )
            } else if (filtered.isEmpty()) {
                EmptyState(icon = Icons.Rounded.SearchOff, title = "Nothing matches",
                    hint = "Try a different search.")
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { inv ->
                        AppCard(onClick = { onNavigate("purchase_detail/${inv.id}") }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(inv.invoiceNo, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        (supplierMap[inv.supplierId]?.name ?: "No supplier") +
                                            " · " + formatDate(inv.purchaseDate),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (inv.notes.isNotBlank()) {
                                        Text(inv.notes, style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline, maxLines = 1)
                                    }
                                }
                                Text(money(inv.totalAmount, currency),
                                    style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }
}

@Composable
fun PurchaseDetailScreen(vm: AppViewModel, invoiceId: String, onBack: () -> Unit) {
    val invoices by vm.invoices.collectAsState()
    val suppliers by vm.suppliers.collectAsState()
    val products by vm.products.collectAsState()
    val shop by vm.shop.collectAsState()
    val currency = shop?.currency ?: "PKR"
    val invoice = invoices.firstOrNull { it.id == invoiceId }
    val productMap = products.associateBy { it.id }
    val items by produceState(initialValue = emptyList<PurchaseItem>(), invoiceId) {
        value = runCatching { vm.db.purchaseDao().items(invoiceId) }.getOrDefault(emptyList())
    }

    ScreenScaffold(
        title = invoice?.invoiceNo ?: "Purchase",
        subtitle = invoice?.let { formatDate(it.purchaseDate) },
        onBack = onBack
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AppCard {
                    FieldRow("Supplier",
                        suppliers.firstOrNull { it.id == invoice?.supplierId }?.name ?: "No supplier")
                    FieldRow("Date", formatDate(invoice?.purchaseDate))
                    FieldRow("Invoice no", invoice?.invoiceNo ?: "—")
                    FieldRow("Items", "${items.size}")
                    FieldRow("Total", money(invoice?.totalAmount ?: 0.0, currency))
                    if (invoice != null && invoice.notes.isNotBlank()) {
                        FieldRow("Notes", invoice.notes)
                    }
                }
            }
            item { SectionTitle("Items received", "${items.size}") }
            if (items.isEmpty()) {
                item {
                    AppCard { Text("No items recorded on this invoice.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            } else {
                items(items, key = { it.id }) { item ->
                    val p = productMap[item.productId]
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            p?.let { ProductThumb(it, 42) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p?.name ?: "Deleted product",
                                    style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Batch ${item.batchNo} · expiry ${formatDate(item.expiryDate)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${qtyText(item.quantity)} × ${money(item.mrp, currency)}",
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${money(item.quantity * item.mrp, currency)}",
                                    style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

// ------------------------------------------------------------ purchase entry

@Composable
fun PurchaseEditScreen(vm: AppViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val suppliers by vm.suppliers.collectAsState()
    val products by vm.products.collectAsState()
    val shop by vm.shop.collectAsState()
    val currency = shop?.currency ?: "PKR"
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var supplierId by remember { mutableStateOf("") }
    var invoiceNo by remember { mutableStateOf("") }
    var purchaseDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var notes by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf<PurchaseLine>() }
    var lineProduct by remember { mutableStateOf<Product?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    val total = lines.sumOf { it.quantity * it.mrp }

    ScreenScaffold(
        title = "New purchase",
        subtitle = shop?.name,
        onBack = onBack,
        actions = {
            TextButton(
                enabled = !busy && lines.isNotEmpty() && invoiceNo.length >= 2,
                onClick = {
                    busy = true; error = ""
                    scope.launch {
                        vm.savePurchase(
                            supplierId = supplierId.ifBlank { null },
                            invoiceNo = invoiceNo.trim(),
                            purchaseDate = purchaseDate,
                            notes = notes,
                            lines = lines.toList()
                        ).onSuccess {
                            busy = false
                            toast(context, "Purchase saved")
                            onDone()
                        }.onFailure {
                            busy = false
                            error = it.message ?: "Could not save purchase"
                        }
                    }
                }
            ) { Text(if (busy) "Saving…" else "Save") }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (error.isNotBlank()) {
                Text(error, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
            AppCard {
                Field(invoiceNo, { invoiceNo = it }, "Invoice number")
                Spacer(Modifier.height(8.dp))
                DatePickerField("Purchase date", purchaseDate) { purchaseDate = it }
                Spacer(Modifier.height(8.dp))
                SelectField(
                    "Supplier",
                    suppliers.firstOrNull { it.id == supplierId }?.name ?: "No supplier",
                    listOf("" to "No supplier") + suppliers.map { it.id to it.name },
                    onSelect = { supplierId = it }
                )
                Spacer(Modifier.height(8.dp))
                Field(notes, { notes = it }, "Notes (optional)", maxLines = 2)
            }

            SectionTitle("Items", "${lines.size} · ${money(total, currency)}")
            if (lines.isEmpty()) {
                AppCard {
                    Text("Add each product received with its batch number, expiry date and MRP.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                lines.forEachIndexed { index, line ->
                    val p = products.firstOrNull { it.id == line.productId }
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p?.name ?: "Product", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Batch ${line.batchNo} · exp ${formatDate(line.expiryDate)} · " +
                                        "${qtyText(line.quantity)} × ${money(line.mrp, currency)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(money(line.quantity * line.mrp, currency),
                                style = MaterialTheme.typography.labelLarge)
                            IconButton(onClick = { lines.removeAt(index) }) {
                                Icon(Icons.Rounded.Close, "Remove",
                                    tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { lineProduct = products.firstOrNull() },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)
            ) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp)); Text("Add item")
            }
            if (products.isEmpty()) {
                Text("Add products first, then come back to record purchases.",
                    style = MaterialTheme.typography.bodySmall,
                    color = WarnColor)
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    lineProduct?.let { picked ->
        PurchaseLineDialog(
            products = products,
            currency = currency,
            initial = picked,
            defaultSupplierId = supplierId.ifBlank { null },
            onDismiss = { lineProduct = null },
            onAdd = { line ->
                lines.add(line)
                lineProduct = null
            }
        )
    }
}

@Composable
private fun PurchaseLineDialog(
    products: List<Product>,
    currency: String,
    initial: Product,
    defaultSupplierId: String?,
    onDismiss: () -> Unit,
    onAdd: (PurchaseLine) -> Unit
) {
    var product by remember { mutableStateOf(initial) }
    var pick by remember { mutableStateOf(false) }
    var quantity by remember { mutableStateOf("") }
    var batchNo by remember {
        mutableStateOf("B-" + java.text.SimpleDateFormat("yyMMdd", java.util.Locale.US)
            .format(java.util.Date()))
    }
    var expiry by remember { mutableStateOf<Long?>(null) }
    var mrp by remember {
        mutableStateOf(if (initial.mrp % 1.0 == 0.0) initial.mrp.toLong().toString() else initial.mrp.toString())
    }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Purchase item") },
        text = {
            Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState())) {
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                AppCard(onClick = { pick = true }) {
                    Text(product.name, style = MaterialTheme.typography.titleMedium)
                    Text("Tap to change product", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(quantity, { quantity = it }, "Quantity",
                        modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                    Field(batchNo, { batchNo = it }, "Batch no", modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                DatePickerField("Expiry date", expiry) { expiry = it }
                if (expiry != null) {
                    TextButton(onClick = { expiry = null }) { Text("Clear expiry") }
                }
                Field(mrp, { mrp = it }, "MRP per unit ($currency)",
                    keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                Field(notes, { notes = it }, "Notes (optional)")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val qty = quantity.replace(",", "").toDoubleOrNull()
                val price = mrp.replace(",", "").toDoubleOrNull()
                when {
                    qty == null || qty <= 0 -> error = "Enter a valid quantity"
                    batchNo.isBlank() -> error = "Batch number is required"
                    price == null || price < 0 -> error = "Enter a valid MRP"
                    else -> onAdd(
                        PurchaseLine(
                            productId = product.id,
                            quantity = qty,
                            batchNo = batchNo.trim(),
                            expiryDate = expiry,
                            mrp = price,
                            notes = notes.trim()
                        )
                    )
                }
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (pick) {
        ProductPickDialog(products, "Pick product", onDismiss = { pick = false }) { p ->
            product = p
            mrp = if (p.mrp % 1.0 == 0.0) p.mrp.toLong().toString() else p.mrp.toString()
        }
    }
}
