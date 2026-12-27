package com.example.myapplication.audiobooks.narration

/**
 * Где синтезируется речь. [maxChunkChars] — сколько текста уходит одним запросом: у HeyGen предел 10 000,
 * но кусок поменьше дешевле повторить после обрыва.
 *
 * VETRO-TAIL[narration-engines]: новый провайдер с TTS = значение здесь, ветка в [NarrationTtsClient]
 * и распознавание ключа в [NarrationManager].
 */
enum class NarrationEngine(val model: String, val maxChunkChars: Int) {
    GEMINI("gemini-3.8-flash-tts", 3_000),
    OPENROUTER("heygen/heygen-voice-1-turbo", 4_000),

    /** Vetro Mind на ПК пользователя. Куски короткие: локальная модель читает по предложению-два. */
    PC("Qwen3-TTS-12Hz-1.7B-Base", 350),
}

/** Голос из каталога провайдера. */
data class NarrationVoice(val id: String, val engine: NarrationEngine, val name: String, val male: Boolean)

/**
 * Только встроенные голоса провайдеров: клонирование живого чтеца без его согласия не подключаем.
 *
 * VETRO-TAIL[narration-voices]: свой голос (синтетический или записанный с разрешения) = профиль здесь
 * плюс референс в `input_references` у OpenRouter или replication у Gemini.
 */
object NarrationVoices {
    val all: List<NarrationVoice> = listOf(
        NarrationVoice("Charon", NarrationEngine.GEMINI, "Charon", male = true),
        NarrationVoice("Sadaltager", NarrationEngine.GEMINI, "Sadaltager", male = true),
        NarrationVoice("Sulafat", NarrationEngine.GEMINI, "Sulafat", male = false),
        NarrationVoice("Kore", NarrationEngine.GEMINI, "Kore", male = false),
        NarrationVoice("vincent", NarrationEngine.OPENROUTER, "Vincent", male = true),
        NarrationVoice("gareth", NarrationEngine.OPENROUTER, "Gareth", male = true),
        NarrationVoice("bram", NarrationEngine.OPENROUTER, "Bram", male = true),
        NarrationVoice("nadine", NarrationEngine.OPENROUTER, "Nadine", male = false),
    )

    fun of(engine: NarrationEngine): List<NarrationVoice> = all.filter { it.engine == engine }
}

/** Прикидки до запуска. Цены Gemini — действующие с 1 января 2027. */
object NarrationEstimate {
    private const val CHARS_PER_AUDIO_SECOND = 14.0

    fun audioSeconds(chars: Int): Long = (chars / CHARS_PER_AUDIO_SECOND).toLong()

    fun costUsd(engine: NarrationEngine, chars: Int): Double = when (engine) {
        // $4 за миллион символов.
        NarrationEngine.OPENROUTER -> chars * 4.0 / 1_000_000
        // Аудио: 25 токенов в секунду по $18 за миллион; текст: ~4 символа на токен по $1.
        NarrationEngine.GEMINI -> audioSeconds(chars) * 25 * 18.0 / 1_000_000 + chars / 4 * 1.0 / 1_000_000
        NarrationEngine.PC -> 0.0
    }

    /** Время обработки до первых замеров; дальше считается по факту. */
    fun processingSeconds(engine: NarrationEngine, chars: Int): Long = when (engine) {
        NarrationEngine.OPENROUTER -> audioSeconds(chars) * 8 / 60
        NarrationEngine.GEMINI -> audioSeconds(chars) / 5
        // Зависит от видеокарты; настоящую оценку пришлёт ПК после замера.
        NarrationEngine.PC -> audioSeconds(chars) / 2
    }
}
