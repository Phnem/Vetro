package com.example.myapplication.data.ai.byok

import com.example.myapplication.data.ai.EndpointConfig

/** Что пользователь выбрал или ввёл помимо самого ключа. */
data class ConnectParams(
    val region: String? = null,
    val customBaseUrl: String? = null,
    /** Явное согласие на адрес локальной сети или localhost для записи «своего адреса». */
    val allowLocal: Boolean = false,
)

enum class TargetProblem {
    DISABLED,
    REGION_REQUIRED,
    REGION_UNKNOWN,
    URL_REQUIRED,
    URL_REJECTED,

    /** Адрес записи реестра не входит в её же список разрешённых источников. */
    ORIGIN_NOT_ALLOWED,
}

sealed interface TargetResult {
    /** [baseUrl] проверен: именно сюда, и только сюда, уйдёт ключ. */
    data class Ok(
        val spec: ProviderSpec,
        val baseUrl: String,
        val origin: String,
        val local: Boolean,
        val config: EndpointConfig,
    ) : TargetResult

    data class Invalid(val problem: TargetProblem, val rejection: OriginRejection? = null) : TargetResult
}

/**
 * Решает, куда можно отправить ключ. Единственное место, где из записи реестра и ввода пользователя
 * получается адрес назначения. Сеть не используется.
 */
object ConnectionTarget {

    fun resolve(spec: ProviderSpec, params: ConnectParams): TargetResult {
        if (spec.status == RegistryStatus.DISABLED) return TargetResult.Invalid(TargetProblem.DISABLED)

        if (spec.needsBaseUrl) {
            val raw = params.customBaseUrl?.trim().orEmpty()
            if (raw.isEmpty()) return TargetResult.Invalid(TargetProblem.URL_REQUIRED)
            val check = OriginPolicy.check(raw, allowLocal = spec.isLocal || params.allowLocal)
            return when (check) {
                is OriginCheck.Rejected -> TargetResult.Invalid(TargetProblem.URL_REJECTED, check.reason)
                is OriginCheck.Allowed -> TargetResult.Ok(spec, check.baseUrl, check.origin, check.local, spec.endpointConfig(check.baseUrl))
            }
        }

        val url = when {
            spec.needsRegion -> {
                val region = params.region?.trim().orEmpty()
                if (region.isEmpty()) return TargetResult.Invalid(TargetProblem.REGION_REQUIRED)
                spec.regions[region] ?: return TargetResult.Invalid(TargetProblem.REGION_UNKNOWN)
            }
            else -> spec.baseUrl
        }
        val check = OriginPolicy.check(url, allowLocal = false)
        if (check !is OriginCheck.Allowed) {
            return TargetResult.Invalid(TargetProblem.ORIGIN_NOT_ALLOWED, (check as OriginCheck.Rejected).reason)
        }
        if (check.origin !in spec.allowedOrigins.map { it.trimEnd('/') }) {
            return TargetResult.Invalid(TargetProblem.ORIGIN_NOT_ALLOWED)
        }
        return TargetResult.Ok(spec, check.baseUrl, check.origin, local = false, config = spec.endpointConfig(check.baseUrl))
    }
}
