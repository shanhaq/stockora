package com.zyvo.stockora.ui

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zyvo.stockora.data.*
import com.zyvo.stockora.sync.SyncEngine
import com.zyvo.stockora.sync.SyncReport
import com.zyvo.stockora.util.ExportUtil
import com.zyvo.stockora.util.Notifier
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

data class SyncUiState(val syncing: Boolean = false, val lastSync: Long = 0L, val error: String = "")

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val db = StockoraDb.get(app)
    val repo = StockoraRepo(db)
    val prefs = Prefs(app)
    private val sync = SyncEngine(app, db, repo, prefs)
    private val notifier = Notifier(app)
    private var autoJob: Job? = null

    val prefsState: StateFlow<AppPrefs> = prefs.data.stateIn(
        viewModelScope, SharingStarted.Eagerly, AppPrefs()
    )

    val shop: StateFlow<Shop?> = prefsState
        .map { it.shopId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id.isBlank()) flowOf(null) else db.shopDao().observe(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val currentUser: StateFlow<User?> = prefsState
        .map { it.userId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id.isBlank()) flowOf(null) else db.userDao().observeById(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun <T> shopFlow(fallback: T, block: (String) -> Flow<T>): Flow<T> = prefsState
        .map { it.shopId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id.isBlank()) flowOf(fallback) else block(id) }

    val products: StateFlow<List<Product>> = shopFlow(emptyList<List<Product>>()) { db.productDao().observeAll(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val lowStock: StateFlow<List<Product>> = shopFlow(emptyList<List<Product>>()) { db.productDao().observeLowStock(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val suppliers: StateFlow<List<Supplier>> = shopFlow(emptyList<List<Supplier>>()) { db.supplierDao().observeAll(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val categories: StateFlow<List<Category>> = shopFlow(emptyList<List<Category>>()) { db.categoryDao().observeAll(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val invoices: StateFlow<List<PurchaseInvoice>> = shopFlow(emptyList<List<PurchaseInvoice>>()) { db.purchaseDao().observeInvoices(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val returns: StateFlow<List<SupplierReturn>> = shopFlow(emptyList<List<SupplierReturn>>()) { db.returnDao().observeAll(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val notifications: StateFlow<List<NotificationEntity>> = shopFlow(emptyList<List<NotificationEntity>>()) { db.notificationDao().observeAll(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val unreadCount: StateFlow<Int> = shopFlow(0) { db.notificationDao().observeUnreadCount(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val movements: StateFlow<List<StockMovement>> = shopFlow(emptyList<List<StockMovement>>()) { db.movementDao().observeRecent(it, 60) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val batches: StateFlow<List<InventoryBatch>> = shopFlow(emptyList<List<InventoryBatch>>()) { db.batchDao().observeActive(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val users: StateFlow<List<User>> = shopFlow(emptyList<List<User>>()) { db.userDao().observeAll(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val devices: StateFlow<List<Device>> = shopFlow(emptyList<List<Device>>()) { db.deviceDao().observeAll(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _syncUi = MutableStateFlow(SyncUiState())
    val syncUi: StateFlow<SyncUiState> = _syncUi.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.data.first()
            _ready.value = true
        }
        viewModelScope.launch {
            prefsState.map { it.isLoggedIn }.distinctUntilChanged().collect { loggedIn ->
                if (loggedIn) {
                    val p = prefs.data.first()
                    val user = db.userDao().byId(p.userId)
                    if (user != null) registerDevice(user)
                    startAutoSync()
                } else {
                    autoJob?.cancel()
                }
            }
        }
    }

    // ------------------------------------------------------------------ auth
    suspend fun setupShop(
        shopName: String,
        ownerName: String,
        email: String,
        password: String,
        currency: String
    ): Result<Unit> = runCatching {
        val cloudId = runCatching { sync.signUpOwner(email, password).getOrNull() }.getOrNull()
        val user = repo.createShop(shopName, ownerName, email, password, currency, cloudId).getOrThrow()
        prefs.saveSession(user)
        registerDevice(user)
        repo.refreshAlertNotifications(user.shopId, prefsState.value.alertDays)
        Unit
    }

    suspend fun login(email: String, password: String): Result<Unit> = runCatching {
        val p = prefs.data.first()
        var cloudError: String? = null
        if (p.supabaseConfigured) {
            val cloud = sync.signInAndBootstrap(email, password)
            val cloudUser = cloud.getOrNull()
            if (cloudUser != null) {
                prefs.saveSession(cloudUser)
                registerDevice(cloudUser)
                repo.refreshAlertNotifications(cloudUser.shopId, p.alertDays)
                return@runCatching
            }
            cloudError = cloud.exceptionOrNull()?.message
        }
        val user = repo.login(email, password).getOrElse {
            error(cloudError?.let { msg -> "$msg · ${it.message}" } ?: it.message ?: "Login failed")
        }
        prefs.saveSession(user)
        registerDevice(user)
        repo.refreshAlertNotifications(user.shopId, prefsState.value.alertDays)
        Unit
    }

    suspend fun cloudLogin(email: String, password: String): Result<Unit> = runCatching {
        val user = sync.signInAndBootstrap(email, password).getOrThrow()
        prefs.saveSession(user)
        registerDevice(user)
        repo.refreshAlertNotifications(user.shopId, prefsState.value.alertDays)
        Unit
    }

    suspend fun logout() {
        val p = prefs.data.first()
        runCatching {
            if (p.supabaseConfigured && p.accessToken.isNotBlank()) {
                com.zyvo.stockora.sync.SupaApi().signOut(p.supabaseUrl, p.anonKey, p.accessToken)
            }
        }
        prefs.clearSession()
    }

    private suspend fun registerDevice(user: User) {
        val deviceId = prefs.deviceId()
        repo.registerDevice(
            user.shopId, user.id, deviceId,
            "${Build.MANUFACTURER ?: ""} ${Build.MODEL ?: "Android"}".trim()
        )
    }

    // --------------------------------------------------------------- settings
    suspend fun saveShop(name: String, address: String, phone: String, currency: String, ownerName: String): Result<Unit> {
        val s = shop.value ?: return Result.failure(IllegalStateException("Shop not loaded"))
        return repo.updateShop(
            s.copy(name = name.trim(), address = address.trim(), phone = phone.trim(), currency = currency.trim().ifBlank { "PKR" }, ownerName = ownerName.trim())
        )
    }

    suspend fun saveSupabase(url: String, key: String): Result<Unit> = runCatching {
        require(url.trim().startsWith("http")) { "Project URL must start with https://" }
        require(key.trim().length > 20) { "Anon key looks too short" }
        prefs.saveSupabase(url, key)
    }

    suspend fun setTheme(mode: String) = prefs.saveTheme(mode)

    suspend fun setAlertDays(days: Int) = prefs.saveAlertDays(days)

    suspend fun syncNow(quiet: Boolean = false): Result<SyncReport> = runCatching {
        val p = prefs.data.first()
        require(p.isLoggedIn) { "Sign in first" }
        require(p.supabaseConfigured) { "Add your Supabase URL and anon key in Settings" }
        _syncUi.value = _syncUi.value.copy(syncing = true, error = "")
        try {
            val report = sync.syncNow(
                p.shopId, p.userId, prefs.deviceId(),
                "${Build.MANUFACTURER ?: ""} ${Build.MODEL ?: "Android"}".trim()
            ).getOrThrow()
            if (report.revoked) {
                prefs.clearSession()
                error("This device was signed out by the owner")
            }
            _syncUi.value = SyncUiState(false, System.currentTimeMillis(), "")
            report
        } catch (e: Exception) {
            _syncUi.value = _syncUi.value.copy(syncing = false, error = e.message ?: "Sync failed")
            val msg = e.message ?: "Sync failed"
            if (!quiet) {
                runCatching {
                    repo.addNotification(
                        p.shopId,
                        AppNotificationDraft(NOTIF_SYNC, "Sync failed", msg, "sync", "")
                    )
                }
            }
            notifier.postSyncFailed(msg)
            throw e
        }
    }

    private fun startAutoSync() {
        if (autoJob?.isActive == true) return
        autoJob = viewModelScope.launch {
            while (true) {
                delay(45_000)
                val p = prefs.data.first()
                if (!p.isLoggedIn || !p.supabaseConfigured) continue
                runCatching { syncNow(quiet = true) }
            }
        }
    }

    // --------------------------------------------------------------- products
    suspend fun saveProduct(product: Product): Result<Product> = repo.saveProduct(product)
    suspend fun deleteProduct(product: Product): Result<Unit> =
        repo.deleteProduct(product, prefsState.value.userId)

    suspend fun saveSupplier(supplier: Supplier): Result<Unit> = repo.saveSupplier(supplier)
    suspend fun deleteSupplier(supplier: Supplier): Result<Unit> =
        repo.deleteSupplier(supplier, prefsState.value.userId)

    suspend fun saveCategory(name: String, existing: Category?) = repo.saveCategory(
        prefsState.value.shopId, name, existing
    )

    suspend fun deleteCategory(category: Category): Result<Unit> =
        repo.deleteCategory(prefsState.value.shopId, category, prefsState.value.userId)

    // -------------------------------------------------------------- purchases
    suspend fun savePurchase(
        supplierId: String?,
        invoiceNo: String,
        purchaseDate: Long,
        notes: String,
        lines: List<PurchaseLine>
    ): Result<PurchaseInvoice> = repo.savePurchase(
        prefsState.value.shopId, prefsState.value.userId,
        supplierId, invoiceNo, purchaseDate, notes, lines
    )

    // ------------------------------------------------------------------ stock
    suspend fun stockIn(
        productId: String, quantity: Double, batchNo: String, expiryDate: Long?,
        supplierId: String?, mrp: Double, note: String
    ): Result<Unit> = repo.stockIn(
        prefsState.value.shopId, prefsState.value.userId,
        productId, quantity, batchNo, expiryDate, supplierId, mrp, note
    )

    suspend fun stockOut(
        productId: String, quantity: Double, type: String, batchId: String?, note: String
    ): Result<Double> = repo.stockOut(
        prefsState.value.shopId, prefsState.value.userId,
        productId, quantity, type, batchId, note
    )

    suspend fun setBatchQuantity(batchId: String, qty: Double, countMode: Boolean, note: String): Result<Unit> =
        repo.setBatchQuantity(prefsState.value.shopId, prefsState.value.userId, batchId, qty, countMode, note)

    suspend fun saveReturn(
        supplierId: String?, productId: String, batchId: String,
        quantity: Double, reason: String, note: String
    ): Result<Unit> = repo.saveReturn(
        prefsState.value.shopId, prefsState.value.userId,
        supplierId, productId, batchId, quantity, reason, note
    )

    suspend fun refreshAlerts() {
        val p = prefs.data.first()
        if (!p.isLoggedIn) return
        repo.refreshAlertNotifications(p.shopId, p.alertDays)
        notifier.post(
            9100, "STOCKORA alerts refreshed",
            "${
                runCatching { repo.pendingAlertCount(p.shopId, p.alertDays) }.getOrDefault(0)
            } items need attention"
        )
    }

    suspend fun markAllRead() = repo.markNotificationsRead(prefsState.value.shopId)
    suspend fun markRead(id: String) = repo.markNotificationRead(id)

    // ----------------------------------------------------------------- users
    suspend fun addMember(name: String, email: String, password: String, role: String, permissions: Set<String>): Result<User> {
        val p = prefs.data.first()
        val actor = db.userDao().byId(p.userId) ?: error("Session not loaded")
        return sync.createMember(p.shopId, actor, name, email, password, role, permissions)
    }

    suspend fun setUserActive(user: User, active: Boolean): Result<Unit> = runCatching {
        db.userDao().setActive(user.id, active, System.currentTimeMillis())
        repo.audit(prefsState.value.shopId, prefsState.value.userId,
            if (active) "USER_ENABLED" else "USER_DISABLED", "user", user.id, user.email)
    }

    suspend fun removeDevice(deviceId: String): Result<Unit> = runCatching {
        repo.deactivateDevice(deviceId)
        repo.audit(prefsState.value.shopId, prefsState.value.userId, "DEVICE_SIGNED_OUT", "device", deviceId, "")
    }

    // ---------------------------------------------------------------- backup
    suspend fun exportBackup(uri: Uri): Result<Int> = runCatching {
        val p = prefs.data.first()
        val bundle = repo.exportBundle(p.shopId)
        ExportUtil.writeText(
            getApplication(),
            uri,
            repo.encodeBackup(bundle)
        ).getOrThrow()
        bundle.products.size + bundle.batches.size + bundle.invoices.size
    }

    suspend fun importBackup(uri: Uri): Result<Unit> = runCatching {
        val text = getApplication<Application>().contentResolver.openInputStream(uri)
            ?.bufferedReader()?.use { it.readText() } ?: error("Could not read the file")
        val bundle = runCatching { repo.decodeBackup(text) }
            .getOrElse { error("This is not a valid STOCKORA backup") }
        val owner = repo.restoreBundle(bundle).getOrThrow()
        prefs.saveSession(owner)
        registerDevice(owner)
        repo.refreshAlertNotifications(owner.shopId, prefsState.value.alertDays)
        Unit
    }

    fun newId(): String = UUID.randomUUID().toString()
}
