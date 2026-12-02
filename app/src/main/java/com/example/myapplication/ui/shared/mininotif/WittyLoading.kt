package com.example.myapplication.ui.shared.mininotif

/**
 * Фразы острова, пока серия ищет поток («witty loading messages»). Идут по кругу, меняются каждые
 * [IntervalMillis]; многоточие в конце рисует сам остров волной точек, поэтому здесь его нет.
 * Отдельным файлом, а не в UiStrings: у того на счету каждое поле (лимит 255 параметров).
 */
object WittyLoading {
    const val IntervalMillis: Long = 2000L

    private val ru = listOf(
        "Листаем каталоги",
        "Тянем кадры",
        "Проверяем озвучки",
        "Греем плеер",
        "Ловим поток",
        "Сверимся с расписанием",
    )

    private val en = listOf(
        "Browsing the catalogs",
        "Pulling the frames",
        "Checking the dubs",
        "Warming up the player",
        "Catching the stream",
        "Checking the schedule",
    )

    /** Фраза номер [index] по кругу, без многоточия. */
    fun phrase(index: Int, russian: Boolean): String {
        val list = if (russian) ru else en
        return list[Math.floorMod(index, list.size)]
    }
}
