package com.zyvo.stockora.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

const val ROLE_OWNER = "OWNER"
const val ROLE_MANAGER = "MANAGER"
const val ROLE_STAFF = "STAFF"

const val PERM_PRODUCTS = "manage_products"
const val PERM_STOCK = "manage_stock"
const val PERM_PURCHASES = "manage_purchases"
const val PERM_SUPPLIERS = "manage_suppliers"
const val PERM_RETURNS = "manage_returns"
const val PERM_REPORTS = "view_reports"
const val PERM_USERS = "manage_users"

val ALL_PERMISSIONS = listOf(
    PERM_PRODUCTS, PERM_STOCK, PERM_PURCHASES, PERM_SUPPLIERS,
    PERM_RETURNS, PERM_REPORTS, PERM_USERS
)

const val MOVE_PURCHASE = "PURCHASE"
const val MOVE_IN = "IN"
const val MOVE_OUT = "OUT"
const val MOVE_ADJUST = "ADJUST"
const val MOVE_DAMAGE = "DAMAGE"
const val MOVE_EXPIRED = "EXPIRED"
const val MOVE_COUNT = "COUNT"
const val MOVE_RETURN = "RETURN"

const val RET_SUPPLIER = "RETURN_TO_SUPPLIER"
const val RET_DAMAGED = "DAMAGED"
const val RET_EXPIRED = "EXPIRED"

const val NOTIF_EXPIRY = "EXPIRY"
const val NOTIF_EXPIRED = "EXPIRED"
const val NOTIF_LOW_STOCK = "LOW_STOCK"
const val NOTIF_PURCHASE = "PURCHASE"
const val NOTIF_ADJUSTMENT = "ADJUSTMENT"
const val NOTIF_SYNC = "SYNC_FAILED"
const val NOTIF_SYSTEM = "SYSTEM"

@Serializable
@Entity(tableName = "shops")
data class Shop(
    @PrimaryKey val id: String,
    val name: String,
    val ownerName: String = "",
    val address: String = "",
    val phone: String = "",
    val currency: String = "PKR",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(
    tableName = "users",
    indices = [Index("shopId"), Index("email")]
)
data class User(
    @PrimaryKey val id: String,
    val shopId: String,
    val name: String,
    val email: String,
    val passwordHash: String = "",
    val passwordSalt: String = "",
    val role: String = ROLE_STAFF,
    val permissions: String = "",
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
) {
    fun permissionSet(): Set<String> =
        permissions.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet() +
            if (role == ROLE_OWNER) ALL_PERMISSIONS.toSet() else emptySet()
}

@Serializable
@Entity(tableName = "devices", indices = [Index("shopId"), Index("userId")])
data class Device(
    @PrimaryKey val id: String,
    val shopId: String,
    val userId: String,
    val name: String,
    val platform: String = "android",
    val lastSeenAt: Long = System.currentTimeMillis(),
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(tableName = "categories", indices = [Index(value = ["shopId", "name"], unique = true)])
data class Category(
    @PrimaryKey val id: String,
    val shopId: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(tableName = "suppliers", indices = [Index("shopId")])
data class Supplier(
    @PrimaryKey val id: String,
    val shopId: String,
    val name: String,
    val company: String = "",
    val phone: String = "",
    val address: String = "",
    val email: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(
    tableName = "products",
    indices = [Index("shopId"), Index("categoryId"), Index("barcode"), Index("name")]
)
data class Product(
    @PrimaryKey val id: String,
    val shopId: String,
    val name: String,
    val imageUrl: String? = null,
    val barcode: String? = null,
    val sku: String? = null,
    val brand: String = "",
    val categoryId: String? = null,
    val mrp: Double = 0.0,
    val unit: String = "pcs",
    val stockQty: Double = 0.0,
    val minStock: Double = 0.0,
    val defaultSupplierId: String? = null,
    val description: String = "",
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(tableName = "purchase_invoices", indices = [Index("shopId"), Index("supplierId"), Index("invoiceNo")])
data class PurchaseInvoice(
    @PrimaryKey val id: String,
    val shopId: String,
    val supplierId: String? = null,
    val invoiceNo: String,
    val purchaseDate: Long,
    val notes: String = "",
    val totalAmount: Double = 0.0,
    val createdBy: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(tableName = "purchase_items", indices = [Index("shopId"), Index("invoiceId"), Index("productId")])
data class PurchaseItem(
    @PrimaryKey val id: String,
    val shopId: String,
    val invoiceId: String,
    val productId: String,
    val quantity: Double,
    val batchNo: String,
    val expiryDate: Long? = null,
    val mrp: Double = 0.0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(
    tableName = "inventory_batches",
    indices = [Index("shopId"), Index("productId"), Index("batchNo"), Index("expiryDate")]
)
data class InventoryBatch(
    @PrimaryKey val id: String,
    val shopId: String,
    val productId: String,
    val supplierId: String? = null,
    val batchNo: String,
    val purchaseDate: Long = System.currentTimeMillis(),
    val qtyReceived: Double,
    val qtyRemaining: Double,
    val expiryDate: Long? = null,
    val mrp: Double = 0.0,
    val invoiceNo: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(tableName = "stock_movements", indices = [Index("shopId"), Index("productId"), Index("batchId"), Index("createdAt")])
data class StockMovement(
    @PrimaryKey val id: String,
    val shopId: String,
    val productId: String,
    val batchId: String? = null,
    val type: String,
    val quantity: Double,
    val referenceId: String = "",
    val note: String = "",
    val userId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(tableName = "supplier_returns", indices = [Index("shopId"), Index("supplierId"), Index("productId")])
data class SupplierReturn(
    @PrimaryKey val id: String,
    val shopId: String,
    val supplierId: String? = null,
    val productId: String,
    val batchId: String,
    val quantity: Double,
    val returnDate: Long,
    val reason: String = RET_SUPPLIER,
    val note: String = "",
    val userId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(tableName = "notifications", indices = [Index("shopId"), Index("createdAt")])
data class NotificationEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val userId: String? = null,
    val type: String,
    val title: String,
    val body: String = "",
    val referenceType: String = "",
    val referenceId: String = "",
    val isRead: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
@Entity(tableName = "audit_logs", indices = [Index("shopId"), Index("createdAt")])
data class AuditLog(
    @PrimaryKey val id: String,
    val shopId: String,
    val userId: String = "",
    val action: String,
    val entity: String = "",
    val entityId: String = "",
    val details: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val pending: Boolean = true
)

@Serializable
data class BackupBundle(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val shop: Shop,
    val users: List<User>,
    val devices: List<Device>,
    val categories: List<Category>,
    val suppliers: List<Supplier>,
    val products: List<Product>,
    val invoices: List<PurchaseInvoice>,
    val items: List<PurchaseItem>,
    val batches: List<InventoryBatch>,
    val movements: List<StockMovement>,
    val returns: List<SupplierReturn>,
    val notifications: List<NotificationEntity>,
    val audit: List<AuditLog>
)
