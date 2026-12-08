package com.example.myapplication.subscription

import com.example.myapplication.audiobooks.catalog.access.CatalogAccess
import com.example.myapplication.media.subtitles.cloud.CloudStatus
import com.example.myapplication.media.subtitles.cloud.CloudSubtitleApi
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Покупка подписки Pro/Ultra идёт на сайте (tools/books-billing/README.md, «Подписка приложения пакетами»): приложение лишь открывает страницу
 * и отдаёт ей токен установки. Токен лежит после `#`: фрагмент не уходит на сервер и не попадает в логи, сайт читает его из `location.hash`
 * и сразу стирает из адреса.
 */
object SubscriptionSite {
    const val PAGE = "https://vetrostudio.bid/subscription.html"

    /** Токен установки без символов, которые сайт не разберёт, — `va_<payload>.<подпись>` из url-safe алфавита. */
    private val TOKEN = Regex("^va_[A-Za-z0-9_.-]{8,}$")

    /** Адрес страницы покупки с токеном; null, если токена нет или он не похож на токен установки (тогда страницу не открываем). */
    fun url(token: String?): String? {
        val value = token?.trim().orEmpty()
        if (!TOKEN.matches(value)) return null
        return "$PAGE#token=" + URLEncoder.encode(value, "UTF-8")
    }
}

/** Всё, что нужно строке «Подписка» в настройках: статус прав и адрес покупки. */
class SubscriptionEntry(private val access: CatalogAccess, private val api: CloudSubtitleApi) {
    suspend fun status(): CloudStatus = api.status()

    /** Блокирующий вызов токена уходит с главного потока; null — токена нет (нет аттестации, сети или сервер отказал). */
    suspend fun checkoutUrl(): String? = SubscriptionSite.url(withContext(Dispatchers.IO) { access.token() })
}

class SubscriptionStrings(private val ru: Boolean) {
    val title get() = text("Подписка Vetro", "Vetro subscription")

    // Карточка сверху настроек (ui/settings/SubscriptionCard.kt).
    val cardLabel get() = text("Текущий план", "Current plan")
    val upgrade get() = text("Улучшить", "Upgrade")
    val renew get() = text("Продлить", "Renew")

    /** Имя плана: у подписчика — его тариф, у остальных (в том числе пока ответ не пришёл) — Free. */
    fun planTitle(status: CloudStatus?): String = if (status is CloudStatus.Entitled) planName(status.plan) else "Free"

    /** [status] == null — ответ ещё не пришёл; [tokenFailed] — последнее нажатие не смогло подтвердить установку. */
    fun subtitle(status: CloudStatus?, tokenFailed: Boolean): String = when {
        tokenFailed -> text("Не удалось подтвердить установку. Попробуйте позже", "Couldn't verify this install. Try again later")
        status == null -> text("Перевод субтитров ИИ и ИИ-агент", "AI subtitle translation and AI agent")
        status is CloudStatus.Entitled -> text("Активна: ${planName(status.plan)}. Продлить или сменить", "Active: ${planName(status.plan)}. Renew or change")
        status is CloudStatus.NotEntitled -> text("Pro и Ultra: перевод субтитров и ИИ-агент", "Pro and Ultra: subtitle translation and AI agent")
        status is CloudStatus.Disabled -> text("Подписка скоро запустится", "Subscription is coming soon")
        else -> text("Нет связи с сервером", "Can't reach the server")
    }

    private fun planName(plan: String): String = plan.replaceFirstChar { it.uppercase() }.ifBlank { "Pro" }

    private fun text(ruText: String, enText: String) = if (ru) ruText else enText
}
