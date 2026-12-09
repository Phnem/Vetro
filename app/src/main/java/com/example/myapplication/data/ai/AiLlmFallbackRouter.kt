package com.example.myapplication.data.ai

import com.example.myapplication.data.ai.byok.ByokConnector
import com.example.myapplication.data.ai.byok.ByokRoute

/**
 * Успешный ответ + кто его вернул. [provider] — встроенный провайдер или null, если ответило
 * подключение из Universal BYOK (новый провайдер, свой адрес); для журналов есть [providerName].
 */
data class AiRoutedResult(
    val providerName: String,
    val text: String,
    val provider: AiProvider? = null,
)

/**
 * Высокоуровневый вход для AI-задач (дубляж названий и пр.): выбирает провайдера через
 * «гонку хостов» ([AiProviderLatencyProber]) и по очереди пробует «быстрый → медленный»,
 * пока кто-то не ответит успехом. Инкапсулирует получение ключа из [AiCredentialsStore] и
 * низкоуровневые вызовы [AiLlmEndpoint].
 *
 * Возвращает [Result] с [AiRoutedResult] (первый успех) либо агрегированную ошибку всех
 * попыток. Нет подключённых провайдеров → [NoAiProviderException].
 */
class AiLlmFallbackRouter(
    private val credentialsStore: AiCredentialsStore,
    private val endpoint: AiLlmEndpoint,
    private val prober: AiProviderLatencyProber,
    /** Подключения Universal BYOK, которых нет в старом хранилище. Пробуются после встроенных. */
    private val byok: ByokConnector,
) {
    suspend fun completeText(
        userPrompt: String,
        systemPrompt: String? = null,
        jsonMode: Boolean = false,
    ): Result<AiRoutedResult> = route(
        visionOnly = false,
        call = { provider, key -> endpoint.completeText(provider, key, userPrompt, systemPrompt, jsonMode) },
        extraCall = { r ->
            endpoint.completeText(r.config, r.apiKey, userPrompt, systemPrompt, jsonMode, model = r.model)
        },
    )

    suspend fun completeWithImage(
        userPrompt: String,
        imageBase64: String,
        mimeType: String,
        systemPrompt: String? = null,
        jsonMode: Boolean = false,
    ): Result<AiRoutedResult> = route(
        visionOnly = true,
        call = { provider, key ->
            endpoint.completeWithImage(provider, key, userPrompt, imageBase64, mimeType, systemPrompt, jsonMode)
        },
        extraCall = { r ->
            endpoint.completeWithImage(r.config, r.apiKey, r.model, userPrompt, imageBase64, mimeType, systemPrompt, jsonMode)
        },
    )

    private suspend fun route(
        visionOnly: Boolean,
        call: suspend (AiProvider, String) -> Result<String>,
        extraCall: suspend (ByokRoute) -> Result<String>,
    ): Result<AiRoutedResult> {
        val ordered = prober.orderedByLatency(visionOnly = visionOnly)
        val extras = byok.extraRoutes(visionOnly)
        if (ordered.isEmpty() && extras.isEmpty()) {
            return Result.failure(NoAiProviderException(visionOnly))
        }
        val errors = mutableListOf<String>()
        var rateLimit: AiRateLimitException? = null
        fun noteFailure(name: String, e: Throwable) {
            errors += "$name: ${e.message ?: e::class.simpleName}"
            // Держим ближайший retry-after — воркер по нему решит, сколько ждать.
            if (e is AiRateLimitException && (rateLimit == null || e.retryAfterMs < rateLimit!!.retryAfterMs)) {
                rateLimit = e
            }
        }
        for (provider in ordered) {
            val key = credentialsStore.getApiKey(provider) ?: continue
            call(provider, key).fold(
                onSuccess = { return Result.success(AiRoutedResult(provider.displayName, it, provider)) },
                onFailure = { noteFailure(provider.displayName, it) },
            )
        }
        // Ключи не передаются между подключениями: каждое подключение говорит только со своим адресом.
        for (route in extras) {
            extraCall(route).fold(
                onSuccess = { return Result.success(AiRoutedResult(route.label, it)) },
                onFailure = { noteFailure(route.label, it) },
            )
        }
        // Все провайдеры упали, и хотя бы один — по rate limit: отдаём именно его, чтобы вызывающий
        // код мог сделать backoff и повтор, а не считать это окончательным провалом.
        rateLimit?.let { return Result.failure(it) }
        return Result.failure(
            IllegalStateException("All AI providers failed: ${errors.joinToString("; ")}")
        )
    }
}

/** Нет подключённого (или vision-capable) провайдера для AI-задачи. */
class NoAiProviderException(val visionRequired: Boolean) : Exception(
    if (visionRequired) "No vision-capable AI provider connected" else "No AI provider connected"
)
