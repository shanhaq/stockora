package com.zyvo.stockora.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Shop::class, User::class, Device::class, Category::class, Supplier::class,
        Product::class, PurchaseInvoice::class, PurchaseItem::class,
        InventoryBatch::class, StockMovement::class, SupplierReturn::class,
        NotificationEntity::class, AuditLog::class
    ],
    version = 1,
    exportSchema = true
)
abstract class StockoraDb : RoomDatabase() {
    abstract fun shopDao(): ShopDao
    abstract fun userDao(): UserDao
    abstract fun deviceDao(): DeviceDao
    abstract fun categoryDao(): CategoryDao
    abstract fun supplierDao(): SupplierDao
    abstract fun productDao(): ProductDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun batchDao(): BatchDao
    abstract fun movementDao(): MovementDao
    abstract fun returnDao(): ReturnDao
    abstract fun notificationDao(): NotificationDao
    abstract fun auditDao(): AuditDao

    companion object {
        @Volatile private var INSTANCE: StockoraDb? = null

        fun get(context: Context): StockoraDb = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                StockoraDb::class.java,
                "stockora.db"
            ).build().also { INSTANCE = it }
        }
    }
}
