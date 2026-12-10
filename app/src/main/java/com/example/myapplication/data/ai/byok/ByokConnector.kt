package com.example.myapplication.data.ai.byok

import com.example.myapplication.data.ai.AiCredentialsStore
import com.example.myapplication.data.ai.AiProvider
import com.example.myapplication.data.ai.endpointConfig
import com.example.myapplication.data.ai.AiHttpException
import com.example.myapplication.data.ai.AiLlmEndpoint
import com.example.myapplication.data.ai.AiRateLimitException
import com.example.myapplication.data.ai.EndpointConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Итог проверки подключения: статус и (если ключ принят) список моделей, доступных этому подключению. */
data class ConnectionCheck(val outcome: ProbeOutcome, val models: List<ModelInfo>)

sealed interface SaveResult {
    data class Saved(val profile: ConnectionProfile, val effect: BridgeEffect) : SaveResult

    /** Такой же ключ на тот же адрес уже подключён. */
    data class Duplicate(val profile: ConnectionProfile) : SaveResult
}

/** Подключение, пригодное для маршрутизации ИИ-задач (то, что не покрывает старое хранилище). */
data class ByokRoute(
    val profileId: String,
    val label: String,
    val config: EndpointConfig,
    val apiKey: String,
    val model: String,
    val vision: Boolean,
)

/**
 * Оркестрация мастера подключения: распознать → определить адрес → проверить → показать модели → сохранить.
 * Ничего не отправляет по сети до того, как пользователь подтвердил адрес назначения
 * (ключ попадает в [check] только через [TargetResult.Ok]).
 */
