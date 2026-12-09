package com.example.myapplication.data.ai.byok

import kotlinx.serialization.Serializable

/** Нет данных = [UNKNOWN], а не «нет». Публичный каталог не доказывает доступ к модели. */
enum class Cap { YES, NO, UNKNOWN }

enum class Modality { TEXT, IMAGE, AUDIO, VIDEO, FILE }

data class ModelCapabilities(
    val chat: Cap = Cap.UNKNOWN,
    val streaming: Cap = Cap.UNKNOWN,
    val tools: Cap = Cap.UNKNOWN,
    val vision: Cap = Cap.UNKNOWN,
    val reasoning: Cap = Cap.UNKNOWN,
    val structuredOutput: Cap = Cap.UNKNOWN,
    val embeddings: Cap = Cap.UNKNOWN,
)

/** Цена как её отдаёт провайдер. Это справка, а не баланс и не счёт. */
data class ModelPricing(
    val currency: String,
    val unit: String,
    val input: Double?,
    val output: Double?,
)

data class ModelInfo(
    /** Оригинальный идентификатор, как его ждёт API. Не нормализуется. */
    val id: String,
    val name: String,
    val developer: String?,
    /** null = провайдер не сообщил. */
    val inputModalities: Set<Modality>?,
    val contextWindow: Int?,
    val maxOutput: Int?,
    val capabilities: ModelCapabilities,
    val pricing: ModelPricing?,
    /** Откуда сведения: список провайдера для этого подключения. */
    val source: String = SOURCE_PROVIDER_LIST,
) {
    /** Годится ли модель для чата: всё, что явно не отмечено как нечатовое (эмбеддинги и т. п.). */
    val isChatCandidate: Boolean get() = capabilities.chat != Cap.NO

    companion object {
        const val SOURCE_PROVIDER_LIST = "provider_list"
    }
}

data class ModelPage(val models: List<ModelInfo>, val nextToken: String?)

enum class UnreachableReason { DNS, TLS, TIMEOUT, OFFLINE, OTHER }

/**
 * Итог read-only проверки подключения. Статусы не сводятся к «ключ плохой»:
 * 403 и 429 не доказывают недействительность, а 5xx и сеть — временные.
 */
sealed interface ProbeOutcome {
    /** 2xx на авторизованный read-only запрос. */
    data object Valid : ProbeOutcome

    /** 401: ключ не принят. */
    data object Rejected : ProbeOutcome

    /** 403: ключ мог быть принят, но не хватает прав, или регион, или баланс. */
    data object Restricted : ProbeOutcome

    /** 404: неверный адрес, версия API или путь. */
    data object NotFound : ProbeOutcome

    /** 429: лимит или квота. Ключ, скорее всего, действителен. */
    data class RateLimited(val retryAfterMs: Long) : ProbeOutcome

    data class ServerError(val code: Int) : ProbeOutcome

    /** 3xx: редиректы с ключом запрещены. */
    data object Redirected : ProbeOutcome

    data class Unreachable(val reason: UnreachableReason) : ProbeOutcome

    /** Безопасного запроса без генерации нет: статус остаётся UNVERIFIED до теста с согласия. */
    data object Unverifiable : ProbeOutcome

    data class Other(val code: Int) : ProbeOutcome

    val isValid: Boolean get() = this is Valid

    /** Можно ли предложить «сохранить без проверки»: ошибка не доказывает, что ключ плохой. */
    val allowsSaveUnverified: Boolean
        get() = this is Restricted || this is RateLimited || this is ServerError ||
            this is Unreachable || this is Unverifiable
}

@Serializable
enum class ProfileState { VERIFIED, UNVERIFIED }

/**
 * Несекретная часть подключения. Сам ключ хранится отдельно, по [id], и в этот объект не попадает.
 * У одного провайдера может быть несколько подключений.
 */
@Serializable
data class ConnectionProfile(
    val id: String,
    val providerId: String,
    val label: String,
    /** Проверенный адрес назначения ключа. Менять его без нового согласия нельзя. */
    val baseUrl: String,
    val region: String? = null,
    val local: Boolean = false,
    val state: ProfileState = ProfileState.UNVERIFIED,
    val createdAt: Long,
    val validatedAt: Long? = null,
    val selectedModel: String? = null,
    val selectedModelVision: Boolean = false,
)
