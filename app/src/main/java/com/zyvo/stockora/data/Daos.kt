package com.zyvo.stockora.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ShopDao {
    @Query("SELECT * FROM shops WHERE id = :id")
    suspend fun byId(id: String): Shop?

    @Query("SELECT * FROM shops WHERE id = :id")
    fun observe(id: String): Flow<Shop?>

    @Query("SELECT * FROM shops ORDER BY createdAt LIMIT 1")
    suspend fun first(): Shop?

    @Upsert suspend fun upsert(shop: Shop)

    @Query("SELECT * FROM shops WHERE pending = 1")
    suspend fun dirty(): List<Shop>

    @Query("UPDATE shops SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)
}

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE shopId = :shopId AND deleted = 0 ORDER BY role, name")
    fun observeAll(shopId: String): Flow<List<User>>

    @Query("SELECT * FROM users WHERE shopId = :shopId AND deleted = 0 ORDER BY role, name")
    suspend fun all(shopId: String): List<User>

    @Query("SELECT * FROM users WHERE LOWER(email) = LOWER(:email) AND deleted = 0 LIMIT 1")
    suspend fun byEmail(email: String): User?

    @Query("SELECT * FROM users WHERE id = :id")
    suspend fun byId(id: String): User?

    @Query("SELECT * FROM users WHERE id = :id")
    fun observeById(id: String): Flow<User?>

    @Query("SELECT COUNT(*) FROM users WHERE shopId = :shopId AND deleted = 0")
    suspend fun count(shopId: String): Int

    @Upsert suspend fun upsert(user: User)

    @Upsert suspend fun upsertAll(users: List<User>)

    @Query("SELECT * FROM users WHERE pending = 1")
    suspend fun dirty(): List<User>

    @Query("UPDATE users SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("UPDATE users SET active = :active, updatedAt = :now, pending = 1 WHERE id = :id")
    suspend fun setActive(id: String, active: Boolean, now: Long)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun hardDelete(id: String)
}

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices WHERE shopId = :shopId AND deleted = 0 ORDER BY lastSeenAt DESC")
    fun observeAll(shopId: String): Flow<List<Device>>

    @Query("SELECT * FROM devices WHERE shopId = :shopId AND deleted = 0")
    suspend fun all(shopId: String): List<Device>

    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun byId(id: String): Device?

    @Upsert suspend fun upsert(device: Device)

    @Upsert suspend fun upsertAll(devices: List<Device>)

    @Query("SELECT * FROM devices WHERE pending = 1")
    suspend fun dirty(): List<Device>

    @Query("UPDATE devices SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("UPDATE devices SET isActive = 0, updatedAt = :now, pending = 1 WHERE id = :id")
    suspend fun deactivate(id: String, now: Long)

    @Query("UPDATE devices SET lastSeenAt = :now, updatedAt = :now, pending = 1 WHERE id = :id")
    suspend fun touch(id: String, now: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE shopId = :shopId AND deleted = 0 ORDER BY name")
    fun observeAll(shopId: String): Flow<List<Category>>

    @Query("SELECT * FROM categories WHERE shopId = :shopId AND deleted = 0 ORDER BY name")
    suspend fun all(shopId: String): List<Category>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun byId(id: String): Category?

    @Query("SELECT * FROM categories WHERE shopId = :shopId AND LOWER(name) = LOWER(:name) AND deleted = 0 LIMIT 1")
    suspend fun byName(shopId: String, name: String): Category?

    @Upsert suspend fun upsert(category: Category)

    @Upsert suspend fun upsertAll(categories: List<Category>)

    @Query("SELECT * FROM categories WHERE pending = 1")
    suspend fun dirty(): List<Category>

    @Query("UPDATE categories SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers WHERE shopId = :shopId AND deleted = 0 ORDER BY name")
    fun observeAll(shopId: String): Flow<List<Supplier>>

    @Query("SELECT * FROM suppliers WHERE shopId = :shopId AND deleted = 0 ORDER BY name")
    suspend fun all(shopId: String): List<Supplier>

    @Query("SELECT * FROM suppliers WHERE id = :id")
    suspend fun byId(id: String): Supplier?

    @Query("SELECT * FROM suppliers WHERE id = :id")
    fun observeById(id: String): Flow<Supplier?>

    @Query("SELECT COUNT(*) FROM suppliers WHERE shopId = :shopId AND deleted = 0")
    suspend fun count(shopId: String): Int

    @Upsert suspend fun upsert(supplier: Supplier)

    @Upsert suspend fun upsertAll(suppliers: List<Supplier>)

    @Query("SELECT * FROM suppliers WHERE pending = 1")
    suspend fun dirty(): List<Supplier>

    @Query("UPDATE suppliers SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE shopId = :shopId AND deleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeAll(shopId: String): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE shopId = :shopId AND deleted = 0 ORDER BY name COLLATE NOCASE")
    suspend fun all(shopId: String): List<Product>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun byId(id: String): Product?

    @Query("SELECT * FROM products WHERE id = :id")
    fun observeById(id: String): Flow<Product?>

    @Query("SELECT * FROM products WHERE shopId = :shopId AND LOWER(barcode) = LOWER(:barcode) AND deleted = 0 LIMIT 1")
    suspend fun byBarcode(shopId: String, barcode: String): Product?

    @Query("SELECT * FROM products WHERE shopId = :shopId AND pending = 1")
    suspend fun dirty(shopId: String): List<Product>

    @Query("UPDATE products SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("SELECT COUNT(*) FROM products WHERE shopId = :shopId AND deleted = 0")
    suspend fun countAll(shopId: String): Int

    @Query("SELECT COUNT(*) FROM products WHERE shopId = :shopId AND deleted = 0 AND active = 1")
    suspend fun countActive(shopId: String): Int

    @Query("SELECT IFNULL(SUM(stockQty), 0) FROM products WHERE shopId = :shopId AND deleted = 0")
    suspend fun totalUnits(shopId: String): Double

    @Query("SELECT COUNT(*) FROM products WHERE shopId = :shopId AND deleted = 0 AND minStock > 0 AND stockQty <= minStock")
    suspend fun lowStockCount(shopId: String): Int

    @Query("SELECT * FROM products WHERE shopId = :shopId AND deleted = 0 AND minStock > 0 AND stockQty <= minStock ORDER BY (stockQty - minStock)")
    fun observeLowStock(shopId: String): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE shopId = :shopId AND deleted = 0 AND minStock > 0 AND stockQty <= minStock ORDER BY (stockQty - minStock)")
    suspend fun lowStock(shopId: String): List<Product>

    @Query("SELECT * FROM products WHERE shopId = :shopId AND deleted = 0 AND LOWER(sku) = LOWER(:sku) LIMIT 1")
    suspend fun bySku(shopId: String, sku: String): Product?

    @Query("SELECT COUNT(*) FROM products WHERE shopId = :shopId AND deleted = 0 AND categoryId = :categoryId")
    suspend fun countInCategory(shopId: String, categoryId: String): Int

    @Upsert suspend fun upsert(product: Product)

    @Upsert suspend fun upsertAll(products: List<Product>)

    @Query("UPDATE products SET stockQty = stockQty + :delta, updatedAt = :now, pending = 1 WHERE id = :id")
    suspend fun addStock(id: String, delta: Double, now: Long)

    @Query("UPDATE products SET stockQty = :qty, updatedAt = :now, pending = 1 WHERE id = :id")
    suspend fun setStock(id: String, qty: Double, now: Long)
}

@Dao
interface PurchaseDao {
    @Query("SELECT * FROM purchase_invoices WHERE shopId = :shopId AND deleted = 0 ORDER BY purchaseDate DESC, createdAt DESC")
    fun observeInvoices(shopId: String): Flow<List<PurchaseInvoice>>

    @Query("SELECT * FROM purchase_invoices WHERE id = :id")
    suspend fun invoice(id: String): PurchaseInvoice?

    @Query("SELECT * FROM purchase_invoices WHERE shopId = :shopId AND deleted = 0 ORDER BY purchaseDate DESC, createdAt DESC LIMIT :limit")
    suspend fun recentInvoices(shopId: String, limit: Int): List<PurchaseInvoice>

    @Query("SELECT * FROM purchase_invoices WHERE shopId = :shopId AND invoiceNo = :invoiceNo AND deleted = 0 LIMIT 1")
    suspend fun invoiceByNo(shopId: String, invoiceNo: String): PurchaseInvoice?

    @Query("SELECT * FROM purchase_invoices WHERE shopId = :shopId AND supplierId = :supplierId AND deleted = 0 ORDER BY purchaseDate DESC")
    suspend fun invoicesBySupplier(shopId: String, supplierId: String): List<PurchaseInvoice>

    @Query("SELECT * FROM purchase_items WHERE invoiceId = :invoiceId AND deleted = 0")
    suspend fun items(invoiceId: String): List<PurchaseItem>

    @Query("SELECT * FROM purchase_items WHERE shopId = :shopId AND productId = :productId AND deleted = 0 ORDER BY createdAt DESC")
    suspend fun itemsByProduct(shopId: String, productId: String): List<PurchaseItem>

    @Query("SELECT * FROM purchase_items WHERE shopId = :shopId AND deleted = 0")
    suspend fun allItems(shopId: String): List<PurchaseItem>

    @Upsert suspend fun upsertInvoice(invoice: PurchaseInvoice)

    @Upsert suspend fun upsertItems(items: List<PurchaseItem>)

    @Upsert suspend fun upsertInvoices(invoices: List<PurchaseInvoice>)

    @Upsert suspend fun upsertAllItems(items: List<PurchaseItem>)

    @Query("SELECT * FROM purchase_invoices WHERE pending = 1")
    suspend fun dirtyInvoices(): List<PurchaseInvoice>

    @Query("SELECT * FROM purchase_items WHERE pending = 1")
    suspend fun dirtyItems(): List<PurchaseItem>

    @Query("UPDATE purchase_invoices SET pending = 0 WHERE id = :id")
    suspend fun markInvoiceSynced(id: String)

    @Query("UPDATE purchase_items SET pending = 0 WHERE id = :id")
    suspend fun markItemSynced(id: String)
}

@Dao
interface BatchDao {
    @Query("SELECT * FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 ORDER BY CASE WHEN expiryDate IS NULL THEN 1 ELSE 0 END, expiryDate ASC, createdAt ASC")
    fun observeActive(shopId: String): Flow<List<InventoryBatch>>

    @Query("SELECT * FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 ORDER BY CASE WHEN expiryDate IS NULL THEN 1 ELSE 0 END, expiryDate ASC, createdAt ASC")
    suspend fun active(shopId: String): List<InventoryBatch>

    @Query("SELECT * FROM inventory_batches WHERE productId = :productId AND deleted = 0 ORDER BY CASE WHEN expiryDate IS NULL THEN 1 ELSE 0 END, expiryDate ASC, createdAt ASC")
    fun observeByProduct(productId: String): Flow<List<InventoryBatch>>

    @Query("SELECT * FROM inventory_batches WHERE productId = :productId AND deleted = 0 AND qtyRemaining > 0 ORDER BY CASE WHEN expiryDate IS NULL THEN 1 ELSE 0 END, expiryDate ASC, createdAt ASC")
    suspend fun availableForProduct(productId: String): List<InventoryBatch>

    @Query("SELECT * FROM inventory_batches WHERE id = :id")
    suspend fun byId(id: String): InventoryBatch?

    @Query("SELECT * FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 AND expiryDate IS NOT NULL AND expiryDate < :before AND expiryDate >= :from")
    fun observeExpiring(shopId: String, from: Long, before: Long): Flow<List<InventoryBatch>>

    @Query("SELECT * FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 AND expiryDate IS NOT NULL AND expiryDate < :before")
    fun observeExpired(shopId: String, before: Long): Flow<List<InventoryBatch>>

    @Query("SELECT * FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 AND expiryDate IS NULL")
    fun observeNoExpiry(shopId: String): Flow<List<InventoryBatch>>

    @Query("SELECT * FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 AND expiryDate IS NOT NULL AND expiryDate BETWEEN :from AND :to")
    fun observeExpiringBetween(shopId: String, from: Long, to: Long): Flow<List<InventoryBatch>>

    @Query("SELECT COUNT(*) FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 AND expiryDate IS NOT NULL AND expiryDate BETWEEN :from AND :to")
    suspend fun expiringCount(shopId: String, from: Long, to: Long): Int

    @Query("SELECT * FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 AND expiryDate IS NOT NULL AND expiryDate BETWEEN :from AND :to ORDER BY expiryDate ASC")
    suspend fun expiringList(shopId: String, from: Long, to: Long): List<InventoryBatch>

    @Query("SELECT * FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 AND expiryDate IS NOT NULL AND expiryDate < :before ORDER BY expiryDate ASC")
    suspend fun expiredList(shopId: String, before: Long): List<InventoryBatch>

    @Query("SELECT COUNT(*) FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 AND expiryDate IS NOT NULL AND expiryDate < :before")
    suspend fun expiredCount(shopId: String, before: Long): Int

    @Query("SELECT IFNULL(SUM(qtyRemaining), 0) FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND qtyRemaining > 0 AND expiryDate IS NOT NULL AND expiryDate < :before")
    suspend fun expiredUnits(shopId: String, before: Long): Double

    @Query("SELECT * FROM inventory_batches WHERE shopId = :shopId AND deleted = 0 AND supplierId = :supplierId ORDER BY purchaseDate DESC")
    suspend fun bySupplier(shopId: String, supplierId: String): List<InventoryBatch>

    @Query("SELECT IFNULL(SUM(qtyRemaining), 0) FROM inventory_batches WHERE productId = :productId AND deleted = 0")
    suspend fun totalRemaining(productId: String): Double

    @Upsert suspend fun upsert(batch: InventoryBatch)

    @Upsert suspend fun upsertAll(batches: List<InventoryBatch>)

    @Query("SELECT * FROM inventory_batches WHERE pending = 1")
    suspend fun dirty(): List<InventoryBatch>

    @Query("UPDATE inventory_batches SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("UPDATE inventory_batches SET qtyRemaining = qtyRemaining + :delta, updatedAt = :now, pending = 1 WHERE id = :id")
    suspend fun addRemaining(id: String, delta: Double, now: Long)

    @Query("UPDATE inventory_batches SET qtyRemaining = :qty, updatedAt = :now, pending = 1 WHERE id = :id")
    suspend fun setRemaining(id: String, qty: Double, now: Long)

    @Query("UPDATE inventory_batches SET quantityReceived = :qty, updatedAt = :now, pending = 1 WHERE id = :id")
    suspend fun setReceived(id: String, qty: Double, now: Long)
}

@Dao
interface MovementDao {
    @Query("SELECT * FROM stock_movements WHERE shopId = :shopId AND deleted = 0 ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(shopId: String, limit: Int): Flow<List<StockMovement>>

    @Query("SELECT * FROM stock_movements WHERE shopId = :shopId AND deleted = 0 ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recent(shopId: String, limit: Int): List<StockMovement>

    @Query("SELECT * FROM stock_movements WHERE productId = :productId AND deleted = 0 ORDER BY createdAt DESC")
    fun observeByProduct(productId: String): Flow<List<StockMovement>>

    @Query("SELECT * FROM stock_movements WHERE shopId = :shopId AND deleted = 0 AND createdAt BETWEEN :from AND :to ORDER BY createdAt DESC")
    suspend fun between(shopId: String, from: Long, to: Long): List<StockMovement>

    @Query("SELECT IFNULL(SUM(quantity), 0) FROM stock_movements WHERE productId = :productId AND deleted = 0")
    fun observeNetForProduct(productId: String): Flow<Double?>

    @Upsert suspend fun upsert(movement: StockMovement)

    @Upsert suspend fun upsertAll(movements: List<StockMovement>)

    @Query("SELECT * FROM stock_movements WHERE pending = 1")
    suspend fun dirty(): List<StockMovement>

    @Query("UPDATE stock_movements SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)
}

@Dao
interface ReturnDao {
    @Query("SELECT * FROM supplier_returns WHERE shopId = :shopId AND deleted = 0 ORDER BY returnDate DESC, createdAt DESC")
    fun observeAll(shopId: String): Flow<List<SupplierReturn>>

    @Query("SELECT * FROM supplier_returns WHERE shopId = :shopId AND deleted = 0 ORDER BY returnDate DESC, createdAt DESC")
    suspend fun all(shopId: String): List<SupplierReturn>

    @Query("SELECT * FROM supplier_returns WHERE shopId = :shopId AND supplierId = :supplierId AND deleted = 0 ORDER BY returnDate DESC")
    suspend fun bySupplier(shopId: String, supplierId: String): List<SupplierReturn>

    @Query("SELECT * FROM supplier_returns WHERE productId = :productId AND deleted = 0 ORDER BY returnDate DESC")
    suspend fun byProduct(productId: String): List<SupplierReturn>

    @Upsert suspend fun upsert(ret: SupplierReturn)

    @Upsert suspend fun upsertAll(returns: List<SupplierReturn>)

    @Query("SELECT * FROM supplier_returns WHERE pending = 1")
    suspend fun dirty(): List<SupplierReturn>

    @Query("UPDATE supplier_returns SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications WHERE shopId = :shopId AND deleted = 0 ORDER BY createdAt DESC LIMIT 300")
    fun observeAll(shopId: String): Flow<List<NotificationEntity>>

    @Query("SELECT COUNT(*) FROM notifications WHERE shopId = :shopId AND deleted = 0 AND isRead = 0")
    fun observeUnreadCount(shopId: String): Flow<Int>

    @Upsert suspend fun upsert(notification: NotificationEntity)

    @Upsert suspend fun upsertAll(notifications: List<NotificationEntity>)

    @Query("SELECT * FROM notifications WHERE pending = 1")
    suspend fun dirty(): List<NotificationEntity>

    @Query("UPDATE notifications SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("UPDATE notifications SET isRead = 1, updatedAt = :now, pending = 1 WHERE shopId = :shopId")
    suspend fun markAllRead(shopId: String, now: Long)

    @Query("UPDATE notifications SET isRead = 1, updatedAt = :now, pending = 1 WHERE id = :id")
    suspend fun markRead(id: String, now: Long)

    @Query("DELETE FROM notifications WHERE shopId = :shopId AND type = :type AND referenceId = :refId AND isRead = 0")
    suspend fun clearDuplicates(shopId: String, type: String, refId: String)

    @Query("DELETE FROM notifications")
    suspend fun clearAll()
}

@Dao
interface AuditDao {
    @Query("SELECT * FROM audit_logs WHERE shopId = :shopId AND deleted = 0 ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(shopId: String, limit: Int): Flow<List<AuditLog>>

    @Query("SELECT * FROM audit_logs WHERE shopId = :shopId AND deleted = 0 ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recent(shopId: String, limit: Int): List<AuditLog>

    @Upsert suspend fun upsert(log: AuditLog)

    @Upsert suspend fun upsertAll(logs: List<AuditLog>)

    @Query("SELECT * FROM audit_logs WHERE pending = 1")
    suspend fun dirty(): List<AuditLog>

    @Query("UPDATE audit_logs SET pending = 0 WHERE id = :id")
    suspend fun markSynced(id: String)
}
