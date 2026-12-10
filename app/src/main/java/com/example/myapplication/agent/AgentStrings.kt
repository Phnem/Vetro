package com.example.myapplication.agent

import com.example.myapplication.data.models.RatingScale
import com.phnem.vetro.R

/** Тема-карточка пустого чата: иконка, короткая подпись и вопрос, который она отправляет. */
internal class AgentTopic(val icon: Int, val label: String, val prompt: String)

internal class AgentStrings(private val ru: Boolean) {
    val title get() = text("ИИ-агент", "AI agent")
    val enable get() = text("Включить ИИ-агента", "Enable AI agent")
    val optIn get() = text("Доступ к чату в меню «Ещё»", "Access chat from the More menu")
    val noKey get() = text("Подключите ИИ в настройках: агент работает на вашем ключе.", "Connect AI in settings: the agent runs on your own key.")
    val loading get() = text("Проверяю доступ…", "Checking access…")
    val empty get() = text("Спросите о коллекции", "Ask about your collection")
    val prompt get() = text("Написать сообщение", "Write a message")
    val close get() = text("Закрыть", "Close")
    val send get() = text("Отправить", "Send")
    val searching get() = text("Ищу в каталоге…", "Searching the catalogue…")
    val thinking get() = text("Готовлю ответ…", "Preparing a reply…")
    val reject get() = text("Отклонить", "Reject")
    val attach get() = text("Прикрепить", "Attach")
    val attachTitle get() = text("Тайтл из коллекции", "Title from collection")
    val attachImage get() = text("Изображение", "Image")
    val attachFile get() = text("Текстовый файл", "Text file")
    val attachFailed get() = text("Не удалось прочитать вложение.", "Could not read the attachment.")
    val attachFull get() = text("Можно прикрепить не больше четырёх вложений, из них две картинки.", "Up to four attachments, two of them images.")
    val removeAttachment get() = text("Убрать вложение", "Remove attachment")
    val pickTitle get() = text("Выберите тайтл", "Choose a title")
    val pickTitleHint get() = text("Название в коллекции", "Title in your collection")
    val pickTitleEmpty get() = text("Ничего не найдено", "Nothing found")
    val deepThinking get() = text("Подумать глубже", "Think deeper")
    val deepThinkingCost get() = text("Дольше думает и тратит больше токенов вашего ключа", "Thinks longer and spends more of your key's tokens")
    val history get() = text("История", "History")
    val historyEmpty get() = text("Здесь появятся ваши разговоры", "Your conversations will appear here")
    val newChat get() = text("Новый чат", "New chat")
    val deleteChat get() = text("Удалить", "Delete")
    val quickTitle get() = text("Быстрый вопрос", "Quick question")
    val quickOpen get() = text("Быстрый вопрос ИИ", "Ask AI quickly")
    val quickClose get() = text("Закрыть быстрый вопрос", "Close quick question")
    val openFull get() = text("Открыть полный чат", "Open full chat")
    val back get() = text("Назад", "Back")
    val fullChat get() = text("Полный чат", "Full chat")
    val pickTitleAll get() = text("Все", "All")
    val pickTitleSearch get() = text("Поиск по коллекции", "Search your collection")
    val clearSearch get() = text("Очистить", "Clear")
    val quickHint get() = text("Короткий вопрос — короткий ответ", "A short question, a short answer")

    fun typeLabel(type: String) = when (type) {
        "anime" -> text("Аниме", "Anime")
        "movie" -> text("Фильм", "Movie")
        "tv" -> text("Сериал", "Series")
        "manga" -> text("Манга", "Manga")
        "book" -> text("Книга", "Book")
        else -> type
    }

    fun statusLabel(status: String?) = when (status) {
        "planned" -> text("В планах", "Planned")
        "watching" -> text("В процессе", "In progress")
        "completed" -> text("Завершено", "Completed")
        "dropped" -> text("Брошено", "Dropped")
        "on_hold" -> text("Отложено", "On hold")
        else -> null
    }

    fun counter(used: Int, max: Int) = "$used / $max"
    val greetingTop get() = text("Привет!", "Hello!")
    val greetingBottom get() = text("Чем помочь сегодня?", "How can I help you today?")

