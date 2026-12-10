package com.zyvo.stockora.data

import androidx.room.withTransaction
import com.zyvo.stockora.util.Passwords
import kotlinx.serialization.json.Json
import java.util.UUID

data class PurchaseLine(
    val productId: String,
    val quantity: Double,
    val batchNo: String,
    val expiryDate: Long?,
    val mrp: Double,
    val notes: String = ""
)

data class AppNotificationDraft(
    val type: String,
    val title: String,
    val body: String,
    val refType: String = "",
    val refId: String = ""
)

class StockoraRepo(val db: StockoraDb) {

    private val shopDao get() = db.shopDao()
    private val userDao get() = db.userDao()
    private val deviceDao get() = db.deviceDao()
    private val categoryDao get() = db.categoryDao()
    private val supplierDao get() = db.supplierDao()
    private val productDao get() = db.productDao()
    private val purchaseDao get() = db.purchaseDao()
    private val batchDao get() = db.batchDao()
    private val movementDao get() = db.movementDao()
    private val returnDao get() = db.returnDao()
    private val notificationDao get() = db.notificationDao()
    private val auditDao get() = db.auditDao()

    // ------------------------------------------------------------------ setup
    suspend fun createShop(
        shopName: String,
        ownerName: String,
        email: String,
        password: String,
        currency: String = "PKR",
        ownerId: String? = null
    ): Result<User> = runCatching {
        val name = shopName.trim()
        val owner = ownerName.trim()
        val mail = email.trim().lowercase()
        require(name.length >= 2) { "Shop name is too short" }
        require(owner.length >= 2) { "Your name is too short" }
        require(mail.contains("@") && mail.contains(".")) { "Enter a valid email" }
        require(password.length >= 8) { "Password must be at least 8 characters" }
        require(userDao.byEmail(mail) == null) { "An account with this email already exists" }

        val now = System.currentTimeMillis()
        val shopId = UUID.randomUUID().toString()
        val salt = Passwords.newSalt()
        val user = User(
            id = ownerId ?: UUID.randomUUID().toString(),
            shopId = shopId,
            name = owner,
            email = mail,
            passwordHash = Passwords.hash(password, salt),
            passwordSalt = salt,
            role = ROLE_OWNER,
            permissions = ALL_PERMISSIONS.joinToString(","),
            createdAt = now,
            updatedAt = now
        )
        db.withTransaction {
            shopDao.upsert(Shop(id = shopId, name = name, ownerName = owner, currency = currency, createdAt = now, updatedAt = now))
            userDao.upsert(user)
            categoryDao.upsert(Category(id = UUID.randomUUID().toString(), shopId = shopId, name = "General", createdAt = now, updatedAt = now))
            audit(shopId, user.id, "SHOP_CREATED", "shop", shopId, name)
        }
        user
    }

    suspend fun login(email: String, password: String): Result<User> = runCatching {
        val user = userDao.byEmail(email.trim()) ?: error("No account found for this email")
        require(user.active) { "This account has been deactivated by the owner" }
        require(Passwords.verify(password, user.passwordSalt, user.passwordHash)) { "Wrong password" }
        user
    }

    suspend fun loginByCloudEmail(email: String): Result<User> = runCatching {
        userDao.byEmail(email.trim()) ?: error("No profile found for this account in the shop")
    }

    suspend fun shop(shopId: String): Shop? = shopDao.byId(shopId)

    suspend fun firstShop(): Shop? = shopDao.first()

    suspend fun updateShop(shop: Shop): Result<Unit> = runCatching {
        shopDao.upsert(shop.copy(updatedAt = System.currentTimeMillis(), pending = true))
    }

    suspend fun registerDevice(shopId: String, userId: String, deviceId: String, name: String) {
        val existing = deviceDao.byId(deviceId)
        val now = System.currentTimeMillis()
        if (existing == null) {
            deviceDao.upsert(
                Device(
                    id = deviceId, shopId = shopId, userId = userId,
                    name = name, createdAt = now, updatedAt = now
                )
            )
        } else {
            deviceDao.upsert(
                existing.copy(
                    shopId = shopId, userId = userId, name = name,
                    isActive = true, lastSeenAt = now, updatedAt = now, pending = true
                )
            )
        }
    }

    suspend fun device(deviceId: String): Device? = deviceDao.byId(deviceId)

    suspend fun deactivateDevice(deviceId: String) {
        deviceDao.deactivate(deviceId, System.currentTimeMillis())
    }

