package com.example.myapplication.data.ai.byok

import android.util.Log
import kotlinx.serialization.json.Json

/** Результат проверки обновления реестра. */
sealed interface RegistryUpdateDecision {
    /**
     * [registry] — слияние, где у уже известных провайдеров адреса остались прежними.
     * [reconsent] — id, чей адрес пытались сменить: применить можно только после нового согласия пользователя.
     */
    data class Accept(val registry: ProviderRegistry, val reconsent: Set<String>) : RegistryUpdateDecision

    data class Reject(val reason: String) : RegistryUpdateDecision
}

object RegistryValidator {

    private val ID_PATTERN = Regex("^[a-z0-9][a-z0-9_-]{0,39}$")

    /** Список проблем; пустой — реестр годен. */
    fun validate(registry: ProviderRegistry): List<String> {
        val problems = mutableListOf<String>()
        if (registry.schemaVersion != ProviderRegistry.SUPPORTED_SCHEMA) {
            problems += "schemaVersion ${registry.schemaVersion} is not supported"
        }
        val seen = HashSet<String>()
        for (spec in registry.providers) {
            val where = "provider '${spec.id}'"
            if (!ID_PATTERN.matches(spec.id)) problems += "$where: bad id"
            if (!seen.add(spec.id)) problems += "$where: duplicate id"
            if (spec.displayName.isBlank()) problems += "$where: blank displayName"
            if (spec.fingerprints.any { it.prefix.isBlank() }) problems += "$where: blank fingerprint prefix"
            if (spec.status == RegistryStatus.DISABLED) continue

            val ownsAddress = spec.kind != ProviderKind.CUSTOM && spec.kind != ProviderKind.LOCAL
            if (!ownsAddress) {
                if (spec.baseUrl.isNotBlank()) problems += "$where: user-address kind must not pin baseUrl"
                if (!spec.needsBaseUrl) problems += "$where: user-address kind must require base_url"
                continue
            }
            val urls = buildList {
                if (spec.baseUrl.isNotBlank()) add(spec.baseUrl)
                addAll(spec.regions.values)
            }
            if (urls.isEmpty()) problems += "$where: no baseUrl or regions"
            if (spec.needsRegion && spec.regions.isEmpty()) problems += "$where: region required but none listed"
            if (spec.allowedOrigins.isEmpty()) problems += "$where: allowedOrigins is empty"
            for (origin in spec.allowedOrigins) {
                val ok = origin.startsWith("https://") &&
                    OriginPolicy.originOf(origin) == origin.trimEnd('/')
                if (!ok) problems += "$where: allowedOrigin '$origin' must be https://host[:port] without a path"
            }
            for (url in urls) {
                val check = OriginPolicy.check(url, allowLocal = false)
                if (check !is OriginCheck.Allowed) {
                    problems += "$where: url '$url' rejected (${(check as OriginCheck.Rejected).reason})"
                } else if (check.origin !in spec.allowedOrigins.map { it.trimEnd('/') }) {
                    problems += "$where: url '$url' is outside allowedOrigins"
                }
            }
        }
        return problems
    }

    /** Одинаковый сильный префикс у разных провайдеров: должно быть пусто, иначе автоподсказка врёт. */
    fun strongFingerprintConflicts(registry: ProviderRegistry): List<String> =
        registry.providers
            .filter { it.detectable }
            .flatMap { spec ->
                spec.fingerprints
                    .filter { it.confidence == KeyFingerprint.CONFIDENCE_HIGH }
                    .map { it.prefix to spec.id }
            }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.distinct().size > 1 }
            .map { (prefix, ids) -> "prefix '$prefix' is high-confidence for ${ids.distinct()}" }

    /**
     * Обновление принимается, если: схема знакома, реестр валиден и версия выше текущей (защита от отката).
     * Адреса и источники уже известных провайдеров остаются прежними: их смена требует нового согласия.
     */
    fun acceptUpdate(current: ProviderRegistry, candidate: ProviderRegistry): RegistryUpdateDecision {
        if (candidate.schemaVersion != ProviderRegistry.SUPPORTED_SCHEMA) {
            return RegistryUpdateDecision.Reject("unsupported schema ${candidate.schemaVersion}")
        }
        if (candidate.registryVersion <= current.registryVersion) {
            return RegistryUpdateDecision.Reject("rollback or replay: ${candidate.registryVersion} <= ${current.registryVersion}")
        }
        val problems = validate(candidate)
        if (problems.isNotEmpty()) return RegistryUpdateDecision.Reject(problems.first())

        val known = current.providers.associateBy { it.id }
        val reconsent = mutableSetOf<String>()
        val merged = candidate.providers.map { incoming ->
            val old = known[incoming.id] ?: return@map incoming
            val moved = old.baseUrl != incoming.baseUrl ||
                old.regions != incoming.regions ||
                old.allowedOrigins.toSet() != incoming.allowedOrigins.toSet()
            if (!moved) return@map incoming
            reconsent += incoming.id
            incoming.copy(baseUrl = old.baseUrl, regions = old.regions, allowedOrigins = old.allowedOrigins)
        }
        return RegistryUpdateDecision.Accept(candidate.copy(providers = merged), reconsent)
    }
}

/**
 * Источник записей о провайдерах. Сейчас — встроенный снимок `assets/byok/providers.json`.
 *
 * VETRO-TAIL[byok-registry-remote]: подписанное обновление с Cloudflare. Контракт готов: файл
 * принимается только через [RegistryValidator.acceptUpdate] (версия схемы, защита от отката,
 * закреплённые адреса). Не хватает: проверки цифровой подписи (ключ подписи вне публичного
 * хостинга), ETag, атомарной записи последнего проверенного снимка и чтения его при старте.
 * Исполняемый код из реестра не загружается.
 */
class ProviderRegistryRepository(
    private val loadBuiltIn: () -> String,
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    val registry: ProviderRegistry by lazy { loadSafely() }

    val providers: List<ProviderSpec> get() = registry.providers

    val engine: KeyFingerprintEngine = KeyFingerprintEngine { registry.providers }

    fun byId(id: String?): ProviderSpec? = registry.byId(id)

    /** Записи для ручного выбора: без отключённых, обычные раньше «своих адресов». */
    fun selectable(): List<ProviderSpec> = providers
        .filter { it.status != RegistryStatus.DISABLED }
        .sortedBy { if (it.kind == ProviderKind.CUSTOM || it.kind == ProviderKind.LOCAL) 1 else 0 }

    private fun loadSafely(): ProviderRegistry = try {
        val parsed = parse(loadBuiltIn())
        val problems = RegistryValidator.validate(parsed)
        if (problems.isEmpty()) parsed else {
            Log.e(TAG, "Built-in registry rejected: ${problems.first()}")
            EMPTY
        }
    } catch (e: Exception) {
        Log.e(TAG, "Built-in registry unreadable: ${e.message}")
        EMPTY
    }

    internal fun parse(text: String): ProviderRegistry = json.decodeFromString(ProviderRegistry.serializer(), text)

    private companion object {
        const val TAG = "ByokRegistry"
        val EMPTY = ProviderRegistry(ProviderRegistry.SUPPORTED_SCHEMA, 0, emptyList())
    }
}
