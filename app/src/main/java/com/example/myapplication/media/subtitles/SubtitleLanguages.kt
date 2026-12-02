package com.example.myapplication.media.subtitles

import java.util.Locale

/** Язык, на который переводятся сгенерированные субтитры: код ISO 639-1 и название по-русски. */
data class SubtitleLanguage(val code: String, val nameRu: String) {
    /** Название на языке интерфейса; английское берётся из данных локали. */
    fun label(ru: Boolean): String =
        if (ru) nameRu else Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).replaceFirstChar { it.uppercase() }
}

/** Языки перевода — таблица, которую задал автор приложения (по алфавиту русских названий). */
object SubtitleLanguages {
    val all: List<SubtitleLanguage> = listOf(
        "Албанский" to "sq", "Английский" to "en", "Арабский" to "ar", "Африкаанс" to "af",
        "Белорусский" to "be", "Бенгальский" to "bn", "Болгарский" to "bg", "Валлийский" to "cy",
        "Венгерский" to "hu", "Вьетнамский" to "vi", "Гаитянский" to "ht", "Галисийский" to "gl",
        "Греческий" to "el", "Грузинский" to "ka", "Гуджарати" to "gu", "Датский" to "da",
        "Иврит" to "he", "Индонезийский" to "id", "Ирландский" to "ga", "Исландский" to "is",
        "Испанский" to "es", "Итальянский" to "it", "Каннада" to "kn", "Каталанский" to "ca",
        "Китайский" to "zh", "Корейский" to "ko", "Латышский" to "lv", "Литовский" to "lt",
        "Македонский" to "mk", "Малайский" to "ms", "Мальтийский" to "mt", "Маратхи" to "mr",
        "Немецкий" to "de", "Нидерландский" to "nl", "Норвежский" to "no", "Персидский" to "fa",
        "Польский" to "pl", "Португальский" to "pt", "Румынский" to "ro", "Русский" to "ru",
        "Словацкий" to "sk", "Словенский" to "sl", "Суахили" to "sw", "Тагальский" to "tl",
        "Тайский" to "th", "Тамильский" to "ta", "Телугу" to "te", "Турецкий" to "tr",
        "Украинский" to "uk", "Урду" to "ur", "Финский" to "fi", "Французский" to "fr",
        "Хинди" to "hi", "Хорватский" to "hr", "Чешский" to "cs", "Шведский" to "sv",
        "Эсперанто" to "eo", "Эстонский" to "et", "Японский" to "ja",
    ).map { (name, code) -> SubtitleLanguage(code, name) }

    fun byCode(code: String?): SubtitleLanguage? = all.firstOrNull { it.code == code }
}