    // -------------------------------------------------------------- categories
    suspend fun saveCategory(shopId: String, name: String, existing: Category? = null): Result<Category> = runCatching {
        val clean = name.trim()
        require(clean.length >= 2) { "Category name is too short" }
        val duplicate = categoryDao.byName(shopId, clean)
        require(duplicate == null || duplicate.id == existing?.id) { "This category already exists" }
        val now = System.currentTimeMillis()
        val category = existing?.copy(name = clean, updatedAt = now, pending = true)
            ?: Category(id = UUID.randomUUID().toString(), shopId = shopId, name = clean, createdAt = now, updatedAt = now)
        categoryDao.upsert(category)
        category
    }

    suspend fun deleteCategory(shopId: String, category: Category, actorId: String): Result<Unit> = runCatching {
        db.withTransaction {
            var general = categoryDao.byName(shopId, "General")
            if (general == null || general.id == category.id) {
                general = Category(id = UUID.randomUUID().toString(), shopId = shopId, name = "General")
                categoryDao.upsert(general)
            }
            productDao.all(shopId).filter { it.categoryId == category.id }.forEach {
                productDao.upsert(it.copy(categoryId = general.id, updatedAt = System.currentTimeMillis(), pending = true))
            }
            categoryDao.upsert(category.copy(deleted = true, updatedAt = System.currentTimeMillis(), pending = true))
            audit(shopId, actorId, "CATEGORY_DELETED", "category", category.id, category.name)
        }
    }

    // --------------------------------------------------------------- suppliers
    suspend fun saveSupplier(supplier: Supplier): Result<Unit> = runCatching {
        require(supplier.name.trim().length >= 2) { "Supplier name is too short" }
        require(supplier.phone.isBlank() || supplier.phone.trim().length >= 6) { "Enter a valid phone number" }
        require(supplier.email.isBlank() || supplier.email.contains("@")) { "Enter a valid email" }
        supplierDao.upsert(
            supplier.copy(
                name = supplier.name.trim(),
                company = supplier.company.trim(),
                phone = supplier.phone.trim(),
                email = supplier.email.trim(),
                address = supplier.address.trim(),
                notes = supplier.notes.trim(),
                updatedAt = System.currentTimeMillis(),
                pending = true
            )
        )
    }

    suspend fun deleteSupplier(supplier: Supplier, actorId: String): Result<Unit> = runCatching {
        db.withTransaction {
            supplierDao.upsert(supplier.copy(deleted = true, updatedAt = System.currentTimeMillis(), pending = true))
            audit(supplier.shopId, actorId, "SUPPLIER_DELETED", "supplier", supplier.id, supplier.name)
        }
    }

    // ---------------------------------------------------------------- products
    suspend fun saveProduct(product: Product): Result<Product> = runCatching {
        val cleanName = product.name.trim()
        require(cleanName.length >= 2) { "Product name is too short" }
        require(product.mrp >= 0) { "MRP cannot be negative" }
        require(product.minStock >= 0) { "Minimum stock cannot be negative" }
        require(product.stockQty >= 0) { "Stock cannot be negative" }
        val barcode = product.barcode?.trim()?.takeIf { it.isNotEmpty() }
        val sku = product.sku?.trim()?.takeIf { it.isNotEmpty() }
        if (barcode != null) {
            val existing = productDao.byBarcode(product.shopId, barcode)
            require(existing == null || existing.id == product.id) {
                "Barcode already registered to '${existing?.name}'"
            }
        }
        if (sku != null) {
            val existing = productDao.bySku(product.shopId, sku)
            require(existing == null || existing.id == product.id) {
                "SKU already used by '${existing?.name}'"
            }
        }
        val saved = product.copy(
            name = cleanName,
            barcode = barcode,
            sku = sku,
            brand = product.brand.trim(),
            description = product.description.trim(),
            updatedAt = System.currentTimeMillis(),
            pending = true
        )
        productDao.upsert(saved)
        saved
    }

    suspend fun deleteProduct(product: Product, actorId: String): Result<Unit> = runCatching {
        db.withTransaction {
            productDao.upsert(product.copy(deleted = true, updatedAt = System.currentTimeMillis(), pending = true))
            audit(product.shopId, actorId, "PRODUCT_DELETED", "product", product.id, product.name)
        }
    }

