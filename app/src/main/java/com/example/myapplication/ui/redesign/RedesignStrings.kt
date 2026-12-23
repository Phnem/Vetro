package com.example.myapplication.ui.redesign

/** Подписи нового дизайна. Отдельно от UiStrings: у того предел полей, за которым падает release. */
class RedesignStrings(private val ru: Boolean) {
    val all get() = if (ru) "Все" else "All"
    val games get() = if (ru) "Игры" else "Games"
    val continueTitle get() = if (ru) "Продолжить" else "Continue"
    val edit get() = if (ru) "Изменить" else "Edit"
    val save get() = if (ru) "Сохранить" else "Save"
    val scores get() = if (ru) "Оценки" else "Scores"
    val about get() = if (ru) "О тайтле" else "About"
    val description get() = if (ru) "Описание" else "Description"
    val seasons get() = if (ru) "Сезоны" else "Seasons"
    val genres get() = if (ru) "Жанры" else "Genres"
    val rating get() = if (ru) "Рейтинг" else "Rating"
    val dates get() = if (ru) "Даты" else "Dates"
    val auto get() = if (ru) "Авто" else "Auto"
    val status get() = if (ru) "Статус" else "Status"
    val watch get() = if (ru) "Смотреть" else "Watch"
    val read get() = if (ru) "Читать" else "Read"
    val download get() = if (ru) "Скачать" else "Download"
    val more get() = if (ru) "Подробнее" else "Show more"
    val less get() = if (ru) "Свернуть" else "Show less"
    val addFavorite get() = if (ru) "В избранное" else "Add to favorites"
    val removeFavorite get() = if (ru) "Убрать из избранного" else "Remove from favorites"
    val alerts get() = if (ru) "Уведомления" else "Alerts"
    val alertsOn get() = if (ru) "Уведомления включены" else "Notifications on"
    val alertsOff get() = if (ru) "Уведомления выключены" else "Notifications off"
    val loadFailed get() = if (ru) "Не удалось загрузить" else "Could not load details"
    val noDescription
        get() = if (ru) {
            "Описание недоступно. Добавьте английское название или привяжите MAL/AniList id для более точной загрузки."
        } else {
            "Description unavailable. Add an English title or link a MAL/AniList id for accurate loading."
        }

    /** Вторая строка шапки: «128 тайтлов, 4 выходят сейчас». */
    fun collectionStatus(total: Int, airing: Int): String = when {
        total == 0 -> if (ru) "Пока пусто" else "Nothing here yet"
        airing == 0 -> titles(total)
        ru -> "${titles(total)}, $airing ${plural(airing, "выходит", "выходят", "выходят")} сейчас"
        else -> "${titles(total)}, $airing airing now"
    }

    fun titles(n: Int): String =
        if (ru) "$n ${plural(n, "тайтл", "тайтла", "тайтлов")}" else if (n == 1) "1 title" else "$n titles"

    fun episodes(n: Int): String = if (ru) "$n эп." else "$n ep."

    /** «S2 · 6 из 12» — прогресс внутри сезона; у манги — главы. */
    fun progress(season: Int?, done: Int, total: Int?, chapters: Boolean): String = buildString {
        if (season != null) append("S").append(season).append(" · ")
        append(done)
        if (total != null) append(if (ru) " из " else " of ").append(total)
        append(if (chapters) (if (ru) " гл." else " ch.") else (if (ru) " эп." else " ep."))
    }

    fun minutesLeft(minutes: Long): String = if (ru) "Осталось $minutes мин" else "$minutes min left"

    companion object {
        internal fun plural(n: Int, one: String, few: String, many: String): String {
            val mod100 = n % 100
            val mod10 = n % 10
            return when {
                mod100 in 11..14 -> many
                mod10 == 1 -> one
                mod10 in 2..4 -> few
                else -> many
            }
        }
    }
}
