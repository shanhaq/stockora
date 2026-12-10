package com.zyvo.stockora.sync

import android.content.Context
import com.zyvo.stockora.data.*
import com.zyvo.stockora.util.Passwords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

data class SyncReport(
    val pushed: Int,
    val pulled: Int,
    val revoked: Boolean = false,
    val error: String? = null
)

class SyncEngine(
    private val context: Context,
    private val db: StockoraDb,
    private val repo: StockoraRepo,
    private val prefs: Prefs,
    private val api: SupaApi = SupaApi()
) {
    private val json = Json { ignoreUnknownKeys = true }

    data class Cfg(val url: String, val key: String, val token: String, val refresh: String, val expiresAt: Long)

    private suspend fun cfg(): Cfg {
        val p = prefs.data.first()
        require(p.supabaseConfigured) { "Supabase is not configured (Settings → Supabase)" }
        return Cfg(p.supabaseUrl, p.anonKey, p.accessToken, p.refreshToken, p.tokenExpiresAt)
    }

    private suspend fun validSession(): Pair<Cfg, String> {
        var c = cfg()
        if (c.token.isBlank()) error("Not signed in to Supabase — go to Settings and sign in")
        if (System.currentTimeMillis() > c.expiresAt - 60_000 && c.refresh.isNotBlank()) {
            val session = api.refresh(c.url, c.key, c.refresh).getOrElse {
                error("Session expired — sign in again (${it.message})")
            }
            prefs.saveTokens(session.accessToken, session.refreshToken, session.expiresAt)
            c = c.copy(token = session.accessToken, refresh = session.refreshToken, expiresAt = session.expiresAt)
        }
        return c to c.token
    }

    // ------------------------------------------------------------- auth flows
    suspend fun signUpOwner(email: String, password: String): Result<String?> = runCatching {
        val p = prefs.data.first()
        if (!p.supabaseConfigured) return@runCatching null
        val res = api.signUp(p.supabaseUrl, p.anonKey, email, password).getOrThrow()
        res.session?.let {
            prefs.saveTokens(it.accessToken, it.refreshToken, it.expiresAt)
        }
        res.userId
    }

    suspend fun signInAndBootstrap(email: String, password: String): Result<User> = runCatching {
        val p = prefs.data.first()
        require(p.supabaseConfigured) { "Supabase is not configured on this device" }
        val session = api.signIn(p.supabaseUrl, p.anonKey, email, password).getOrThrow()
        prefs.saveTokens(session.accessToken, session.refreshToken, session.expiresAt)
        val profileRows = api.restSelect(
            p.supabaseUrl, p.anonKey, session.accessToken, "profiles",
            "select=*&id=eq.${session.userId}"
        ).getOrThrow()
        val profileRow = profileRows.firstOrNull() as? JsonObject
            ?: error("This account has no shop profile yet — sync from the owner device first")
        val profile = userFrom(profileRow)
        pullAll(profile.shopId, 0L, session.accessToken)
        val user = db.userDao().byId(profile.id) ?: profile
        prefs.saveSession(user)
        prefs.saveLastPull(System.currentTimeMillis())
        user
    }

    suspend fun createMember(
        shopId: String,
        actor: User,
        name: String,
        email: String,
        password: String,
        role: String,
        permissions: Set<String>
    ): Result<User> = runCatching {
        val cleanEmail = email.trim().lowercase()
        require(name.trim().length >= 2) { "Name is too short" }
        require(cleanEmail.contains("@")) { "Enter a valid email" }
        require(password.length >= 8) { "Password must be at least 8 characters" }
        require(db.userDao().byEmail(cleanEmail) == null) { "This email is already registered" }
        require(actor.role == ROLE_OWNER) { "Only the owner can add users" }

        val p = prefs.data.first()
        var cloudId: String? = null
        if (p.supabaseConfigured) {
            val sessionBefore = p.accessToken to p.refreshToken
            runCatching {
                val signUp = api.signUp(p.supabaseUrl, p.anonKey, cleanEmail, password).getOrThrow()
                cloudId = signUp.userId
                // keep the owner session exactly as it was
                if (sessionBefore.first.isNotBlank()) {
                    prefs.saveTokens(sessionBefore.first, sessionBefore.second, p.tokenExpiresAt)
                }
                if (cloudId != null) {
                    api.restUpsert(
                        p.supabaseUrl, p.anonKey, sessionBefore.first, "profiles",
                        listOf(
                            userJson(
                                User(
                                    id = cloudId!!, shopId = shopId, name = name.trim(),
                                    email = cleanEmail, role = role,
                                    permissions = permissions.joinToString(",")
                                )
                            )
                        )
                    ).getOrThrow()
                }
            }
        }
        val now = System.currentTimeMillis()
        val salt = Passwords.newSalt()
        val user = User(
            id = cloudId ?: UUID.randomUUID().toString(),
            shopId = shopId,
            name = name.trim(),
            email = cleanEmail,
            passwordHash = Passwords.hash(password, salt),
            passwordSalt = salt,
            role = role,
            permissions = permissions.joinToString(","),
            createdAt = now,
            updatedAt = now
        )
        db.userDao().upsert(user)
        repo.audit(shopId, actor.id, "USER_CREATED", "user", user.id, "${user.name} · $role")
        user
    }

    // ------------------------------------------------------------------- sync
    suspend fun syncNow(shopId: String, userId: String, deviceId: String, deviceName: String): Result<SyncReport> {
        val started = System.currentTimeMillis()
        return runCatching {
            val p = prefs.data.first()
            if (!p.supabaseConfigured) error("Supabase is not configured")
            if (p.accessToken.isBlank()) error("Not signed in to Supabase")
            val (c, token) = validSession()
            var pushed = 0

            pushed += pushShops(c, token)
            pushed += pushUsers(c, token, shopId)
            pushed += pushDevices(c, token, shopId)
            pushed += pushCategories(c, token)
            pushed += pushSuppliers(c, token)
            pushed += pushProducts(c, token)
            pushed += pushInvoices(c, token)
            pushed += pushItems(c, token)
            pushed += pushBatches(c, token)
            pushed += pushMovements(c, token)
            pushed += pushReturns(c, token)
            pushed += pushNotifications(c, token)
            pushed += pushAudit(c, token)

            val pulled = pullAll(shopId, p.lastPullAt, token)
            prefs.saveLastPull(started)

            // device heartbeat + remote logout check
            db.deviceDao().byId(deviceId)?.let { d ->
                db.deviceDao().touch(d.id, System.currentTimeMillis())
            }
            prefs.saveSyncResult(started, "")
            val device = db.deviceDao().byId(deviceId)
            SyncReport(pushed, pulled, revoked = device != null && (!device.isActive || device.deleted))
        }.onFailure { e ->
            prefs.saveSyncResult(started, e.message ?: "Sync failed")
            repo.audit(shopId, userId, "SYNC_FAILED", "sync", "", e.message ?: "")
        }
    }

    // --------------------------------------------------------------- pushing
    private suspend fun pushAll(c: Cfg, token: String, table: String, rows: List<JsonObject>, onOk: suspend (String) -> Unit) {
        if (rows.isEmpty()) return
        api.restUpsert(c.url, c.key, token, table, rows).getOrThrow()
        rows.forEach { onOk(it.str("id") ?: "") }
    }

    private suspend fun pushShops(c: Cfg, token: String): Int {
        val rows = db.shopDao().dirty()
        pushAll(c, token, "shops", rows.map { shopJson(it) }) { db.shopDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushUsers(c: Cfg, token: String, shopId: String): Int {
        val rows = db.userDao().dirty().filter { it.shopId == shopId }
        pushAll(c, token, "profiles", rows.map { userJson(it) }) { db.userDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushDevices(c: Cfg, token: String, shopId: String): Int {
        val rows = db.deviceDao().dirty().filter { it.shopId == shopId }
        pushAll(c, token, "devices", rows.map { deviceJson(it) }) { db.deviceDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushCategories(c: Cfg, token: String): Int {
        val rows = db.categoryDao().dirty()
        pushAll(c, token, "categories", rows.map { categoryJson(it) }) { db.categoryDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushSuppliers(c: Cfg, token: String): Int {
        val rows = db.supplierDao().dirty()
        pushAll(c, token, "suppliers", rows.map { supplierJson(it) }) { db.supplierDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushProducts(c: Cfg, token: String): Int {
        val rows = db.productDao().dirty(db.shopDao().first()?.id ?: "")
        pushAll(c, token, "products", rows.map { productJson(it) }) { db.productDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushInvoices(c: Cfg, token: String): Int {
        val rows = db.purchaseDao().dirtyInvoices()
        pushAll(c, token, "purchase_invoices", rows.map { invoiceJson(it) }) { db.purchaseDao().markInvoiceSynced(it) }
        return rows.size
    }

    private suspend fun pushItems(c: Cfg, token: String): Int {
        val rows = db.purchaseDao().dirtyItems()
        pushAll(c, token, "purchase_items", rows.map { itemJson(it) }) { db.purchaseDao().markItemSynced(it) }
        return rows.size
    }

    private suspend fun pushBatches(c: Cfg, token: String): Int {
        val rows = db.batchDao().dirty()
        pushAll(c, token, "inventory_batches", rows.map { batchJson(it) }) { db.batchDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushMovements(c: Cfg, token: String): Int {
        val rows = db.movementDao().dirty()
        pushAll(c, token, "stock_movements", rows.map { movementJson(it) }) { db.movementDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushReturns(c: Cfg, token: String): Int {
        val rows = db.returnDao().dirty()
        pushAll(c, token, "supplier_returns", rows.map { returnJson(it) }) { db.returnDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushNotifications(c: Cfg, token: String): Int {
        val rows = db.notificationDao().dirty()
        pushAll(c, token, "notifications", rows.map { notificationJson(it) }) { db.notificationDao().markSynced(it) }
        return rows.size
    }

    private suspend fun pushAudit(c: Cfg, token: String): Int {
        val rows = db.auditDao().dirty()
        pushAll(c, token, "audit_logs", rows.map { auditJson(it) }) { db.auditDao().markSynced(it) }
        return rows.size
    }

    // --------------------------------------------------------------- pulling
    private suspend fun pullAll(shopId: String, since: Long, token: String): Int {
        val p = prefs.data.first()
        var count = 0
        suspend fun rows(table: String, query: String): JsonArray =
            api.restSelect(p.supabaseUrl, p.anonKey, token, table, query).getOrThrow()

        rows("shops", "select=*&id=eq.$shopId").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = shopFrom(o)
            val local = db.shopDao().byId(remote.id)
            if (local == null || remote.updatedAt >= local.updatedAt) {
                db.shopDao().upsert(remote.copy(pending = false)); count++
            }
        }
        rows("profiles", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = userFrom(o)
            val local = db.userDao().byId(remote.id)
            val merged = if (local?.pending == true && local.updatedAt > remote.updatedAt) local else remote.copy(pending = false)
            db.userDao().upsert(merged); count++
        }
        rows("devices", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = deviceFrom(o)
            val local = db.deviceDao().byId(remote.id)
            if (local == null || remote.updatedAt >= local.updatedAt) {
                db.deviceDao().upsert(remote.copy(pending = false)); count++
            }
        }
        rows("categories", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = categoryFrom(o)
            val local = db.categoryDao().byId(remote.id)
            if (local == null || remote.updatedAt >= local.updatedAt) {
                db.categoryDao().upsert(remote.copy(pending = false)); count++
            }
        }
        rows("suppliers", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = supplierFrom(o)
            val local = db.supplierDao().byId(remote.id)
            if (local == null || remote.updatedAt >= local.updatedAt) {
                db.supplierDao().upsert(remote.copy(pending = false)); count++
            }
        }
        rows("products", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = productFrom(o)
            val local = db.productDao().byId(remote.id)
            if (local == null || remote.updatedAt >= local.updatedAt) {
                val keepImage = if (!remote.imageUrl.isNullOrBlank()) remote.imageUrl
                else local?.imageUrl
                db.productDao().upsert(remote.copy(imageUrl = keepImage, pending = false)); count++
            }
        }
        rows("purchase_invoices", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = invoiceFrom(o)
            val local = db.purchaseDao().invoice(remote.id)
            if (local == null || remote.updatedAt >= local.updatedAt) {
                db.purchaseDao().upsertInvoice(remote.copy(pending = false)); count++
            }
        }
        rows("purchase_items", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = itemFrom(o)
            db.purchaseDao().upsertItems(listOf(remote.copy(pending = false))); count++
        }
        rows("inventory_batches", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = batchFrom(o)
            val local = db.batchDao().byId(remote.id)
            if (local == null || remote.updatedAt >= local.updatedAt) {
                db.batchDao().upsert(remote.copy(pending = false)); count++
            }
        }
        rows("stock_movements", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            db.movementDao().upsert(movementFrom(o).copy(pending = false)); count++
        }
        rows("supplier_returns", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            db.returnDao().upsert(returnFrom(o).copy(pending = false)); count++
        }
        rows("notifications", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val remote = notificationFrom(o)
            val local = db.notificationDao().let { _ -> null } // notifications merge by id via upsert
            db.notificationDao().upsert(remote.copy(pending = false)); count++
        }
        rows("audit_logs", "select=*&shop_id=eq.$shopId&updated_at=gte.$since").forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            db.auditDao().upsert(auditFrom(o).copy(pending = false)); count++
        }
        return count
    }

    // --------------------------------------------------------------- mapping
    private fun JsonObject.str(key: String): String? = runCatching {
        val el = this[key] ?: return null
        if (el is JsonNull) null else el.jsonPrimitive.content
    }.getOrNull()

    private fun JsonObject.num(key: String): Double = runCatching { this[key]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0 }.getOrDefault(0.0)
    private fun JsonObject.lng(key: String): Long = runCatching { this[key]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L }.getOrDefault(0L)
    private fun JsonObject.lngOrNull(key: String): Long? = runCatching {
        val el = this[key] ?: return null
        if (el is JsonNull) null else el.jsonPrimitive.content.toLongOrNull()
    }.getOrNull()
    private fun JsonObject.bool(key: String, def: Boolean = false): Boolean = runCatching {
        this[key]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: def
    }.getOrDefault(def)

    private fun now() = System.currentTimeMillis()

    private fun shopJson(s: Shop) = buildJsonObject {
        put("id", JsonPrimitive(s.id)); put("name", JsonPrimitive(s.name))
        put("owner_name", JsonPrimitive(s.ownerName)); put("address", JsonPrimitive(s.address))
        put("phone", JsonPrimitive(s.phone)); put("currency", JsonPrimitive(s.currency))
        put("created_at", JsonPrimitive(s.createdAt)); put("updated_at", JsonPrimitive(s.updatedAt))
        put("deleted", JsonPrimitive(s.deleted))
    }

    private fun shopFrom(o: JsonObject) = Shop(
        id = o.str("id") ?: "", name = o.str("name") ?: "",
        ownerName = o.str("owner_name") ?: "", address = o.str("address") ?: "",
        phone = o.str("phone") ?: "", currency = o.str("currency") ?: "PKR",
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"),
        deleted = o.bool("deleted")
    )

    private fun userJson(u: User) = buildJsonObject {
        put("id", JsonPrimitive(u.id)); put("shop_id", JsonPrimitive(u.shopId))
        put("full_name", JsonPrimitive(u.name)); put("email", JsonPrimitive(u.email))
        put("role", JsonPrimitive(u.role))
        put("permissions", buildJsonArray {
            u.permissions.split(',').filter { it.isNotBlank() }.forEach { add(JsonPrimitive(it.trim())) }
        })
        put("active", JsonPrimitive(u.active))
        put("created_at", JsonPrimitive(u.createdAt)); put("updated_at", JsonPrimitive(u.updatedAt))
        put("deleted", JsonPrimitive(u.deleted))
    }

    private fun userFrom(o: JsonObject): User {
        val perms = (o["permissions"] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
            ?.joinToString(",") ?: ""
        return User(
            id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "",
            name = o.str("full_name") ?: "", email = o.str("email") ?: "",
            role = o.str("role") ?: ROLE_STAFF, permissions = perms,
            active = o.bool("active", true),
            createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"),
            deleted = o.bool("deleted")
        )
    }

    private fun deviceJson(d: Device) = buildJsonObject {
        put("id", JsonPrimitive(d.id)); put("shop_id", JsonPrimitive(d.shopId))
        put("user_id", JsonPrimitive(d.userId)); put("device_name", JsonPrimitive(d.name))
        put("platform", JsonPrimitive(d.platform)); put("last_seen_at", JsonPrimitive(d.lastSeenAt))
        put("is_active", JsonPrimitive(d.isActive))
        put("created_at", JsonPrimitive(d.createdAt)); put("updated_at", JsonPrimitive(d.updatedAt))
        put("deleted", JsonPrimitive(d.deleted))
    }

    private fun deviceFrom(o: JsonObject) = Device(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", userId = o.str("user_id") ?: "",
        name = o.str("device_name") ?: "", platform = o.str("platform") ?: "android",
        lastSeenAt = o.lng("last_seen_at"), isActive = o.bool("is_active", true),
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun categoryJson(c: Category) = buildJsonObject {
        put("id", JsonPrimitive(c.id)); put("shop_id", JsonPrimitive(c.shopId))
        put("name", JsonPrimitive(c.name))
        put("created_at", JsonPrimitive(c.createdAt)); put("updated_at", JsonPrimitive(c.updatedAt))
        put("deleted", JsonPrimitive(c.deleted))
    }

    private fun categoryFrom(o: JsonObject) = Category(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", name = o.str("name") ?: "",
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun supplierJson(s: Supplier) = buildJsonObject {
        put("id", JsonPrimitive(s.id)); put("shop_id", JsonPrimitive(s.shopId))
        put("name", JsonPrimitive(s.name)); put("company", JsonPrimitive(s.company))
        put("phone", JsonPrimitive(s.phone)); put("address", JsonPrimitive(s.address))
        put("email", JsonPrimitive(s.email)); put("notes", JsonPrimitive(s.notes))
        put("created_at", JsonPrimitive(s.createdAt)); put("updated_at", JsonPrimitive(s.updatedAt))
        put("deleted", JsonPrimitive(s.deleted))
    }

    private fun supplierFrom(o: JsonObject) = Supplier(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", name = o.str("name") ?: "",
        company = o.str("company") ?: "", phone = o.str("phone") ?: "",
        address = o.str("address") ?: "", email = o.str("email") ?: "", notes = o.str("notes") ?: "",
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun productJson(p: Product) = buildJsonObject {
        put("id", JsonPrimitive(p.id)); put("shop_id", JsonPrimitive(p.shopId))
        put("name", JsonPrimitive(p.name))
        p.imageUrl?.let { put("image_url", JsonPrimitive(it)) } ?: put("image_url", JsonNull)
        p.barcode?.let { put("barcode", JsonPrimitive(it)) } ?: put("barcode", JsonNull)
        p.sku?.let { put("sku", JsonPrimitive(it)) } ?: put("sku", JsonNull)
        put("brand", JsonPrimitive(p.brand))
        p.categoryId?.let { put("category_id", JsonPrimitive(it)) } ?: put("category_id", JsonNull)
        put("mrp", JsonPrimitive(p.mrp)); put("unit", JsonPrimitive(p.unit))
        put("stock_qty", JsonPrimitive(p.stockQty)); put("min_stock", JsonPrimitive(p.minStock))
        p.defaultSupplierId?.let { put("default_supplier_id", JsonPrimitive(it)) }
            ?: put("default_supplier_id", JsonNull)
        put("description", JsonPrimitive(p.description)); put("active", JsonPrimitive(p.active))
        put("created_at", JsonPrimitive(p.createdAt)); put("updated_at", JsonPrimitive(p.updatedAt))
        put("deleted", JsonPrimitive(p.deleted))
    }

    private fun productFrom(o: JsonObject) = Product(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", name = o.str("name") ?: "",
        imageUrl = o.str("image_url"), barcode = o.str("barcode"), sku = o.str("sku"),
        brand = o.str("brand") ?: "", categoryId = o.str("category_id"),
        mrp = o.num("mrp"), unit = o.str("unit") ?: "pcs",
        stockQty = o.num("stock_qty"), minStock = o.num("min_stock"),
        defaultSupplierId = o.str("default_supplier_id"), description = o.str("description") ?: "",
        active = o.bool("active", true),
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun invoiceJson(i: PurchaseInvoice) = buildJsonObject {
        put("id", JsonPrimitive(i.id)); put("shop_id", JsonPrimitive(i.shopId))
        i.supplierId?.let { put("supplier_id", JsonPrimitive(it)) } ?: put("supplier_id", JsonNull)
        put("invoice_no", JsonPrimitive(i.invoiceNo)); put("purchase_date", JsonPrimitive(i.purchaseDate))
        put("notes", JsonPrimitive(i.notes)); put("total_amount", JsonPrimitive(i.totalAmount))
        put("created_by", JsonPrimitive(i.createdBy))
        put("created_at", JsonPrimitive(i.createdAt)); put("updated_at", JsonPrimitive(i.updatedAt))
        put("deleted", JsonPrimitive(i.deleted))
    }

    private fun invoiceFrom(o: JsonObject) = PurchaseInvoice(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", supplierId = o.str("supplier_id"),
        invoiceNo = o.str("invoice_no") ?: "", purchaseDate = o.lng("purchase_date"),
        notes = o.str("notes") ?: "", totalAmount = o.num("total_amount"),
        createdBy = o.str("created_by") ?: "",
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun itemJson(i: PurchaseItem) = buildJsonObject {
        put("id", JsonPrimitive(i.id)); put("shop_id", JsonPrimitive(i.shopId))
        put("invoice_id", JsonPrimitive(i.invoiceId)); put("product_id", JsonPrimitive(i.productId))
        put("quantity", JsonPrimitive(i.quantity)); put("batch_no", JsonPrimitive(i.batchNo))
        i.expiryDate?.let { put("expiry_date", JsonPrimitive(it)) } ?: put("expiry_date", JsonNull)
        put("mrp", JsonPrimitive(i.mrp)); put("notes", JsonPrimitive(i.notes))
        put("created_at", JsonPrimitive(i.createdAt)); put("updated_at", JsonPrimitive(i.updatedAt))
        put("deleted", JsonPrimitive(i.deleted))
    }

    private fun itemFrom(o: JsonObject) = PurchaseItem(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "",
        invoiceId = o.str("invoice_id") ?: "", productId = o.str("product_id") ?: "",
        quantity = o.num("quantity"), batchNo = o.str("batch_no") ?: "",
        expiryDate = o.lngOrNull("expiry_date"), mrp = o.num("mrp"),
        notes = o.str("notes") ?: "",
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun batchJson(b: InventoryBatch) = buildJsonObject {
        put("id", JsonPrimitive(b.id)); put("shop_id", JsonPrimitive(b.shopId))
        put("product_id", JsonPrimitive(b.productId))
        b.supplierId?.let { put("supplier_id", JsonPrimitive(it)) } ?: put("supplier_id", JsonNull)
        put("batch_no", JsonPrimitive(b.batchNo)); put("purchase_date", JsonPrimitive(b.purchaseDate))
        put("quantity_received", JsonPrimitive(b.qtyReceived))
        put("quantity_remaining", JsonPrimitive(b.qtyRemaining))
        b.expiryDate?.let { put("expiry_date", JsonPrimitive(it)) } ?: put("expiry_date", JsonNull)
        put("mrp", JsonPrimitive(b.mrp)); put("invoice_no", JsonPrimitive(b.invoiceNo))
        put("notes", JsonPrimitive(b.notes))
        put("created_at", JsonPrimitive(b.createdAt)); put("updated_at", JsonPrimitive(b.updatedAt))
        put("deleted", JsonPrimitive(b.deleted))
    }

    private fun batchFrom(o: JsonObject) = InventoryBatch(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", productId = o.str("product_id") ?: "",
        supplierId = o.str("supplier_id"), batchNo = o.str("batch_no") ?: "",
        purchaseDate = o.lng("purchase_date"), qtyReceived = o.num("quantity_received"),
        qtyRemaining = o.num("quantity_remaining"), expiryDate = o.lngOrNull("expiry_date"),
        mrp = o.num("mrp"), invoiceNo = o.str("invoice_no") ?: "", notes = o.str("notes") ?: "",
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun movementJson(m: StockMovement) = buildJsonObject {
        put("id", JsonPrimitive(m.id)); put("shop_id", JsonPrimitive(m.shopId))
        put("product_id", JsonPrimitive(m.productId))
        m.batchId?.let { put("batch_id", JsonPrimitive(it)) } ?: put("batch_id", JsonNull)
        put("type", JsonPrimitive(m.type)); put("quantity", JsonPrimitive(m.quantity))
        put("reference_id", JsonPrimitive(m.referenceId)); put("note", JsonPrimitive(m.note))
        if (m.userId.isNotBlank()) put("user_id", JsonPrimitive(m.userId))
        put("created_at", JsonPrimitive(m.createdAt)); put("updated_at", JsonPrimitive(m.updatedAt))
        put("deleted", JsonPrimitive(m.deleted))
    }

    private fun movementFrom(o: JsonObject) = StockMovement(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", productId = o.str("product_id") ?: "",
        batchId = o.str("batch_id"), type = o.str("type") ?: MOVE_ADJUST,
        quantity = o.num("quantity"), referenceId = o.str("reference_id") ?: "",
        note = o.str("note") ?: "", userId = o.str("user_id") ?: "",
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun returnJson(r: SupplierReturn) = buildJsonObject {
        put("id", JsonPrimitive(r.id)); put("shop_id", JsonPrimitive(r.shopId))
        r.supplierId?.let { put("supplier_id", JsonPrimitive(it)) } ?: put("supplier_id", JsonNull)
        put("product_id", JsonPrimitive(r.productId)); put("batch_id", JsonPrimitive(r.batchId))
        put("quantity", JsonPrimitive(r.quantity)); put("return_date", JsonPrimitive(r.returnDate))
        put("reason", JsonPrimitive(r.reason)); put("note", JsonPrimitive(r.note))
        if (r.userId.isNotBlank()) put("user_id", JsonPrimitive(r.userId))
        put("created_at", JsonPrimitive(r.createdAt)); put("updated_at", JsonPrimitive(r.updatedAt))
        put("deleted", JsonPrimitive(r.deleted))
    }

    private fun returnFrom(o: JsonObject) = SupplierReturn(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", supplierId = o.str("supplier_id"),
        productId = o.str("product_id") ?: "", batchId = o.str("batch_id") ?: "",
        quantity = o.num("quantity"), returnDate = o.lng("return_date"),
        reason = o.str("reason") ?: RET_SUPPLIER, note = o.str("note") ?: "",
        userId = o.str("user_id") ?: "",
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun notificationJson(n: NotificationEntity) = buildJsonObject {
        put("id", JsonPrimitive(n.id)); put("shop_id", JsonPrimitive(n.shopId))
        n.userId?.let { put("user_id", JsonPrimitive(it)) } ?: put("user_id", JsonNull)
        put("type", JsonPrimitive(n.type)); put("title", JsonPrimitive(n.title))
        put("body", JsonPrimitive(n.body)); put("reference_type", JsonPrimitive(n.referenceType))
        put("reference_id", JsonPrimitive(n.referenceId)); put("is_read", JsonPrimitive(n.isRead))
        put("created_at", JsonPrimitive(n.createdAt)); put("updated_at", JsonPrimitive(n.updatedAt))
        put("deleted", JsonPrimitive(n.deleted))
    }

    private fun notificationFrom(o: JsonObject) = NotificationEntity(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", userId = o.str("user_id"),
        type = o.str("type") ?: NOTIF_SYSTEM, title = o.str("title") ?: "",
        body = o.str("body") ?: "", referenceType = o.str("reference_type") ?: "",
        referenceId = o.str("reference_id") ?: "", isRead = o.bool("is_read"),
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )

    private fun auditJson(a: AuditLog) = buildJsonObject {
        put("id", JsonPrimitive(a.id)); put("shop_id", JsonPrimitive(a.shopId))
        if (a.userId.isNotBlank()) put("user_id", JsonPrimitive(a.userId))
        put("action", JsonPrimitive(a.action)); put("entity", JsonPrimitive(a.entity))
        put("entity_id", JsonPrimitive(a.entityId))
        put("details", JsonPrimitive(a.details))
        put("created_at", JsonPrimitive(a.createdAt)); put("updated_at", JsonPrimitive(a.updatedAt))
        put("deleted", JsonPrimitive(a.deleted))
    }

    private fun auditFrom(o: JsonObject) = AuditLog(
        id = o.str("id") ?: "", shopId = o.str("shop_id") ?: "", userId = o.str("user_id") ?: "",
        action = o.str("action") ?: "", entity = o.str("entity") ?: "",
        entityId = o.str("entity_id") ?: "", details = o.str("details") ?: "",
        createdAt = o.lng("created_at"), updatedAt = o.lng("updated_at"), deleted = o.bool("deleted")
    )
}