    suspend fun productByBarcode(shopId: String, barcode: String): Product? =
        productDao.byBarcode(shopId, barcode.trim())

    // --------------------------------------------------------------- purchases
    suspend fun savePurchase(
        shopId: String,
        actorId: String,
        supplierId: String?,
        invoiceNo: String,
        purchaseDate: Long,
        notes: String,
        lines: List<PurchaseLine>
    ): Result<PurchaseInvoice> = runCatching {
        require(lines.isNotEmpty()) { "Add at least one product to the purchase" }
        val cleanInvoice = invoiceNo.trim()
        require(cleanInvoice.length >= 2) { "Invoice number is required" }
        require(purchaseDao.invoiceByNo(shopId, cleanInvoice) == null) {
            "Invoice '$cleanInvoice' already exists"
        }
        lines.forEach {
            require(it.quantity > 0) { "Quantity must be greater than zero" }
            require(it.batchNo.trim().isNotEmpty()) { "Batch number is required" }
            require(it.mrp >= 0) { "MRP cannot be negative" }
            require(productDao.byId(it.productId) != null) { "Product not found" }
        }
        val now = System.currentTimeMillis()
        val invoice = PurchaseInvoice(
            id = UUID.randomUUID().toString(),
            shopId = shopId,
            supplierId = supplierId,
            invoiceNo = cleanInvoice,
            purchaseDate = purchaseDate,
            notes = notes.trim(),
            totalAmount = lines.sumOf { it.quantity * it.mrp },
            createdBy = actorId,
            createdAt = now,
            updatedAt = now
        )
        db.withTransaction {
            purchaseDao.upsertInvoice(invoice)
            lines.forEach { line ->
                val product = productDao.byId(line.productId) ?: error("Product not found")
                val item = PurchaseItem(
                    id = UUID.randomUUID().toString(),
                    shopId = shopId,
                    invoiceId = invoice.id,
                    productId = line.productId,
                    quantity = line.quantity,
                    batchNo = line.batchNo.trim(),
                    expiryDate = line.expiryDate,
                    mrp = line.mrp,
                    notes = line.notes.trim(),
                    createdAt = now,
                    updatedAt = now
                )
                purchaseDao.upsertItems(listOf(item))
                val batch = InventoryBatch(
                    id = UUID.randomUUID().toString(),
                    shopId = shopId,
                    productId = line.productId,
                    supplierId = supplierId,
                    batchNo = item.batchNo,
                    purchaseDate = purchaseDate,
                    qtyReceived = line.quantity,
                    qtyRemaining = line.quantity,
                    expiryDate = line.expiryDate,
                    mrp = line.mrp,
                    invoiceNo = cleanInvoice,
                    notes = line.notes.trim(),
                    createdAt = now,
                    updatedAt = now
                )
                batchDao.upsert(batch)
                movementDao.upsert(
                    StockMovement(
                        id = UUID.randomUUID().toString(),
                        shopId = shopId,
                        productId = line.productId,
                        batchId = batch.id,
                        type = MOVE_PURCHASE,
                        quantity = line.quantity,
                        referenceId = invoice.id,
                        note = "Purchase $cleanInvoice · ${product.name}",
                        userId = actorId,
                        createdAt = now,
                        updatedAt = now
                    )
                )
                recalcStock(line.productId)
            }
            addNotification(
                shopId,
                AppNotificationDraft(
                    NOTIF_PURCHASE, "Purchase saved",
                    "$cleanInvoice · ${lines.size} item(s)", "invoice", invoice.id
                )
            )
            audit(shopId, actorId, "PURCHASE_CREATED", "invoice", invoice.id, "$cleanInvoice (${lines.size} items)")
        }
        invoice
    }

