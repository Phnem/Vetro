package com.example.myapplication.data.local

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

object DevPreferencesKeys {

    /** Разовая проверка записей, привязанных к чужому тайтлу (см. RepairAnimeDbUseCase.auditForeignMatches). */
    val FOREIGN_MATCH_AUDIT_DONE = booleanPreferencesKey("foreign_match_audit_v1_done")

    /** Фоновый скан нашёл > порога пропусков → показать незакрываемый диалог при открытии настроек. */
    val PENDING_FULL_ENRICHMENT_PROMPT = booleanPreferencesKey("pending_full_enrichment_prompt")
    val PENDING_FULL_ENRICHMENT_GAP_COUNT = intPreferencesKey("pending_full_enrichment_gap_count")

    /**
     * Зеркало домена jut.su: основной домен периодически блокируют, и тогда весь источник нужно
     * переключить на альтернативный хост без пересборки. Пусто/отсутствие ключа = дефолтный
     * «https://jut.su». Значение нормализуется в
     * [com.example.myapplication.media.source.JutSuSource], так что сюда можно писать сырой ввод.
     */
    val JUTSU_MIRROR_DOMAIN = stringPreferencesKey("jutsu_mirror_domain")

    /**
     * Экспериментальные карточки коллекции: обложка на всю карточку, текст поверх затемнения.
     * Отсутствие ключа = ВЫКЛ (классическая карточка с постером сбоку).
     */
    val FULL_BLEED_CARDS = booleanPreferencesKey("dev_full_bleed_cards")

    /**
     * Второй дизайн (пакет `ui/design`, `DesignSwitch`). Отсутствие ключа = ВЫКЛ: новый вид никому не включается
     * сам. Ключ новый, потому что под прежним `dev_new_design` у всех записано «включено».
     */
    val NEXT_DESIGN = booleanPreferencesKey("dev_next_design")

    /** Избранные в горизонтальной ленте над коллекцией. Отсутствие ключа = ВЫКЛ. */
    val EXPERIMENTAL_GRID = booleanPreferencesKey("dev_experimental_grid")

    /** Объёмные книги на полках (Android 10+). Отсутствие ключа = ВКЛ. */
    val NEW_BOOKS = booleanPreferencesKey("dev_new_books")

    /**
     * Старая заставка старта («переливание»: волна и слово шрифтом Asgrike) вместо анимации логотипа,
     * где «Vetro» схлопывается в знак. Отсутствие ключа = ВЫКЛ, то есть идёт новая. См. `ui/splash/LogoSplash.kt`.
     */
    val LEGACY_SPLASH = booleanPreferencesKey("dev_legacy_splash")

    /**
     * versionCode, с которым заставка последний раз стартовала. Совпадает с текущим — это повторный
     * запуск той же сборки, и заставка идёт вдвое быстрее; нет ключа или другая сборка — первый
     * запуск после установки или обновления, заставка целиком. См. `ui/navigation/StartupSplash.kt`.
     */
    val SPLASH_SEEN_VERSION = intPreferencesKey("splash_seen_version_code")

    /**
     * Альфа-канал обновлений: теги `-Alpha` приходят апдейтами как остальные версии. Отсутствие ключа = ВЫКЛ
     * (альфы игнорируются, см. `AppReleaseVersionComparer`).
     */
    val ALPHA_UPDATES = booleanPreferencesKey("dev_alpha_updates")

    /**
     * Целочисленные ключи удалённых настроек. v3.8.2: оттенок чёрного фона (0..3) больше не выбирается,
     * фон тёмной темы всегда #141211.
     */
    val RETIRED_INT_FLAGS = listOf(
        intPreferencesKey("dev_black_shade"),
    )

    /** Ключи удалённых настроек — стираются из файла настроек при старте. */
    val RETIRED_UI_FLAGS = listOf(
        // v3.8.2: остров всегда чёрный, с адаптивной окантовкой; переключатель AMOLED убран.
        booleanPreferencesKey("dev_island_amoled"),
        // v3.8.4: мини-плеер книг «остров вокруг камеры» убран (статус-бар не отдаёт приложению касания).
        booleanPreferencesKey("dev_book_island_player"),
        booleanPreferencesKey("dev_collection_labs"),
        booleanPreferencesKey("dev_select_dock_navigation"),
        booleanPreferencesKey("dev_glass_capsule_dock"),
        booleanPreferencesKey("dev_staged_sheet_motion"),
        // v3.3.5: промо V3.3.3, флаг старого медиа-движка и метка дубляжа — код, читавший их, удалён.
        booleanPreferencesKey("temp_player_promo_v333_dismissed"),
        booleanPreferencesKey("use_native_media_engine"),
        booleanPreferencesKey("title_dubbing_ever_enabled"),
        // v3.3.8: переключатель «Обновления через GitHub» убран, режим решает подпись приложения.
        booleanPreferencesKey("dev_github_updates_enabled"),
        // v3.4.3: новый вид bottom sheet стал постоянным, dev-переключатель убран.
        booleanPreferencesKey("dev_sheet_style_test"),
        // v3.6.5: переключатель ни на что не влиял после постоянного матового стекла.
        booleanPreferencesKey("dev_adaptive_glass_scroll"),
        // v3.7.2: мини-уведомления и «динамический остров» стали обычным видом уведомлений.
        booleanPreferencesKey("dev_mini_notif"),
        booleanPreferencesKey("dev_mini_notif_island"),
        // Эксперимент «ползунки как чипы» отменён.
        booleanPreferencesKey("dev_slider_band_style"),
        // v3.4.6: тумблер фонового обогащения убран, оно работает всегда; выключенное раньше — стирается.
        booleanPreferencesKey("live_maintenance_enabled"),
        // v3.4.9: новый интерфейс и анимация «назад» влиты в основу, их dev-переключатели убраны.
        booleanPreferencesKey("dev_legacy_ui"),
        booleanPreferencesKey("dev_extera_back"),
        // v3.7: «Детали из поиска» и новые книжные полки включены всегда, переключатели убраны.
        booleanPreferencesKey("dev_search_details_preview"),
        booleanPreferencesKey("dev_new_shelves"),
        // v3.8.14: дизайн из `ui/redesign` стал постоянным, его переключатель занял второй дизайн (NEXT_DESIGN).
        booleanPreferencesKey("dev_new_design"),
    )
}