class ByokConnector(
    private val registry: ProviderRegistryRepository,
    private val endpoint: AiLlmEndpoint,
    private val vault: ByokVault,
    private val legacy: AiCredentialsStore,
) {
    val specs: List<ProviderSpec> get() = registry.selectable()

    fun spec(id: String?): ProviderSpec? = registry.byId(id)

    /** Срабатывает, когда набор подключений меняется (ключ добавили, убрали, заменили), в том числе в старом хранилище. */
    val changes: Flow<Unit> get() = combine(vault.profiles, legacy.connectedProviders) { _, _ -> }

    /** Локально, без сети. */
    fun classify(rawKey: String): FingerprintResult = registry.engine.classify(rawKey)

    fun resolve(spec: ProviderSpec, params: ConnectParams): TargetResult = ConnectionTarget.resolve(spec, params)

    /**
     * Read-only проверка и список моделей. Платной генерации не делает: если у провайдера нет
     * безопасного запроса, возвращает [ProbeOutcome.Unverifiable].
     */
    suspend fun check(target: TargetResult.Ok, apiKey: String): ConnectionCheck {
        if (target.spec.discovery == DiscoveryStrategy.NONE) return ConnectionCheck(ProbeOutcome.Unverifiable, emptyList())
        val outcome = endpoint.probe(target.config, apiKey)
        if (!outcome.isValid) return ConnectionCheck(outcome, emptyList())
        val models = endpoint.listModels(target.config, apiKey).getOrDefault(emptyList())
        return ConnectionCheck(outcome, models)
    }

    /**
     * Проверка запросом на генерацию (расходует несколько токенов). Вызывать только после отдельного
     * согласия пользователя.
     */
    suspend fun testGenerate(target: TargetResult.Ok, apiKey: String, model: String): ProbeOutcome {
        val result = endpoint.completeText(
            config = target.config,
            apiKey = apiKey,
            userPrompt = "ping",
            maxTokens = 8,
            model = model,
        )
        result.getOrNull()?.let { return ProbeOutcome.Valid }
        return when (val e = result.exceptionOrNull()) {
            is AiRateLimitException -> ProbeOutcome.RateLimited(e.retryAfterMs)
            is AiHttpException -> when (e.code) {
                401 -> ProbeOutcome.Rejected
                403 -> ProbeOutcome.Restricted
                404 -> ProbeOutcome.NotFound
                in 500..599 -> ProbeOutcome.ServerError(e.code)
                else -> ProbeOutcome.Other(e.code)
            }
            null -> ProbeOutcome.Valid
            else -> classifyFailure(e)
        }
    }

    suspend fun save(
        target: TargetResult.Ok,
        apiKey: String,
        verified: Boolean,
        modelId: String?,
        modelVision: Boolean,
    ): SaveResult {
        val key = apiKey.trim()
        val existing = vault.profiles.value.firstOrNull {
            it.providerId == target.spec.id && it.baseUrl == target.baseUrl && vault.secret(it.id) == key
        }
        if (existing != null) return SaveResult.Duplicate(existing)

        val host = target.origin.substringAfter("://")
        val label = if (target.spec.needsBaseUrl) "${target.spec.displayName} · $host" else target.spec.displayName
        val region = target.spec.regions.entries.firstOrNull { it.value.trimEnd('/') == target.baseUrl }?.key
        val now = System.currentTimeMillis()
        val profile = ConnectionProfile(
            id = ByokVault.newId(),
            providerId = target.spec.id,
            label = label,
            baseUrl = target.baseUrl,
            region = region,
            local = target.local,
            state = if (verified) ProfileState.VERIFIED else ProfileState.UNVERIFIED,
            createdAt = now,
            validatedAt = if (verified) now else null,
            selectedModel = modelId ?: target.spec.defaultModel,
            selectedModelVision = modelVision,
        )
        return SaveResult.Saved(profile, vault.save(profile, key))
    }

    suspend fun delete(profileId: String): BridgeEffect = vault.delete(profileId)

    /**
     * Подключения, которых нет в старом хранилище (новые провайдеры, свои адреса), в порядке «новые первыми».
     * Адрес каждого перепроверяется перед использованием: подмена файла хранилища не должна перенаправить ключ.
     * Для запроса с картинкой берутся только подключения с моделью, которую пользователь отметил как умеющую изображения.
     */
    fun extraRoutes(visionOnly: Boolean): List<ByokRoute> =
        routesOf(vault.profiles.value.asReversed().filter { AiProvider.fromId(it.providerId) == null }, visionOnly)

    /**
     * Все рабочие подключения для задач, привязанных к подписке (перевод субтитров, агент): профили, новые
     * первыми, и ключи встроенных провайдеров, для которых профиль ещё не создан (пришли синхронизацией).
     * Модель берётся ту, что пользователь выбрал в мастере.
     */
    fun allRoutes(visionOnly: Boolean = false): List<ByokRoute> {
        val profiles = vault.profiles.value
        val covered = profiles.map { it.providerId }.toSet()
        val legacyOnly = AiProvider.entries
            .filter { it.id !in covered }
            .mapNotNull { p ->
                val key = legacy.getApiKey(p) ?: return@mapNotNull null
                ByokRoute("legacy:${p.id}", p.displayName, p.endpointConfig, key, p.defaultModel, p.supportsVision)
            }
            .filter { !visionOnly || it.vision }
        return routesOf(profiles.asReversed(), visionOnly) + legacyOnly
    }

    private fun routesOf(profiles: List<ConnectionProfile>, visionOnly: Boolean): List<ByokRoute> = profiles
        .mapNotNull { profile ->
            val spec = registry.byId(profile.providerId) ?: return@mapNotNull null
            val config = revalidate(profile, spec) ?: return@mapNotNull null
            val model = (profile.selectedModel ?: spec.defaultModel)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val vision = profile.selectedModelVision
            if (visionOnly && !vision) return@mapNotNull null
            val key = vault.secret(profile.id) ?: return@mapNotNull null
            ByokRoute(profile.id, profile.label, config.copy(supportsVision = vision), key, model, vision)
        }

    private fun revalidate(profile: ConnectionProfile, spec: ProviderSpec): EndpointConfig? {
        val check = OriginPolicy.check(profile.baseUrl, allowLocal = profile.local)
        if (check !is OriginCheck.Allowed) return null
        if (spec.needsBaseUrl) return spec.endpointConfig(check.baseUrl)
        val allowed = spec.allowedOrigins.map { it.trimEnd('/') }
        return if (check.origin in allowed) spec.endpointConfig(check.baseUrl) else null
    }

    companion object {
        /** Модель по умолчанию: из реестра, если она есть в списке; иначе первая пригодная для чата. */
        fun defaultModelFor(spec: ProviderSpec, models: List<ModelInfo>): ModelInfo? {
            val chat = models.filter { it.isChatCandidate }
            return chat.firstOrNull { it.id == spec.defaultModel } ?: chat.firstOrNull()
        }
    }
}