    // ------------------------------------------------------------------ stock
    /**
     * Stock OUT / DAMAGE / EXPIRED. If [batchId] is null, FEFO picks the
     * earliest-expiring non-expired batches. Returns the quantity applied.
     */
    suspend fun stockOut(
        shopId: String,
        actorId: String,
        productId: String,
        quantity: Double,
        type: String,
        batchId: String? = null,
        note: String = ""
    ): Result<Double> = runCatching {
        require(quantity > 0) { "Quantity must be greater than zero" }
        val product = productDao.byId(productId) ?: error("Product not found")
        val now = System.currentTimeMillis()
        var remaining = quantity
        db.withTransaction {
            if (batchId != null) {
                val batch = batchDao.byId(batchId) ?: error("Batch not found")
                require(!batch.deleted) { "Batch is deleted" }
                require(batch.productId == productId) { "Batch does not belong to this product" }
                require(batch.qtyRemaining >= quantity) {
                    "Batch has only ${fmtQty(batch.qtyRemaining)} ${product.unit} left"
                }
                if (type == MOVE_OUT) {
                    require(batch.expiryDate == null || batch.expiryDate >= now) {
                        "This batch is expired — use Damaged/Expired action"
                    }
                }
                applyBatchDelta(batch, -quantity, now)
                writeMovement(product, batch, type, -quantity, note, actorId, now)
                remaining = 0.0
            } else {
                val available = batchDao.availableForProduct(productId)
                    .filter { it.qtyRemaining > 0 }
                    .filter { type != MOVE_OUT || it.expiryDate == null || it.expiryDate >= now }
                val total = available.sumOf { it.qtyRemaining }
                require(total >= quantity) {
                    "Only ${fmtQty(total)} ${product.unit} available${if (type == MOVE_OUT) " (non-expired)" else ""}"
                }
                for (batch in available) {
                    if (remaining <= 0.0) break
                    val take = minOf(remaining, batch.qtyRemaining)
                    applyBatchDelta(batch, -take, now)
                    writeMovement(product, batch, type, -take, note, actorId, now)
                    remaining -= take
                }
            }
            recalcStock(productId)
            audit(
                shopId, actorId, "STOCK_${type}", "product", productId,
                "${fmtQty(quantity)} ${product.unit} · ${note.ifBlank { type }}"
            )
            addNotification(
                shopId,
                AppNotificationDraft(
                    NOTIF_ADJUSTMENT, "Stock $type",
                    "${product.name} · ${fmtQty(quantity)} ${product.unit}", "product", productId
                )
            )
        }
        quantity - remaining
    }

    /** Adjust (or physically count) one batch to an exact quantity. */
    suspend fun setBatchQuantity(
        shopId: String,
        actorId: String,
        batchId: String,
        newQuantity: Double,
        countMode: Boolean,
        note: String
    ): Result<Unit> = runCatching {
        require(newQuantity >= 0) { "Quantity cannot be negative" }
        val now = System.currentTimeMillis()
        db.withTransaction {
            val batch = batchDao.byId(batchId) ?: error("Batch not found")
            require(batch.shopId == shopId) { "Batch not found in this shop" }
            val delta = newQuantity - batch.qtyRemaining
            if (delta != 0.0) {
                batchDao.setRemaining(batchId, newQuantity, now)
                val product = productDao.byId(batch.productId) ?: error("Product not found")
                writeMovement(
                    product, batch,
                    if (countMode) MOVE_COUNT else MOVE_ADJUST,
                    delta, note, actorId, now
                )
                recalcStock(batch.productId)
                audit(
                    shopId, actorId,
                    if (countMode) "PHYSICAL_COUNT" else "STOCK_ADJUST",
                    "batch", batchId, "→ ${fmtQty(newQuantity)} · $note"
                )
            }
        }
    }

    /** Manual stock-in: always creates a new batch (never overwrites). */
    suspend fun stockIn(
        shopId: String,
        actorId: String,
        productId: String,
        quantity: Double,
        batchNo: String,
        expiryDate: Long?,
        supplierId: String?,
        mrp: Double,
        note: String
    ): Result<Unit> = runCatching {
        require(quantity > 0) { "Quantity must be greater than zero" }
        require(batchNo.trim().isNotEmpty()) { "Batch number is required" }
        require(mrp >= 0) { "MRP cannot be negative" }
        val product = productDao.byId(productId) ?: error("Product not found")
        val now = System.currentTimeMillis()
        db.withTransaction {
            val batch = InventoryBatch(
                id = UUID.randomUUID().toString(),
                shopId = shopId,
                productId = productId,
                supplierId = supplierId,
                batchNo = batchNo.trim(),
                purchaseDate = now,
                qtyReceived = quantity,
                qtyRemaining = quantity,
                expiryDate = expiryDate,
                mrp = mrp,
                notes = note.trim(),
                createdAt = now,
                updatedAt = now
            )
            batchDao.upsert(batch)
            writeMovement(product, batch, MOVE_IN, quantity, note, actorId, now)
            recalcStock(productId)
            audit(shopId, actorId, "STOCK_IN", "product", productId, "${fmtQty(quantity)} ${product.unit} · batch ${batch.batchNo}")
        }
    }

