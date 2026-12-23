package com.example.myapplication.ui.redesign

/** Подписи нового дизайна. Отдельно от UiStrings: у того предел полей, за которым падает release. */
class RedesignStrings(private val ru: Boolean) {
    val all get() = if (ru) "Все" else "All"
    val games get() = if (ru) "Игры" else "Games"
    val continueTitle get() = if (ru) "Продолжить" else "Continue"
    val edit get() = if (ru) "Изменить" else "Edit"

    /** Вторая строка шапки: «128 тайтлов, 4 выходят сейчас». */
    fun collectionStatus(total: Int, airing: Int): String = when {
        total == 0 -> if (ru) "Пока пусто" else "Nothing here yet"
        airing == 0 -> titles(total)
        ru -> "${titles(total)}, $airing ${plural(airing, "выходит", "выходят", "выходят")} сейчас"
        else -> "${titles(total)}, $airing airing now"
    }

    fun titles(n: Int): String =
        if (ru) "$n ${plural(n, "тайтл", "тайтла", "тайтлов")}" else if (n == 1) "1 title" else "$n titles"

    /** «S2 · 6 из 12» — прогресс внутри сезона; у манги — главы. */
    fun progress(season: Int?, done: Int, total: Int?, chapters: Boolean): String = buildString {
        if (season != null) append("S").append(season).append(" · ")
        append(done)
        if (total != null) append(if (ru) " из " else " of ").append(total)
        append(if (chapters) (if (ru) " гл." else " ch.") else (if (ru) " эп." else " ep."))
    }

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
