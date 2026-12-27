package com.example.myapplication.audiobooks.narration.vca

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Что написано в QR на экране Vetro Mind. [tunnel] — маршруты до ПК, уже без открытого LAN. */
data class VcaQr(val hostId: String, val hostName: String, val token: String, val tunnel: String)

object VcaQrCode {
    private const val PREFIX = "vetromind://pair?"

    /** null — это не код сопряжения Vetro Mind или в нём нет ни одного шифрованного маршрута. */
    fun parse(raw: String): VcaQr? = runCatching {
        val text = raw.trim()
        require(text.startsWith(PREFIX))
        val query = text.removePrefix(PREFIX).split('&')
            .associate { it.substringBefore('=') to it.substringAfter('=', "") }
        require(query["v"] == "2")
        val bytes = Base64.getUrlDecoder().decode(query.getValue("d"))
        val body = Json.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
        fun field(name: String) = body.getValue(name).jsonPrimitive.content.also { require(it.isNotEmpty()) }

        // Прямой LAN-путь туннеля — открытый TCP, поэтому его выбрасываем: iroh и релей шифруют,
        // а iroh внутри домашней сети всё равно соединяется напрямую.
        val tunnel = JsonObject(body.getValue("tunnel").jsonObject - "lan")
        require(tunnel["iroh"] is JsonObject || tunnel["cf"] is JsonObject)
        VcaQr(field("host_id"), field("host_name"), field("token"), tunnel.toString())
    }.getOrNull()
}

/** Сопряжённый ПК. [accessToken] открывает на нём только озвучку книг. */
@Serializable
data class VcaHost(val hostId: String, val hostName: String, val accessToken: String, val tunnel: String)

/** Где лежит сопряжение. Отдельным интерфейсом, чтобы протокол проверялся без Android. */
interface VcaHostStore {
    fun load(): VcaHost?
    fun save(host: VcaHost)
    fun clear()
}

/**
 * Токен доступа и ключ релея — секреты: лежат зашифрованными ключом из Android Keystore, файл исключён
 * из резервных копий.
 */
class EncryptedVcaHostStore(private val context: Context) : VcaHostStore {
    private val prefs by lazy {
        EncryptedSharedPreferences.create(
            context,
            PREF_FILE,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override fun load(): VcaHost? = runCatching {
        prefs.getString(KEY_HOST, null)?.let { Json.decodeFromString(VcaHost.serializer(), it) }
    }.getOrNull()

    override fun save(host: VcaHost) {
        prefs.edit().putString(KEY_HOST, Json.encodeToString(VcaHost.serializer(), host)).apply()
    }

    override fun clear() {
        prefs.edit().remove(KEY_HOST).apply()
    }

    private companion object {
        const val PREF_FILE = "secure_vca_pc"
        const val KEY_HOST = "host"
    }
}
