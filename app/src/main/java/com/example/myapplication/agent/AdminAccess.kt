package com.example.myapplication.agent

import com.example.myapplication.audiobooks.catalog.BookCatalogConfig
import com.example.myapplication.media.source.await
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Админский доступ для тестирования: безлимитный тариф для этого устройства по PIN (сервер: маршруты `/v1/admin/…`, src/admin.js). */
internal sealed interface AdminResult {
    data class Unlocked(val expiresAt: Long) : AdminResult
    data class WrongPin(val attemptsLeft: Int) : AdminResult
    data class Locked(val retryAfter: Int) : AdminResult
    data object Disabled : AdminResult
    data object Network : AdminResult
    data object Failed : AdminResult
}

internal data class AdminState(val enabled: Boolean, val admin: Boolean, val expiresAt: Long?)

internal interface AdminAccessApi {
    suspend fun status(): AdminState?
    suspend fun unlock(pin: String): AdminResult
    suspend fun lock(): Boolean
}

internal object AdminProtocol {
    private fun parse(body: String) = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()

    fun state(body: String): AdminState? {
        val obj = parse(body) ?: return null
        val enabled = (obj["enabled"] as? JsonPrimitive)?.booleanOrNull ?: return null
        return AdminState(
            enabled = enabled,
            admin = (obj["admin"] as? JsonPrimitive)?.booleanOrNull == true,
            expiresAt = (obj["expires_at"] as? JsonPrimitive)?.longOrNull,
        )
    }

    fun unlock(code: Int, body: String, retryHeader: String?): AdminResult {
        val obj = parse(body)
        return when (code) {
            200 -> (obj?.get("expires_at") as? JsonPrimitive)?.longOrNull?.let(AdminResult::Unlocked) ?: AdminResult.Failed
            403 -> if (obj?.string("error") == "wrong_pin") {
                AdminResult.WrongPin(obj.number("attempts_left") ?: 0)
            } else {
                AdminResult.Failed
            }
            429 -> AdminResult.Locked((obj?.number("retry_after") ?: retryHeader?.toIntOrNull() ?: 60).coerceAtLeast(1))
            503 -> AdminResult.Disabled
            else -> AdminResult.Failed
        }
    }
}

/** Идёт через тот же клиент с токеном установки, что и агент: доступ выдаётся именно этой установке. */
internal class HttpAdminAccess(
    private val http: OkHttpClient,
    private val apiV1: String = BookCatalogConfig.API_V1,
) : AdminAccessApi {
    override suspend fun status(): AdminState? = withContext(Dispatchers.IO) {
        try {
            http.newCall(Request.Builder().url("$apiV1/admin/status").build()).await().use { response ->
                if (response.isSuccessful) AdminProtocol.state(response.body.string()) else null
            }
        } catch (_: IOException) {
            null
        }
    }

    override suspend fun unlock(pin: String): AdminResult = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("pin", pin) }.toString().toRequestBody("application/json".toMediaType())
        try {
            http.newCall(Request.Builder().url("$apiV1/admin/unlock").post(body).build()).await().use { response ->
                AdminProtocol.unlock(response.code, response.body.string(), response.header("Retry-After"))
            }
        } catch (_: IOException) {
            AdminResult.Network
        }
    }

    override suspend fun lock(): Boolean = withContext(Dispatchers.IO) {
        try {
            http.newCall(Request.Builder().url("$apiV1/admin/lock").post("{}".toRequestBody("application/json".toMediaType())).build()).await()
                .use { it.isSuccessful }
        } catch (_: IOException) {
            false
        }
    }
}
