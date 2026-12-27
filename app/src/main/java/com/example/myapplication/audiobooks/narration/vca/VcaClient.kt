package com.example.myapplication.audiobooks.narration.vca

import ai.vetro.net.VetroTunnelNative
import android.content.Context
import com.example.myapplication.audiobooks.narration.NarrationChapter
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

class VcaException(val kind: Kind, message: String? = null) : Exception(message) {
    /**
     * UNPAIRED — ПК не узнаёт телефон или код просрочен; UNREACHABLE — ПК не отвечает (пройдёт само);
     * REJECTED — ПК отказал; GONE — задания на ПК нет; FAILED — озвучка на ПК не получилась.
     */
    enum class Kind { UNPAIRED, UNREACHABLE, REJECTED, GONE, FAILED }
}

/** Книга в том виде, в каком её принимает ПК. */
@Serializable
data class VcaBook(
    @SerialName("work_id") val workId: String,
    val title: String,
    val language: String,
    val chapters: List<NarrationChapter>,
)

@Serializable
data class VcaRemoteJob(
    val id: String,
    val stage: String,
    val error: String? = null,
    @SerialName("total_chars") val totalChars: Long = 0,
    @SerialName("done_chars") val doneChars: Long = 0,
    @SerialName("download_done") val downloadDone: Long = 0,
    @SerialName("download_total") val downloadTotal: Long = 0,
    @SerialName("eta_seconds") val etaSeconds: Long? = null,
    val chapters: List<VcaRemoteChapter> = emptyList(),
)

/** [bytes] = 0, пока глава не озвучена. */
@Serializable
data class VcaRemoteChapter(val title: String = "", val bytes: Long = 0, val sha256: String? = null)

/** Локальный адрес, за которым стоит ПК; null — туннель поднять не удалось. */
fun interface VcaRoute {
    fun baseUrl(tunnel: String): String?
}

/**
 * Туннель в библиотеке один: перезапускаем его только ради другого набора маршрутов.
 *
 * VETRO-TAIL[vca-app-cloud]: путь через Cloudflare приложения и R2-бакет пользователя — вторая реализация
 * [VcaRoute]; пока вне дома работают только iroh и релей самого пользователя.
 */
class TunnelVcaRoute(private val context: Context) : VcaRoute {
    private var current: Pair<String, Int>? = null

    @Synchronized
    override fun baseUrl(tunnel: String): String? {
        if (!VetroTunnelNative.available) return null
        val port = current?.takeIf { it.first == tunnel }?.second
            ?: VetroTunnelNative.start(context, tunnel).takeIf { it > 0 }?.also { current = tunnel to it }
        return port?.let { "http://127.0.0.1:$it" }
    }
}

/** Протокол Vetro Mind: сопряжение и задания озвучки. */
class VcaClient(private val http: HttpClient, private val route: VcaRoute) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Одноразовый код из QR меняется на постоянный токен с правом только на озвучку. */
    suspend fun pair(qr: VcaQr, deviceName: String): VcaHost {
        val body = buildJsonObject {
            put("one_time_token", qr.token)
            put("app_name", "Vetro Collection")
            put("device_name", deviceName)
            put("public_key_b64", "")
            putJsonArray("scopes") { add("vca") }
        }
        val answer = call(qr.tunnel, null, HttpMethod.Post, "/api/v1/pairing/complete", body.toString()) {
            parse(JsonObject.serializer(), it.bodyAsText())
        }
        val token = answer["access_token"]?.jsonPrimitive?.content
            ?: throw VcaException(VcaException.Kind.REJECTED, "no access token")
        return VcaHost(qr.hostId, qr.hostName, token, qr.tunnel)
    }

    /** Повторная отправка той же книги возвращает то же задание. */
    suspend fun create(host: VcaHost, book: VcaBook): VcaRemoteJob =
        call(
            host.tunnel, host.accessToken, HttpMethod.Post, "/api/v1/vca/jobs",
            json.encodeToString(VcaBook.serializer(), book), LONG_TIMEOUT,
        ) {
            parse(VcaRemoteJob.serializer(), it.bodyAsText())
        }

    suspend fun job(host: VcaHost, id: String): VcaRemoteJob =
        call(host.tunnel, host.accessToken, HttpMethod.Get, "/api/v1/vca/jobs/$id") {
            parse(VcaRemoteJob.serializer(), it.bodyAsText())
        }

    suspend fun delete(host: VcaHost, id: String) {
        call(host.tunnel, host.accessToken, HttpMethod.Delete, "/api/v1/vca/jobs/$id") { }
    }

    /** Глава пишется во временный файл и появляется на месте только целой. */
    suspend fun download(host: VcaHost, id: String, index: Int, into: File, sha256: String?) {
        val part = File(into.path + ".part")
        try {
            val path = "/api/v1/vca/jobs/$id/chapters/$index"
            call(host.tunnel, host.accessToken, HttpMethod.Get, path, timeout = LONG_TIMEOUT) { response ->
                withContext(Dispatchers.IO) {
                    val digest = MessageDigest.getInstance("SHA-256")
                    response.bodyAsChannel().toInputStream().use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                digest.update(buffer, 0, read)
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (sha256 != null && !actual.equals(sha256, ignoreCase = true)) {
                        throw VcaException(VcaException.Kind.UNREACHABLE, "chapter $index arrived damaged")
                    }
                }
            }
            if (!part.renameTo(into)) throw IOException("Cannot save ${into.name}")
        } finally {
            part.delete()
        }
    }

    private fun <T> parse(serializer: KSerializer<T>, text: String): T = try {
        json.decodeFromString(serializer, text)
    } catch (e: IllegalArgumentException) {
        throw VcaException(VcaException.Kind.REJECTED, e.message)
    }

    private suspend fun <T> call(
        tunnel: String,
        token: String?,
        verb: HttpMethod,
        path: String,
        body: String? = null,
        timeout: Long = SHORT_TIMEOUT,
        read: suspend (HttpResponse) -> T,
    ): T {
        val base = withContext(Dispatchers.IO) { route.baseUrl(tunnel) }
            ?: throw VcaException(VcaException.Kind.UNREACHABLE, "tunnel did not start")
        val request = HttpRequestBuilder().apply {
            method = verb
            url(base + path)
            // Выключенный ПК не должен держать запрос до общего предела клиента.
            timeout { requestTimeoutMillis = timeout }
            if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }
        return try {
            http.prepareRequest(request).execute { response ->
                val status = response.status.value
                if (status !in 200..299) throw failure(status, response.bodyAsText())
                read(response)
            }
        } catch (e: IOException) {
            throw VcaException(VcaException.Kind.UNREACHABLE, e.message)
        }
    }

    private fun failure(status: Int, body: String): VcaException {
        val message = runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
        val kind = when (status) {
            401, 403 -> VcaException.Kind.UNPAIRED
            404 -> VcaException.Kind.GONE
            in 400..499 -> VcaException.Kind.REJECTED
            else -> VcaException.Kind.UNREACHABLE
        }
        return VcaException(kind, message ?: "HTTP $status")
    }

    private companion object {
        const val SHORT_TIMEOUT = 30_000L
        const val LONG_TIMEOUT = 300_000L
    }
}
