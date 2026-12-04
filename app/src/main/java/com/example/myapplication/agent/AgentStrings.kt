package com.example.myapplication.agent

import com.example.myapplication.data.models.RatingScale

internal class AgentStrings(private val ru: Boolean) {
    val title get() = text("ИИ-агент", "AI agent")
    val enable get() = text("Включить ИИ-агента", "Enable AI agent")
    val optIn get() = text("Доступ к чату в меню «Ещё»", "Access chat from the More menu")
    val disabled get() = text("Сервис ИИ-агента пока выключен.", "The AI agent service is currently disabled.")
    val subscription get() = text("Для ИИ-агента нужна подписка Pro или Ultra.", "The AI agent requires Pro or Ultra.")
    val loading get() = text("Проверяю доступ…", "Checking access…")
    val empty get() = text("Спросите о коллекции", "Ask about your collection")
    val prompt get() = text("Написать сообщение", "Write a message")
    val close get() = text("Закрыть", "Close")
    val send get() = text("Отправить", "Send")
    val searching get() = text("Ищу в каталоге…", "Searching the catalogue…")
    val thinking get() = text("Готовлю ответ…", "Preparing a reply…")
    val reject get() = text("Отклонить", "Reject")
    val examples get() = listOf(
        text("Что у меня сейчас в процессе?", "What am I watching now?"),
        text("Найди «Унесённых призраками»", "Find Spirited Away"),
        text("Есть ли у меня дубли?", "Are there any duplicates?"),
    )

    fun quota(value: AgentQuota): String {
        val left = (value.limit - value.used).coerceAtLeast(0)
        return text("Осталось $left из ${value.limit}", "$left of ${value.limit} left")
    }

    fun preferenceStatus(enabled: Boolean, status: AgentResult<AgentStatus>?): String = when {
        !enabled -> optIn
        status == null -> loading
        status is AgentResult.Failure -> problem(status.problem)
        status is AgentResult.Success && !status.value.enabled -> disabled
        status is AgentResult.Success && !status.value.entitled -> subscription
        status is AgentResult.Success && (status.value.skill ?: 0) < 2 -> problem(AgentProblem(AgentFailure.PROTOCOL))
        else -> optIn
    }

    fun change(change: AgentChange): String = when (change) {
        is AgentChange.Add -> text("Добавить в коллекцию · ${change.status.label(true)}", "Add to collection · ${change.status.label(false)}")
        is AgentChange.Status -> text("Новый статус · ${change.status.label(true)}", "New status · ${change.status.label(false)}")
        is AgentChange.Rating -> text("Новая оценка · ${RatingScale.format(change.rating)} / 10", "New rating · ${RatingScale.format(change.rating)} / 10")
        is AgentChange.Merge -> text("Эта запись останется. Прогресс дублей перенесётся. Будут удалены:", "Keep this entry and transfer progress. These duplicates will be removed:")
    }

    fun confirm(change: AgentChange): String = when (change) {
        is AgentChange.Add -> text("Добавить", "Add")
        is AgentChange.Merge -> text("Объединить", "Merge")
        else -> text("Подтвердить", "Confirm")
    }

    fun outcome(outcome: AgentActionOutcome) = when (outcome) {
        AgentActionOutcome.CONFIRMED -> text("Готово", "Confirmed")
        AgentActionOutcome.REJECTED -> text("Отклонено", "Rejected")
        AgentActionOutcome.FAILED -> text("Не удалось применить", "Could not apply")
    }

    fun problem(problem: AgentProblem): String = when (problem.kind) {
        AgentFailure.SUBSCRIPTION -> subscription
        AgentFailure.DISABLED -> disabled
        AgentFailure.SIGN_IN -> text("Не удалось подтвердить установку.", "Could not verify this installation.")
        AgentFailure.FORBIDDEN -> text("Этот ключ не даёт доступа к агенту.", "This key cannot access the agent.")
        AgentFailure.QUOTA -> {
            val used = problem.used
            val limit = problem.limit
            if (used != null && limit != null) text("Месячный лимит исчерпан ($used из $limit).", "Monthly limit reached ($used of $limit).")
            else text("Месячный лимит исчерпан.", "Monthly limit reached.")
        }
        AgentFailure.RATE_LIMIT -> problem.retryAfter?.let {
            text("Слишком часто. Попробуйте через $it с.", "Too many requests. Try again in $it s.")
        } ?: text("Слишком часто. Попробуйте чуть позже.", "Too many requests. Try again shortly.")
        AgentFailure.BUSY -> problem.retryAfter?.let {
            text("Агент сейчас занят. Попробуйте через $it с.", "The agent is busy. Try again in $it s.")
        } ?: text("Агент сейчас занят.", "The agent is busy.")
        AgentFailure.TOO_LARGE -> text("Сообщение слишком большое.", "The message is too large.")
        AgentFailure.UNKNOWN_QUESTION -> text("Вопрос устарел. Отправьте его ещё раз.", "This question expired. Send it again.")
        AgentFailure.STEP_LIMIT -> text("Достигнут лимит шагов. Попробуйте разбить вопрос.", "Step limit reached. Try splitting your question.")
        AgentFailure.NETWORK -> text("Связь прервалась. Попробуйте ещё раз.", "Connection interrupted. Try again.")
        AgentFailure.PROTOCOL -> text("Версия сервиса несовместима с приложением.", "This service version is incompatible with the app.")
        AgentFailure.SERVER -> text("Агент временно недоступен.", "The agent is temporarily unavailable.")
    }

    private fun text(russian: String, english: String) = if (ru) russian else english
}