    /** Карточки тем пустого чата: тап отправляет [AgentTopic.prompt] как первый вопрос. */
    val topics get() = listOf(
        AgentTopic(R.drawable.ph_play_fill, text("В процессе", "In progress"), text("Что у меня сейчас в процессе?", "What am I watching now?")),
        AgentTopic(R.drawable.ph_scan, text("Найти тайтл", "Find a title"), text("Найди «Унесённых призраками»", "Find Spirited Away")),
        AgentTopic(R.drawable.ph_list_dashes, text("Дубли", "Duplicates"), text("Есть ли у меня дубли?", "Are there any duplicates?")),
        AgentTopic(R.drawable.ph_star, text("Лучшее", "Top rated"), text("Какие тайтлы я оценил выше всего?", "Which titles did I rate highest?")),
    )

    fun preferenceStatus(enabled: Boolean, status: AgentResult<AgentStatus>?): String = when {
        !enabled -> optIn
        status == null -> loading
        status is AgentResult.Failure -> problem(status.problem)
        status is AgentResult.Success && !status.value.entitled -> noKey
        status is AgentResult.Success && (status.value.skill ?: 0) < 2 -> problem(AgentProblem(AgentFailure.PROTOCOL))
        else -> optIn
    }

    fun change(change: AgentChange): String = when (change) {
        is AgentChange.Add -> text("Добавить в коллекцию · ${change.status.label(true)}", "Add to collection · ${change.status.label(false)}")
        is AgentChange.Status -> text("Новый статус · ${change.status.label(true)}", "New status · ${change.status.label(false)}")
        is AgentChange.Rating -> text("Новая оценка · ${RatingScale.format(change.rating)} / 10", "New rating · ${RatingScale.format(change.rating)} / 10")
        is AgentChange.Merge -> text("Эта запись останется. Прогресс дублей перенесётся. Будут удалены:", "Keep this entry and transfer progress. These duplicates will be removed:")
        is AgentChange.Delete -> text("Будут удалены вместе с прогрессом и оценками:", "These will be deleted together with their progress and ratings:")
    }

    fun confirm(change: AgentChange): String = when (change) {
        is AgentChange.Add -> text("Добавить", "Add")
        is AgentChange.Merge -> text("Объединить", "Merge")
        is AgentChange.Delete -> text("Удалить", "Delete")
        else -> text("Подтвердить", "Confirm")
    }

    fun outcome(outcome: AgentActionOutcome) = when (outcome) {
        AgentActionOutcome.CONFIRMED -> text("Готово", "Confirmed")
        AgentActionOutcome.REJECTED -> text("Отклонено", "Rejected")
        AgentActionOutcome.FAILED -> text("Не удалось применить", "Could not apply")
    }

    fun problem(problem: AgentProblem): String = when (problem.kind) {
        AgentFailure.NO_KEY -> noKey
        AgentFailure.FORBIDDEN -> text("Провайдер отклонил ключ. Проверьте его в настройках ИИ.", "The provider rejected the key. Check it in the AI settings.")
        AgentFailure.RATE_LIMIT -> problem.retryAfter?.let {
            text("Слишком часто. Попробуйте через $it с.", "Too many requests. Try again in $it s.")
        } ?: text("Слишком часто. Попробуйте чуть позже.", "Too many requests. Try again shortly.")
        AgentFailure.UNKNOWN_QUESTION -> text("Вопрос устарел. Отправьте его ещё раз.", "This question expired. Send it again.")
        AgentFailure.STEP_LIMIT -> text("Достигнут лимит шагов. Попробуйте разбить вопрос.", "Step limit reached. Try splitting your question.")
        AgentFailure.NETWORK -> text("Связь прервалась. Попробуйте ещё раз.", "Connection interrupted. Try again.")
        AgentFailure.PROTOCOL -> text("Модель ответила в неожиданном формате.", "The model replied in an unexpected format.")
        AgentFailure.SERVER -> text("Агент временно недоступен.", "The agent is temporarily unavailable.")
    }

    private fun text(russian: String, english: String) = if (ru) russian else english
}
