package com.example.myapplication.data.ai.byok

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class OriginRejection {
    EMPTY,
    MALFORMED,
    UNSUPPORTED_SCHEME,

    /** Логин или пароль в адресе: `https://user:pass@host`. */
    USERINFO,

    /** Запрос или фрагмент в базовом адресе: ключ не должен уйти туда, куда дописали пользователь или страница. */
    QUERY_OR_FRAGMENT,

    /** Открытый HTTP к публичному хосту. */
    INSECURE_SCHEME,

    /** Адрес локальной сети или localhost без включённого локального режима. */
    LOCAL_NOT_ALLOWED,

    /** Служебные адреса облачной инфраструктуры (метаданные, link-local). */
    FORBIDDEN_HOST,
}

sealed interface OriginCheck {
    /** [baseUrl] — нормализованный адрес без хвостового слэша; [origin] — `scheme://host[:port]`. */
    data class Allowed(val baseUrl: String, val origin: String, val local: Boolean) : OriginCheck

    data class Rejected(val reason: OriginRejection) : OriginCheck
}

/**
 * Проверка адреса назначения ключа. Чистая функция, без сети.
 *
 * Правила из ТЗ: HTTPS по умолчанию; без userinfo; служебные адреса облачных метаданных запрещены;
 * localhost, локальная сеть и HTTP — отдельный режим, который включается явно.
 * Ограничение: имя хоста может указывать на частный IP через DNS. Это статически не проверить;
 * закрывается тем, что для публичных имён нужен HTTPS, а ключ идёт без редиректов.
 */
object OriginPolicy {

    fun check(raw: String, allowLocal: Boolean): OriginCheck {
        val text = raw.trim()
        if (text.isEmpty()) return OriginCheck.Rejected(OriginRejection.EMPTY)
        val url: HttpUrl = text.toHttpUrlOrNull() ?: return OriginCheck.Rejected(OriginRejection.MALFORMED)
        if (url.scheme != "https" && url.scheme != "http") {
            return OriginCheck.Rejected(OriginRejection.UNSUPPORTED_SCHEME)
        }
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
            return OriginCheck.Rejected(OriginRejection.USERINFO)
        }
        if (url.query != null || url.fragment != null) {
            return OriginCheck.Rejected(OriginRejection.QUERY_OR_FRAGMENT)
        }
        val host = url.host.lowercase().trim('[', ']')
        if (isForbiddenHost(host)) return OriginCheck.Rejected(OriginRejection.FORBIDDEN_HOST)

        val local = isLocalHost(host)
        if (local && !allowLocal) return OriginCheck.Rejected(OriginRejection.LOCAL_NOT_ALLOWED)
        if (!local && url.scheme != "https") return OriginCheck.Rejected(OriginRejection.INSECURE_SCHEME)

        val path = url.encodedPath.trimEnd('/')
        val origin = originOf(url)
        return OriginCheck.Allowed(baseUrl = origin + path, origin = origin, local = local)
    }

    /** `scheme://host[:port]` без пути; порт по умолчанию опускается. */
    fun originOf(rawUrl: String): String? = rawUrl.trim().toHttpUrlOrNull()?.let(::originOf)

    private fun originOf(url: HttpUrl): String {
        val host = if (url.host.contains(':')) "[${url.host}]" else url.host
        val defaultPort = HttpUrl.defaultPort(url.scheme)
        return if (url.port == defaultPort) "${url.scheme}://$host" else "${url.scheme}://$host:${url.port}"
    }

    internal fun isForbiddenHost(host: String): Boolean {
        if (host in FORBIDDEN_NAMES) return true
        val v4 = parseIpv4(host)
        if (v4 != null) {
            // 169.254.0.0/16 — link-local, включая 169.254.169.254 (метаданные AWS/GCP/Azure).
            if (v4[0] == 169 && v4[1] == 254) return true
            // 0.0.0.0/8 — «этот хост».
            if (v4[0] == 0) return true
        }
        // fe80::/10 — link-local IPv6, fd00:ec2::254 — метаданные AWS по IPv6, :: — неопределённый.
        if (host.contains(':')) {
            if (host == "::" || host.startsWith("fe80:") || host.startsWith("fd00:ec2:")) return true
        }
        return false
    }

    internal fun isLocalHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".lan")) return true
        val v4 = parseIpv4(host)
        if (v4 != null) {
            return v4[0] == 10 ||
                v4[0] == 127 ||
                (v4[0] == 172 && v4[1] in 16..31) ||
                (v4[0] == 192 && v4[1] == 168)
        }
        if (host.contains(':')) {
            // ::1 и уникальные локальные fc00::/7.
            return host == "::1" || host.startsWith("fc") || host.startsWith("fd")
        }
        // Имя без точки (`homeserver`) резолвится только локальным DNS.
        return !host.contains('.')
    }

    private fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0..3) {
            val n = parts[i].toIntOrNull() ?: return null
            if (n !in 0..255) return null
            out[i] = n
        }
        return out
    }

    private val FORBIDDEN_NAMES = setOf(
        "metadata",
        "metadata.google.internal",
        "metadata.goog",
        "instance-data",
        "100.100.100.200", // метаданные Alibaba Cloud
    )
}
