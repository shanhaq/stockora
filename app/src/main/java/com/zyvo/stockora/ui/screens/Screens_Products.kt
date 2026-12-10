@file:OptIn(ExperimentalMaterial3Api::class)

package com.zyvo.stockora.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.zyvo.stockora.data.*
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.*
import com.zyvo.stockora.ui.components.DatePickerField
import com.zyvo.stockora.util.ImageStore
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun ProductsScreen(vm: AppViewModel, onMenu: () -> Unit = {}, onNavigate: (String) -> Unit) {
    val products by vm.products.collectAsState()
    val categories by vm.categories.collectAsState()
    val shop by vm.shop.collectAsState()
    val currency = shop?.currency ?: "PKR"
    var query by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    var lowOnly by remember { mutableStateOf(false) }

    val filtered = products.filter { p ->
        (query.isBlank() || p.name.contains(query, true) || p.barcode?.contains(query, true) == true ||
            p.sku?.contains(query, true) == true || p.brand.contains(query, true)) &&
            (categoryFilter == null || p.categoryId == categoryFilter) &&
            (!lowOnly || p.minStock > 0 && p.stockQty <= p.minStock)
    }
    val catNames = categories.associate { it.id to it.name }

    ScreenScaffold(
        title = "Products",
        subtitle = "${products.size} products · ${filtered.size} shown",
        onMenu = onMenu,
        actions = {
            IconButton(onClick = { onNavigate("scanner") }) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan barcode")
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onNavigate("product_edit") },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text("Add product") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SearchField(query, { query = it }, "Search name, barcode, SKU, brand")
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(selected = categoryFilter == null && !lowOnly, onClick = {
                            categoryFilter = null; lowOnly = false
                        }, label = { Text("All") })
                    }
                    item {
                        FilterChip(selected = lowOnly, onClick = { lowOnly = !lowOnly },
                            label = { Text("Low stock") },
                            leadingIcon = if (lowOnly) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null)
                    }
                    items(categories, key = { it.id }) { c ->
                        FilterChip(selected = categoryFilter == c.id, onClick = {
                            categoryFilter = if (categoryFilter == c.id) null else c.id
                        }, label = { Text(c.name) })
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            if (products.isEmpty()) {
                EmptyState(
                    title = "No products yet",
                    hint = "Add your first product to start tracking stock, batches and expiry.",
                    actionLabel = "Add product", onAction = { onNavigate("product_edit") }
                )
            } else if (filtered.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.SearchOff,
                    title = "Nothing matches",
                    hint = "Try a different search or clear the filters."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { p ->
                        val isLow = p.minStock > 0 && p.stockQty <= p.minStock
                        AppCard(onClick = { onNavigate("product_detail/${p.id}") }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ProductThumb(p, 46)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text(
                                        listOfNotNull(
                                            p.brand.takeIf { it.isNotBlank() },
                                            catNames[p.categoryId]
                                        ).joinToString(" · ").ifBlank { "Uncategorised" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            "${qtyText(p.stockQty)} ${p.unit}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isLow) WarnColor else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (isLow) StatusChip("LOW", WarnColor)
                                        if (!p.active) StatusChip("INACTIVE", MaterialTheme.colorScheme.outline)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(money(p.mrp, currency), style = MaterialTheme.typography.titleMedium)
                                    Text("MRP", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline)
                                }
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
fun ProductThumb(p: Product, size: Int) {
    val model = ImageStore.modelFor(p.imageUrl)
    if (model != null) {
        AsyncImage(
            model = model, contentDescription = p.name,
            modifier = Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
    } else {
        Box(
            Modifier.size(size.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Text(initials(p.name), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ProductEditScreen(vm: AppViewModel, productId: String?, onBack: () -> Unit, onDone: () -> Unit) {
    val prefs by vm.prefsState.collectAsState()
    val categories by vm.categories.collectAsState()
    val suppliers by vm.suppliers.collectAsState()
    val shop by vm.shop.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var product by remember { mutableStateOf<Product?>(null) }
    var name by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var barcode by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var mrp by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("pcs") }
    var minStock by remember { mutableStateOf("0") }
    var description by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf("") }
    var supplierId by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(true) }
    var imageUrl by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }

    LaunchedEffect(productId) {
        if (productId != null) {
            val p = vm.db.productDao().byId(productId)
            product = p
            if (p != null) {
                name = p.name; brand = p.brand; barcode = p.barcode ?: ""; sku = p.sku ?: ""
                mrp = if (p.mrp % 1.0 == 0.0) p.mrp.toLong().toString() else p.mrp.toString()
                unit = p.unit; minStock = qtyText(p.minStock); description = p.description
                categoryId = p.categoryId ?: ""; supplierId = p.defaultSupplierId ?: ""
                active = p.active; imageUrl = p.imageUrl
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) ImageStore.save(context, uri)?.let { imageUrl = it }
    }

    ScreenScaffold(
        title = if (productId == null) "Add product" else "Edit product",
        subtitle = shop?.name,
        onBack = onBack,
        actions = {
            TextButton(
                onClick = {
                    busy = true; error = ""
                    scope.launch {
                        val base = product ?: Product(
                            id = vm.newId(),
                            shopId = prefs.shopId,
                            name = name,
                            createdAt = System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
                        )
                        val saved = base.copy(
                            name = name, brand = brand, barcode = barcode.ifBlank { null },
                            sku = sku.ifBlank { null },
                            mrp = mrp.replace(",", "").toDoubleOrNull() ?: 0.0,
                            unit = unit,
                            minStock = minStock.replace(",", "").toDoubleOrNull() ?: 0.0,
                            description = description,
                            categoryId = categoryId.ifBlank { null },
                            defaultSupplierId = supplierId.ifBlank { null },
                            active = active,
                            imageUrl = imageUrl
                        )
                        vm.saveProduct(saved)
                            .onSuccess { busy = false; onDone() }
                            .onFailure { busy = false; error = it.message ?: "Could not save" }
                    }
                },
                enabled = !busy && name.isNotBlank()
            ) { Text(if (busy) "Saving…" else "Save") }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (error.isNotBlank()) {
                Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(74.dp).clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        val model = ImageStore.modelFor(imageUrl)
                        if (model != null) {
                            AsyncImage(model = model, contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        } else {
                            Icon(Icons.Rounded.Image, null, tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        SecondaryButton("Choose image", onClick = { imagePicker.launch("image/*") })
                        TextButton(onClick = { imageUrl = null }) { Text("Remove", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }

            AppCard {
                Field(name, { name = it }, "Product name *")
                Spacer(Modifier.height(10.dp))
                Field(brand, { brand = it }, "Brand / company")
                Spacer(Modifier.height(10.dp))
                Field(
                    barcode, { barcode = it }, "Barcode",
                    trailing = {
                        IconButton(onClick = { showScanner = true }) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan")
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                Field(sku, { sku = it }, "SKU / Product ID")
                Spacer(Modifier.height(10.dp))
                Field(mrp, { mrp = it }, "MRP", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectField(
                        "Unit", unit,
                        listOf("pcs", "kg", "g", "ltr", "ml", "box", "pack", "strip", "bottle", "sachet")
                            .map { it to it },
                        { unit = it }, Modifier.weight(1f)
                    )
                    Box(Modifier.weight(1f)) {
                        Field(minStock, { minStock = it }, "Min stock", keyboardType = KeyboardType.Decimal)
                    }
                }
                if (productId != null) {
                    Text(
                        "Current stock: ${qtyText(product?.stockQty ?: 0.0)} ${product?.unit ?: unit} — use Stock Management to change it",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            AppCard {
                SelectField(
                    "Category", categories.firstOrNull { it.id == categoryId }?.name ?: "General",
                    listOf("" to "General") + categories.map { it.id to it.name },
                    { categoryId = it }
                )
                Spacer(Modifier.height(10.dp))
                SelectField(
                    "Default supplier", suppliers.firstOrNull { it.id == supplierId }?.name ?: "None",
                    listOf("" to "None") + suppliers.map { it.id to it.name },
                    { supplierId = it }
                )
                Spacer(Modifier.height(10.dp))
                Field(description, { description = it }, "Description", maxLines = 3)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Active", style = MaterialTheme.typography.titleMedium)
                        Text("Inactive products stay in history but are hidden from pickers",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = active, onCheckedChange = { active = it })
                }
            }

            Spacer(Modifier.height(4.dp))
            PrimaryButton(
                text = if (productId == null) "Save product" else "Save changes",
                onClick = {
                    busy = true; error = ""
                    scope.launch {
                        val base = product ?: Product(id = vm.newId(), shopId = prefs.shopId, name = name)
                        val saved = base.copy(
                            name = name, brand = brand, barcode = barcode.ifBlank { null },
                            sku = sku.ifBlank { null },
                            mrp = mrp.replace(",", "").toDoubleOrNull() ?: 0.0,
                            unit = unit,
                            minStock = minStock.replace(",", "").toDoubleOrNull() ?: 0.0,
                            description = description, categoryId = categoryId.ifBlank { null },
                            defaultSupplierId = supplierId.ifBlank { null },
                            active = active, imageUrl = imageUrl
                        )
                        vm.saveProduct(saved)
                            .onSuccess { busy = false; onDone() }
                            .onFailure { busy = false; error = it.message ?: "Could not save" }
                    }
                },
                loading = busy, enabled = name.isNotBlank()
            )
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showScanner) {
        BarcodeScanDialog(
            onDismiss = { showScanner = false },
            onResult = { code ->
                barcode = code
                scope.launch {
                    val existing = vm.repo.productByBarcode(prefs.shopId, code)
                    if (existing != null && existing.id != productId) {
                        error = "Barcode already registered to '${existing.name}'"
                    }
                }
            }
        )
    }
}

@Composable
fun ProductDetailScreen(vm: AppViewModel, productId: String, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val shop by vm.shop.collectAsState()
    val currency = shop?.currency ?: "PKR"
    val products by vm.products.collectAsState()
    val suppliers by vm.suppliers.collectAsState()
    val categories by vm.categories.collectAsState()
    val product = products.firstOrNull { it.id == productId }
    val batches by produceState(initialValue = emptyList<InventoryBatch>(), productId) {
        vm.db.batchDao().observeByProduct(productId).collect { value = it }
    }
    val movements by produceState(initialValue = emptyList<StockMovement>(), productId) {
        vm.db.movementDao().observeByProduct(productId).collect { value = it }
    }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    ScreenScaffold(
        title = product?.name ?: "Product",
        subtitle = product?.brand?.takeIf { it.isNotBlank() } ?: categories.firstOrNull { it.id == product?.categoryId }?.name,
        onBack = onBack,
        actions = {
            product?.let { p ->
                IconButton(onClick = { onNavigate("product_edit?productId=${p.id}") }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit")
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    ) { padding ->
        if (product == null) {
            LoadingState()
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProductThumb(product, 72)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(product.name, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    listOfNotNull(
                                        product.brand.takeIf { it.isNotBlank() },
                                        categories.firstOrNull { it.id == product.categoryId }?.name
                                    ).joinToString(" · ").ifBlank { "Uncategorised" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusChip(if (product.active) "ACTIVE" else "INACTIVE",
                                        if (product.active) OkColor else MaterialTheme.colorScheme.outline)
                                    if (product.minStock > 0 && product.stockQty <= product.minStock) {
                                        StatusChip("LOW STOCK", WarnColor)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatCard("In stock", "${qtyText(product.stockQty)} ${product.unit}",
                                "min ${qtyText(product.minStock)}", modifier = Modifier.weight(1f))
                            StatCard("MRP", money(product.mrp, currency), "per ${product.unit}",
                                modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        FieldRow("Barcode", product.barcode ?: "—")
                        FieldRow("SKU", product.sku ?: "—")
                        FieldRow("Default supplier",
                            suppliers.firstOrNull { it.id == product.defaultSupplierId }?.name ?: "—")
                        if (product.description.isNotBlank()) FieldRow("Description", product.description)
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onNavigate("stock") },
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp)
                        ) {
                            Icon(Icons.Rounded.SwapVert, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp)); Text("Stock")
                        }
                        OutlinedButton(
                            onClick = { onNavigate("returns") },
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp)
                        ) {
                            Icon(Icons.Rounded.AssignmentReturn, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp)); Text("Return")
                        }
                    }
                }

                item { SectionTitle("Batches", "${batches.size} total") }
                if (batches.isEmpty()) {
                    item { AppCard { Text("No batches — receive stock through a purchase or stock-in.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                } else {
                    items(batches, key = { it.id }) { b ->
                        val days = daysLeft(b.expiryDate)
                        val tint = when {
                            days == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            days < 0 -> MaterialTheme.colorScheme.error
                            days <= 7 -> WarnColor
                            else -> OkColor
                        }
                        AppCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Batch ${b.batchNo}", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Expiry ${formatDate(b.expiryDate)} · ${b.invoiceNo.ifBlank { "no invoice" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("${qtyText(b.qtyRemaining)} ${product.unit}",
                                        style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        when {
                                            days == null -> "No expiry"
                                            days < 0 -> "Expired"
                                            else -> "$days days left"
                                        },
                                        style = MaterialTheme.typography.labelSmall, color = tint
                                    )
                                }
                            }
                            if (b.qtyRemaining > 0) {
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { (b.qtyRemaining / b.qtyReceived.coerceAtLeast(0.001)).toFloat() },
                                    modifier = Modifier.fillMaxWidth().height(4.dp),
                                    color = tint,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                    }
                }

                item { SectionTitle("Movement history", "${movements.size} records") }
                if (movements.isEmpty()) {
                    item { AppCard { Text("No movements recorded for this product yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                } else {
                    items(movements.take(20), key = { it.id }) { m ->
                        val positive = m.quantity > 0
                        AppCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(m.type, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${formatDateTime(m.createdAt)}${if (m.note.isNotBlank()) " · ${m.note}" else ""}",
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
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }

    if (confirmDelete && product != null) {
        ConfirmDialog(
            title = "Delete product?",
            text = "‘${product.name}’ will be removed from active lists. Its batches and movement history stay for audit.",
            confirmLabel = "Delete", danger = true,
            onConfirm = {
                scope.launch {
                    vm.deleteProduct(product)
                        .onSuccess {
                            ExportUtilShare(context, "Deleted ${product.name}")
                            onBack()
                        }
                }
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

private fun ExportUtilShare(context: android.content.Context, message: String) {
    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
}

@Composable
fun BarcodeScanDialog(onDismiss: () -> Unit, onResult: (String) -> Unit) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPermission = it
    }
    var manual by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Scan barcode") },
        text = {
            Column {
                if (hasPermission) {
                    Box(
                        Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                    ) {
                        CameraBarcodePreview { code -> onResult(code); onDismiss() }
                        Box(
                            Modifier.align(Alignment.Center)
                                .fillMaxWidth(0.72f).height(110.dp)
                                .background(Color.White.copy(alpha = 0.08f))
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                } else {
                    Text(
                        "Camera permission is needed to scan. You can also type the barcode below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Field(manual, { manual = it }, "Barcode", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Supports EAN, UPC, Code 128/39, QR and more",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (manual.isNotBlank()) { onResult(manual.trim()); onDismiss() }
            }) { Text("Use code") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun CameraBarcodePreview(onBarcode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build()
        )
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val handled = remember { AtomicBoolean(false) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { imageProxy: ImageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage == null) { imageProxy.close(); return@setAnalyzer }
                    val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                    scanner.process(input)
                        .addOnSuccessListener { barcodes ->
                            val code = barcodes.firstOrNull()?.rawValue
                            if (!code.isNullOrBlank() && handled.compareAndSet(false, true)) {
                                ContextCompat.getMainExecutor(context).execute { onBarcode(code) }
                            }
                        }
                        .addOnCompleteListener { imageProxy.close() }
                }
                p.unbindAll()
                p.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
                )
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { provider?.unbindAll() }
            executor.shutdown()
            scanner.close()
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}