    // ---------------------------------------------------------------- returns
    suspend fun saveReturn(
        shopId: String,
        actorId: String,
        supplierId: String?,
        productId: String,
        batchId: String,
        quantity: Double,
        reason: String,
        note: String
    ): Result<Unit> = runCatching {
        require(quantity > 0) { "Return quantity must be greater than zero" }
        val now = System.currentTimeMillis()
        db.withTransaction {
            val batch = batchDao.byId(batchId) ?: error("Batch not found")
            val product = productDao.byId(productId) ?: error("Product not found")
            require(batch.qtyRemaining >= quantity) {
                "Batch has only ${fmtQty(batch.qtyRemaining)} ${product.unit} left"
            }
            returnDao.upsert(
                SupplierReturn(
                    id = UUID.randomUUID().toString(),
                    shopId = shopId,
                    supplierId = supplierId,
                    productId = productId,
                    batchId = batchId,
                    quantity = quantity,
                    returnDate = now,
                    reason = reason,
                    note = note.trim(),
                    userId = actorId,
                    createdAt = now,
                    updatedAt = now
                )
            )
            applyBatchDelta(batch, -quantity, now)
            writeMovement(product, batch, MOVE_RETURN, -quantity, "Return: $reason $note", actorId, now)
            recalcStock(productId)
            addNotification(
                shopId,
                AppNotificationDraft(
                    NOTIF_ADJUSTMENT, "Return recorded",
                    "${product.name} · ${fmtQty(quantity)} ${product.unit}", "product", productId
                )
            )
            audit(shopId, actorId, "RETURN_CREATED", "product", productId, "${fmtQty(quantity)} · $reason")
        }
    }

    // ------------------------------------------------------------ alerts/notes
    suspend fun refreshAlertNotifications(shopId: String, alertDays: Int) {
        val now = System.currentTimeMillis()
        val windowEnd = now + alertDays.toLong() * 86_400_000L
        val lowStock = productDao.lowStock(shopId)
        val expiring = batchDao.expiringList(shopId, now, windowEnd)
        val expired = batchDao.expiredList(shopId, now)

        lowStock.forEach { p ->
            addNotification(
                shopId,
                AppNotificationDraft(
                    NOTIF_LOW_STOCK, "Low stock: ${p.name}",
                    "Only ${fmtQty(p.stockQty)} ${p.unit} left (minimum ${fmtQty(p.minStock)})",
                    "product", p.id
                )
            )
        }
        expiring.forEach { b ->
            val p = productDao.byId(b.productId) ?: return@forEach
            val days = ((b.expiryDate ?: now) - now) / 86_400_000L
            addNotification(
                shopId,
                AppNotificationDraft(
                    NOTIF_EXPIRY, "Expiring in ${days.coerceAtLeast(0)} day(s): ${p.name}",
                    "Batch ${b.batchNo} · ${fmtQty(b.qtyRemaining)} ${p.unit}",
                    "batch", b.id
                )
            )
        }
        expired.forEach { b ->
            val p = productDao.byId(b.productId) ?: return@forEach
            addNotification(
                shopId,
                AppNotificationDraft(
                    NOTIF_EXPIRED, "Expired: ${p.name}",
                    "Batch ${b.batchNo} · ${fmtQty(b.qtyRemaining)} ${p.unit} expired",
                    "batch", b.id
                )
            )
        }
    }

    suspend fun pendingAlertCount(shopId: String, alertDays: Int): Int {
        val now = System.currentTimeMillis()
        return batchDao.expiringCount(shopId, now, now + alertDays * 86_400_000L) +
            batchDao.expiredCount(shopId, now) +
            productDao.lowStockCount(shopId)
    }

    suspend fun markNotificationsRead(shopId: String) {
        notificationDao.markAllRead(shopId, System.currentTimeMillis())
    }

    suspend fun markNotificationRead(id: String) {
        notificationDao.markRead(id, System.currentTimeMillis())
    }

    // ---------------------------------------------------------- backup/restore
    suspend fun exportBundle(shopId: String): BackupBundle {
        val shop = shopDao.byId(shopId) ?: error("Shop not found")
        return BackupBundle(
            shop = shop,
            users = userDao.all(shopId),
            devices = deviceDao.all(shopId),
            categories = categoryDao.all(shopId),
            suppliers = supplierDao.all(shopId),
            products = productDao.all(shopId),
            invoices = purchaseDao.recentInvoices(shopId, Int.MAX_VALUE),
            items = purchaseDao.allItems(shopId),
            batches = batchDao.active(shopId),
            movements = movementDao.recent(shopId, Int.MAX_VALUE),
            returns = returnDao.all(shopId),
            notifications = emptyList(),
            audit = auditDao.recent(shopId, Int.MAX_VALUE)
        )
    }

