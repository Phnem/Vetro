package com.example.myapplication.data.ai.byok

enum class FingerprintLevel {
    /** Один кандидат по сильной сигнатуре. Всё равно требует подтверждения адреса пользователем. */
    HIGH,

    /** Несколько кандидатов с общим префиксом: пользователь выбирает сам. */
    AMBIGUOUS,

    /** Отпечатка нет: полный список провайдеров и Custom URL. */
    UNKNOWN,
}

data class FingerprintResult(
    val level: FingerprintLevel,
    val candidates: List<ProviderSpec>,
    /** Префикс, по которому сработало правило (для отладки и тестов); сам ключ никуда не попадает. */
    val matchedPrefix: String?,
)

/**
 * Локальное распознавание эмитента по строке ключа. Без сети, без LLM.
 * Это эвристика, не доказательство принадлежности: ключ непрозрачен и не обязан нести имя эмитента.
 *
 * Правила: удаляются только внешние пробелы; побеждает самый длинный совпавший префикс
 * (`sk-ant-` раньше `sk-`); длина и алфавит как доказательство не используются.
 */
class KeyFingerprintEngine(
    private val providers: () -> List<ProviderSpec>,
) {
    fun classify(rawKey: String): FingerprintResult {
        val key = rawKey.trim()
        if (key.isEmpty()) return FingerprintResult(FingerprintLevel.UNKNOWN, emptyList(), null)

        data class Hit(val spec: ProviderSpec, val fingerprint: KeyFingerprint)

        val hits = providers().asSequence()
            .filter { it.detectable }
            .flatMap { spec -> spec.fingerprints.asSequence().map { Hit(spec, it) } }
            .filter { it.fingerprint.prefix.isNotEmpty() && key.startsWith(it.fingerprint.prefix) }
            .toList()
        if (hits.isEmpty()) return FingerprintResult(FingerprintLevel.UNKNOWN, emptyList(), null)

        val longest = hits.maxOf { it.fingerprint.prefix.length }
        val group = hits.filter { it.fingerprint.prefix.length == longest }
        val specs = group.map { it.spec }.distinctBy { it.id }
        val prefix = group.first().fingerprint.prefix
        val strong = specs.size == 1 && group.all { it.fingerprint.confidence == KeyFingerprint.CONFIDENCE_HIGH }
        return FingerprintResult(
            level = if (strong) FingerprintLevel.HIGH else FingerprintLevel.AMBIGUOUS,
            candidates = specs,
            matchedPrefix = prefix,
        )
    }
}
