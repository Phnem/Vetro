package com.example.myapplication.data.ai.byok

import com.example.myapplication.data.ai.AiApiStyle
import com.example.myapplication.data.ai.AiAuthScheme
import com.example.myapplication.data.ai.EndpointConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Реестр провайдеров Universal BYOK. Это только описание (данные), без исполняемого кода:
 * новый провайдер на уже поддержанном протоколе добавляется строкой в providers.json.
 * Новый нативный протокол — это уже адаптер в приложении (см. VETRO-TAIL[byok-adapter]).
 */

@Serializable
enum class ProviderKind {
    @SerialName("native") NATIVE,
    @SerialName("router") ROUTER,
    @SerialName("inference") INFERENCE,
    @SerialName("cloud") CLOUD,

    /** Сервер на устройстве пользователя или в его сети: адрес вводится вручную, ключ необязателен. */
    @SerialName("local") LOCAL,

    /** Адрес вводит пользователь; у записи нет собственного домена. */
    @SerialName("custom") CUSTOM,
}

/** Семейство протокола. Responses и Chat Completions — разные семейства, не взаимозаменяемы. */
@Serializable
enum class AdapterFamily {
    @SerialName("openai_chat") OPENAI_CHAT,
    @SerialName("anthropic_messages") ANTHROPIC_MESSAGES,
    @SerialName("gemini_native") GEMINI_NATIVE,
    @SerialName("cohere_chat") COHERE_CHAT,
}

@Serializable
enum class AuthType {
    @SerialName("bearer") BEARER,
    @SerialName("x_api_key") X_API_KEY,
    @SerialName("goog_api_key") GOOG_API_KEY,
}

@Serializable
enum class RegistryStatus {
    @SerialName("verified") VERIFIED,
    @SerialName("unverified") UNVERIFIED,
    @SerialName("deprecated") DEPRECATED,
    @SerialName("disabled") DISABLED,
}

/** Как получить список моделей без генерации. NONE — безопасной read-only проверки нет. */
@Serializable
enum class DiscoveryStrategy {
    @SerialName("models_list") MODELS_LIST,
    @SerialName("none") NONE,
}

/** Дополнительное поле, которое мастер запрашивает у пользователя. */
object RequiredField {
    const val REGION = "region"
    const val BASE_URL = "base_url"
}

@Serializable
data class KeyFingerprint(
    val prefix: String,
    /** "high" — префикс принадлежит одному эмитенту; "ambiguous" — общий префикс (`sk-`). */
    val confidence: String = CONFIDENCE_HIGH,
) {
    companion object {
        const val CONFIDENCE_HIGH = "high"
        const val CONFIDENCE_AMBIGUOUS = "ambiguous"
    }
}

@Serializable
data class ProviderSpec(
    /** Стабильный id. Для 7 встроенных совпадает с `AiProvider.id`: так работает мост к старому хранилищу. */
    val id: String,
    val displayName: String,
    val kind: ProviderKind = ProviderKind.NATIVE,
    val aliases: List<String> = emptyList(),
    val fingerprints: List<KeyFingerprint> = emptyList(),
    val baseUrl: String = "",
    /** region -> baseUrl. Пользователь выбирает только из списка, свободного ввода нет. */
    val regions: Map<String, String> = emptyMap(),
    /** Источники (`https://host[:port]`), которым разрешено получать ключ. */
    val allowedOrigins: List<String> = emptyList(),
    val adapter: AdapterFamily = AdapterFamily.OPENAI_CHAT,
    val auth: AuthType = AuthType.BEARER,
    val chatPath: String = "/chat/completions",
    val modelsPath: String = "/models",
    val discovery: DiscoveryStrategy = DiscoveryStrategy.MODELS_LIST,
    val defaultModel: String? = null,
    val supportsVision: Boolean = false,
    val requiredFields: List<String> = emptyList(),
    val docs: String = "",
    val apiKeyUrl: String = "",
    val status: RegistryStatus = RegistryStatus.UNVERIFIED,
    val lastVerifiedAt: String? = null,
    /** Для LOCAL/CUSTOM: подсказка в поле адреса. */
    val baseUrlHint: String = "",
) {
    val isLocal: Boolean get() = kind == ProviderKind.LOCAL
    val needsBaseUrl: Boolean get() = RequiredField.BASE_URL in requiredFields
    val needsRegion: Boolean get() = RequiredField.REGION in requiredFields

    /** Ключ необязателен у локальных серверов. */
    val keyOptional: Boolean get() = isLocal

    /** Участвует ли запись в распознавании по отпечатку (не отключена и не устарела). */
    val detectable: Boolean get() = status == RegistryStatus.VERIFIED || status == RegistryStatus.UNVERIFIED

    /** Конфигурация эндпоинта для уже проверенного адреса [resolvedBaseUrl]. */
    fun endpointConfig(resolvedBaseUrl: String): EndpointConfig = EndpointConfig(
        baseUrl = resolvedBaseUrl.trimEnd('/'),
        chatPath = chatPath,
        modelsPath = modelsPath,
        authScheme = when (auth) {
            AuthType.BEARER -> AiAuthScheme.BEARER
            AuthType.X_API_KEY -> AiAuthScheme.X_API_KEY
            AuthType.GOOG_API_KEY -> AiAuthScheme.GOOG_API_KEY_HEADER
        },
        apiStyle = when (adapter) {
            AdapterFamily.OPENAI_CHAT -> AiApiStyle.OPENAI
            AdapterFamily.ANTHROPIC_MESSAGES -> AiApiStyle.ANTHROPIC
            AdapterFamily.GEMINI_NATIVE -> AiApiStyle.GEMINI
            AdapterFamily.COHERE_CHAT -> AiApiStyle.COHERE
        },
        defaultModel = defaultModel,
        supportsVision = supportsVision,
        keyOptional = keyOptional,
        label = displayName,
    )
}

@Serializable
data class ProviderRegistry(
    val schemaVersion: Int,
    val registryVersion: Int,
    val providers: List<ProviderSpec>,
) {
    fun byId(id: String?): ProviderSpec? = providers.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }

    companion object {
        /** Версия схемы, которую понимает это приложение. Выше — файл отвергается целиком. */
        const val SUPPORTED_SCHEMA = 1
    }
}