    suspend fun restoreBundle(bundle: BackupBundle): Result<User> = runCatching {
        val shop = bundle.shop
        require(shop.id.isNotBlank() && shop.name.isNotBlank()) { "Backup file is not valid" }
        val owner = bundle.users.firstOrNull { it.role == ROLE_OWNER && !it.deleted }
            ?: error("Backup has no active owner account")
        db.withTransaction {
            shopDao.upsert(shop.copy(pending = true))
            userDao.upsertAll(bundle.users.map { it.copy(pending = true) })
            deviceDao.upsertAll(bundle.devices.map { it.copy(pending = true) })
            categoryDao.upsertAll(bundle.categories.map { it.copy(pending = true) })
            supplierDao.upsertAll(bundle.suppliers.map { it.copy(pending = true) })
            productDao.upsertAll(bundle.products.map { it.copy(pending = true) })
            purchaseDao.upsertInvoices(bundle.invoices.map { it.copy(pending = true) })
            purchaseDao.upsertAllItems(bundle.items.map { it.copy(pending = true) })
            batchDao.upsertAll(bundle.batches.map { it.copy(pending = true) })
            movementDao.upsertAll(bundle.movements.map { it.copy(pending = true) })
            returnDao.upsertAll(bundle.returns.map { it.copy(pending = true) })
            auditDao.upsertAll(bundle.audit.map { it.copy(pending = true) })
        }
        owner
    }

    fun encodeBackup(bundle: BackupBundle): String = Json.encodeToString(BackupBundle.serializer(), bundle)

    fun decodeBackup(text: String): BackupBundle = Json.decodeFromString(BackupBundle.serializer(), text)

    // ---------------------------------------------------------------- helpers
    suspend fun recalcStock(productId: String) {
        val total = batchDao.totalRemaining(productId)
        productDao.setStock(productId, total, System.currentTimeMillis())
    }

    private suspend fun applyBatchDelta(batch: InventoryBatch, delta: Double, now: Long) {
        batchDao.addRemaining(batch.id, delta, now)
    }

    private suspend fun writeMovement(
        product: Product,
        batch: InventoryBatch,
        type: String,
        quantity: Double,
        note: String,
        actorId: String,
        now: Long
    ) {
        movementDao.upsert(
            StockMovement(
                id = UUID.randomUUID().toString(),
                shopId = product.shopId,
                productId = product.id,
                batchId = batch.id,
                type = type,
                quantity = quantity,
                referenceId = batch.invoiceNo,
                note = note,
                userId = actorId,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun audit(shopId: String, userId: String, action: String, entity: String, entityId: String, details: String = "") {
        auditDao.upsert(
            AuditLog(
                id = UUID.randomUUID().toString(),
                shopId = shopId,
                userId = userId,
                action = action,
                entity = entity,
                entityId = entityId,
                details = details,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun addNotification(shopId: String, draft: AppNotificationDraft) {
        notificationDao.clearDuplicates(shopId, draft.type, draft.refId)
        notificationDao.upsert(
            NotificationEntity(
                id = UUID.randomUUID().toString(),
                shopId = shopId,
                userId = null,
                type = draft.type,
                title = draft.title,
                body = draft.body,
                referenceType = draft.refType,
                referenceId = draft.refId
            )
        )
    }

    // ------------------------------------------------------------ sync support
    suspend fun dirtyCount(): Int =
        shopDao.dirty().size + userDao.dirty().size + deviceDao.dirty().size +
            categoryDao.dirty().size + supplierDao.dirty().size +
            productDao.all(db.shopDao().first()?.id ?: "").count { it.pending } +
            purchaseDao.dirtyInvoices().size + purchaseDao.dirtyItems().size +
            batchDao.dirty().size + movementDao.dirty().size +
            returnDao.dirty().size + notificationDao.dirty().size +
            auditDao.dirty().size

    companion object {
        fun fmtQty(q: Double): String =
            if (q % 1.0 == 0.0) q.toLong().toString() else String.format("%.2f", q)
    }
}
