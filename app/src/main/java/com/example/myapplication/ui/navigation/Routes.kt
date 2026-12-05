package com.example.myapplication.ui.navigation

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

/** Type-safe маршруты (Navigation Compose 2.8+). ID аниме — String. */
@Serializable
data object WelcomeRoute

@Serializable
data object HomeRoute

@Serializable
data class DetailsRoute(val animeId: String, val openEpisodes: Boolean = false)

/**
 * Страница аудиокниги у источника. Название и обложка едут в маршруте, чтобы hero был готов с
 * первого кадра перехода, пока детали грузятся. «DetailsRoute» в имени — не случайность:
 * [isDetailsDestination] даёт ей то же «вдавливание» главной, что у деталей аниме.
 */
@Serializable
data class BookDetailsRoute(val source: String, val key: String, val title: String, val cover: String? = null)

/**
 * «Детали из поиска»: страница тайтла до записи в коллекцию.
 * В маршруте только ключ из `SearchDetailsHolder`. «DetailsRoute» в имени — не случайность:
 * [isDetailsDestination] даёт ей то же «вдавливание» главной, что у деталей аниме.
 */
@Serializable
data class SearchDetailsRoute(val key: String)

/**
 * Полный чат с ИИ-агентом: отдельное окно, как детали. [resumeId] — сохранённый разговор, который надо продолжить
 * (быстрый вопрос с главной переходит сюда с ним). «DetailsRoute» в имени — не случайность: [isDetailsDestination] даёт
 * главной то же «вдавливание» и ту же анимацию «назад», что у деталей аниме.
 */
@Serializable
data class AgentDetailsRoute(val resumeId: String? = null)

@Serializable
data class AddEditRoute(val animeId: String? = null)

@Serializable
data object SettingsRoute

@Serializable
data object InspectRoute

/** Второй шаг после входа: предложение входа по биометрии, см. `ui/login`. */
@Serializable
data object BiometricOfferRoute

/**
 * Граф дошёл до основного экрана и на него можно push'ить [DetailsRoute]
 * (тап по пушу о новой серии). На логине навигация ещё бессмысленна; сплэш — не маршрут,
 * его ждёт вызывающий (StartupSplashState.visible).
 */
fun NavDestination?.isDeepLinkReady(): Boolean {
    val route = this?.route ?: return false
    return !route.contains("WelcomeRoute") && !route.contains("BiometricOfferRoute")
}

/** Определяет, что destination — [DetailsRoute] (для эффекта «вдавливания» Home под деталями). */
fun NavDestination?.isDetailsDestination(): Boolean {
    val route = this?.route ?: return false
    return route.contains("DetailsRoute")
}

/**
 * Экран, который в рабочей области открывается модально из меню ТТМ: «Кадр» и добавление
 * нового тайтла.
 *
 * У обоих корень — shared-bounds морф. В старом доке пара — иконка раздела, в рабочей области —
 * гнездо «Ещё», из которого открыто меню (см. WorkspaceDock); переход маршрута здесь отвечает
 * только за то, что лежит вне морфа. Редактирование существующего тайтла сюда не входит: оно
 * морфит из карточки, и пара у него своя.
 */
fun NavBackStackEntry.isWorkspaceModal(): Boolean {
    val route = destination.route ?: return false
    if (route.contains("InspectRoute")) return true
    return route.contains("AddEditRoute") && toRoute<AddEditRoute>().animeId == null
}
