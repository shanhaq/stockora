package com.zyvo.stockora.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class SupaSession(val accessToken: String, val refreshToken: String, val expiresAt: Long, val userId: String)
data class SupaSignUp(val userId: String?, val session: SupaSession?)

class SupaApi {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun base(url: String) = url.trim().trimEnd('/')

    private fun post(url: String, body: JsonElement, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(jsonMedia))
            .apply { headers.forEach { (k, v) -> addHeader(k, v) } }
            .build()
        client.newCall(req).execute().use { resp -> return resp.code to (resp.body?.string() ?: "") }
    }

    private fun get(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .get()
            .apply { headers.forEach { (k, v) -> addHeader(k, v) } }
            .build()
        client.newCall(req).execute().use { resp -> return resp.code to (resp.body?.string() ?: "") }
    }

    private fun authHeaders(key: String, token: String? = null): Map<String, String> = buildMap {
        put("apikey", key)
        put("Content-Type", "application/json")
        if (!token.isNullOrBlank()) put("Authorization", "Bearer $token")
    }

    suspend fun signIn(url: String, key: String, email: String, password: String): Result<SupaSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject {
                    put("email", JsonPrimitive(email.trim()))
                    put("password", JsonPrimitive(password))
                }
                val (code, text) = post(
                    "${base(url)}/auth/v1/token?grant_type=password",
                    body, authHeaders(key)
                )
                if (code !in 200..299) error(parseAuthError(text))
                sessionFrom(text) ?: error("Sign in failed — no session returned")
            }
        }

    suspend fun signUp(url: String, key: String, email: String, password: String): Result<SupaSignUp> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject {
                    put("email", JsonPrimitive(email.trim()))
                    put("password", JsonPrimitive(password))
                }
                val (code, text) = post("${base(url)}/auth/v1/signup", body, authHeaders(key))
                if (code !in 200..299) error(parseAuthError(text))
                val session = sessionFrom(text)
                val root = json.parseToJsonElement(text) as? JsonObject
                val userId = session?.userId
                    ?: root?.get("id")?.jsonPrimitive?.contentOrNullSafe()
                    ?: (root?.get("user") as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNullSafe()
                SupaSignUp(userId, session)
            }
        }

    suspend fun refresh(url: String, key: String, refreshToken: String): Result<SupaSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject { put("refresh_token", JsonPrimitive(refreshToken)) }
                val (code, text) = post(
                    "${base(url)}/auth/v1/token?grant_type=refresh_token",
                    body, authHeaders(key)
                )
                if (code !in 200..299) error(parseAuthError(text))
                sessionFrom(text) ?: error("Session refresh failed")
            }
        }

    suspend fun signOut(url: String, key: String, token: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                post(
                    "${base(url)}/auth/v1/logout",
                    buildJsonObject { },
                    authHeaders(key, token)
                )
                Unit
            }
        }

    suspend fun restUpsert(
        url: String,
        key: String,
        token: String,
        table: String,
        rows: List<JsonObject>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (rows.isEmpty()) return@runCatching
            val body = buildJsonArray { rows.forEach { add(it) } }
            val req = Request.Builder()
                .url("${base(url)}/rest/v1/$table")
                .post(body.toString().toRequestBody(jsonMedia))
                .header("apikey", key)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code !in 200..299) {
                    error("$table: ${resp.code} ${resp.body?.string()?.take(300) ?: ""}")
                }
            }
        }
    }

    suspend fun restSelect(
        url: String,
        key: String,
        token: String,
        table: String,
        query: String
    ): Result<JsonArray> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = get(
                "${base(url)}/rest/v1/$table?$query",
                authHeaders(key, token)
            )
            if (code !in 200..299) error("$table: $code ${text.take(300)}")
            json.parseToJsonElement(text) as? JsonArray ?: JsonArray(emptyList())
        }
    }

    suspend fun restPatch(
        url: String,
        key: String,
        token: String,
        table: String,
        query: String,
        values: JsonObject
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${base(url)}/rest/v1/$table?$query")
                .patch(json.parseToJsonElement(values.toString()).toString().toRequestBody(jsonMedia))
                .header("apikey", key)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .header("Prefer", "return=minimal")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code !in 200..299) error("$table: ${resp.code}")
            }
        }
    }

    private fun sessionFrom(text: String): SupaSession? = runCatching {
        val root = json.parseToJsonElement(text) as? JsonObject ?: return null
        val access = root["access_token"]?.jsonPrimitive?.content ?: return null
        val refresh = root["refresh_token"]?.jsonPrimitive?.content ?: ""
        val expiresIn = root["expires_in"]?.jsonPrimitive?.content?.toLongOrNull() ?: 3600L
        val userId = ((root["user"] as? JsonObject)?.get("id"))?.jsonPrimitive?.content ?: ""
        SupaSession(access, refresh, System.currentTimeMillis() + expiresIn * 1000 - 60_000, userId)
    }.getOrNull()

    private fun parseAuthError(text: String): String = runCatching {
        val root = json.parseToJsonElement(text) as? JsonObject
        val msg = root?.get("msg")?.jsonPrimitive?.content
            ?: root?.get("error_description")?.jsonPrimitive?.content
            ?: root?.get("message")?.jsonPrimitive?.content
            ?: root?.get("error")?.jsonPrimitive?.content
        msg ?: "Authentication failed"
    }.getOrDefault("Authentication failed")
}

private fun JsonElement.contentOrNullSafe(): String? =
    runCatching { jsonPrimitive.content }.getOrNull()
