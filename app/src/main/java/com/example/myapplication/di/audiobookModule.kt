package com.example.myapplication.di

import com.example.myapplication.audiobooks.AudiobookFeatureGate
import com.example.myapplication.audiobooks.data.AudiobookRepository
import com.example.myapplication.audiobooks.data.BooksCatalog
import com.example.myapplication.audiobooks.data.CachedShelf
import com.example.myapplication.audiobooks.data.NarrationChain
import com.example.myapplication.audiobooks.playback.AudiobookLauncher
import com.example.myapplication.audiobooks.ui.AudiobookPlayerState
import com.example.myapplication.audiobooks.ui.home.BooksHomeViewModel
import com.example.myapplication.audiobooks.ui.details.BookDetailsViewModel
import com.example.myapplication.data.local.JsonMapFileStore
import android.content.Context
import java.io.File
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import com.example.myapplication.audiobooks.data.local.LocalFolderSource
import com.example.myapplication.audiobooks.data.remote.Aknigi24Source
import com.example.myapplication.audiobooks.data.remote.AudioknigaOneSource
import com.example.myapplication.audiobooks.data.remote.InternetArchiveSource
import com.example.myapplication.audiobooks.data.remote.SubsonicSource
import com.example.myapplication.audiobooks.data.remote.AudiobookshelfSource
import com.example.myapplication.audiobooks.data.remote.IpaudioWpSource
import com.example.myapplication.audiobooks.data.remote.IzibSource
import com.example.myapplication.audiobooks.data.remote.RealAudiobooksSource
import com.example.myapplication.audiobooks.torrent.AudioBookBaySource
import com.example.myapplication.audiobooks.torrent.AudiobooSource
import com.example.myapplication.audiobooks.torrent.PirateBaySource
import com.example.myapplication.audiobooks.torrent.RutorSource
import com.example.myapplication.audiobooks.torrent.TorrentEngine
import com.example.myapplication.audiobooks.data.remote.AudioknigiFunSource
import com.example.myapplication.audiobooks.data.remote.BazaKnigSource
import com.example.myapplication.audiobooks.data.remote.KnigavuheSource
import com.example.myapplication.audiobooks.data.remote.SlushatKnigiSource
import com.example.myapplication.audiobooks.data.remote.YaknigaSource
import com.example.myapplication.audiobooks.data.remote.web.SourceHttp
import com.example.myapplication.audiobooks.domain.source.AudiobookSearch
import okhttp3.OkHttpClient
import com.example.myapplication.audiobooks.data.remote.KnigavuheMetadata
import com.example.myapplication.audiobooks.domain.source.AudiobookSource
import com.example.myapplication.audiobooks.domain.source.ManifestResolver
import com.example.myapplication.audiobooks.domain.source.ManifestSource
import com.example.myapplication.network.TokenBucketRateLimiter
import com.phnem.vetro.BuildConfig
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

/** Audiobook registrations live here as the feature is built ticket by ticket. */
val audiobookModule = module {
    single { AudiobookFeatureGate(enabled = BuildConfig.AUDIOBOOKS_ENABLED) }
    single { LocalFolderSource(get()) }
    single { TorrentEngine(androidContext()) }
    single { com.example.myapplication.audiobooks.data.AudiobookMarkerStore(get()) }
    single { KnigavuheMetadata(get(), TokenBucketRateLimiter(maxTokens = 2.0, refillTokensPerSecond = 1.0)) }
    // Все онлайн-источники одним списком — он же приоритет для витрины, озвучек и цепочки запасных:
    // сперва стабильные прямые ссылки с длинами глав, затем подписанные ссылки и сайты без длин,
    // английские — после русских. Лимит на хост — вежливые 2 запроса в секунду с запасом 3.
    single(named(SOURCES)) {
        val http = get<OkHttpClient>()
        buildList<AudiobookSource> {
            // Своя медиатека пользователя — первой: собственная копия книги лучше любой чужой.
            val accounts = get<com.example.myapplication.media.source.PlaybackSourceConfigStore>()
            add(SubsonicSource(site(http), account = { accounts.account(com.example.myapplication.media.source.UserAccountKind.SUBSONIC) }))
            add(AudiobookshelfSource(site(http), account = { accounts.account(com.example.myapplication.media.source.UserAccountKind.AUDIOBOOKSHELF) }))
            // RU
            add(Aknigi24Source(http, TokenBucketRateLimiter(maxTokens = 3.0, refillTokensPerSecond = 2.0)))
            add(YaknigaSource(site(http)))
            add(AudioknigaOneSource(site(http)))
            add(IzibSource(site(http)))
            add(KnigavuheSource(site(http)))
            add(BazaKnigSource(site(http)))
            add(SlushatKnigiSource(site(http)))
            add(AudioknigiFunSource(site(http)))
            // EN (+ Internet Archive: LibriVox и «Audio Books & Poetry», в том числе на других языках)
            add(InternetArchiveSource(site(http)))
            add(RealAudiobooksSource(site(http)))
            IpaudioWpSource.SITES.forEach { (id, name, base) -> add(IpaudioWpSource(site(http), id, name, base)) }
            // Трекеры — последними: звук приходит не сразу, зато раздача остаётся на устройстве.
            // Движок собран только под 64-битные ABI: на 32-битном телефоне торрент-источников нет вовсе,
            // а не «есть, но падают» при первом обращении к libtorrent.
            if (TorrentEngine.isSupported) {
                val torrents = get<TorrentEngine>()
                add(RutorSource(site(http), torrents))
                add(AudiobooSource(site(http), torrents))
                add(AudioBookBaySource(site(http), torrents))
                add(PirateBaySource(site(http), torrents))
            }
        // Разбор ответов сайтов — не на главном потоке (иначе замирают спиннеры и скролл).
        }.map { com.example.myapplication.audiobooks.domain.source.OffMainSource(it) }
    }
    single { AudiobookSearch(get(named(SOURCES))) }
    // Каталог книг Vetro (BookIndex V2) — первый источник поиска: телефонный индекс → api.vetrostudio.bid → аудио-источники.
    // Токен установки (аттестация ключа, ADR 0003): CatalogAccess ходит за ним обычным клиентом, а каталог, индекс и обложки (Coil) —
    // клиентом с перехватчиком, который подставляет токен только в запросы к API. Токена нет — всё идёт без него, как раньше.
    single {
        com.example.myapplication.audiobooks.catalog.access.CatalogAccess(
            File(androidContext().filesDir, "audiobooks"), get<OkHttpClient>(), catalogApiBase(androidContext()),
        )
    }
    single(named(CATALOG_HTTP)) {
        get<OkHttpClient>().newBuilder()
            .addInterceptor(com.example.myapplication.audiobooks.catalog.access.CatalogAuthInterceptor(get(), catalogApiBase(androidContext()).toHttpUrl().host))
            .build()
    }
    single {
        com.example.myapplication.audiobooks.catalog.BookIndexStore(
            File(androidContext().filesDir, "audiobooks/bookindex"), get<OkHttpClient>(named(CATALOG_HTTP)), catalogApiBase(androidContext()),
        )
    }
    // Облачный каталог аниме, фильмов и сериалов: тот же клиент с токеном установки и тот же адрес API, что у каталога книг.
    single { com.example.myapplication.mediacatalog.CloudMediaSearch(get<OkHttpClient>(named(CATALOG_HTTP)), catalogApiBase(androidContext())) }
    single { com.example.myapplication.mediacatalog.GameCatalog(get<OkHttpClient>(named(CATALOG_HTTP)), get(), get(), catalogApiBase(androidContext())) }
    // Каталог Vetro: привязка тайтлов коллекции к записям api.vetrostudio.bid (экран первой синхронизации), отсев рекомендаций по Vetro id.
    single<com.example.myapplication.mediacatalog.VetroCatalog> {
        com.example.myapplication.mediacatalog.HttpVetroCatalog(get<OkHttpClient>(named(CATALOG_HTTP)), catalogApiBase(androidContext()))
    }
    // Файлы субтитров с сервера Vetro (Wyzie) для всех установок: ключ провайдера лежит на Worker api.vetrostudio.bid/v1/subs и приложению не виден.
    single<com.example.myapplication.media.subtitles.cloud.CloudSubtitleApi>(named(SERVER_SUBTITLES)) {
        com.example.myapplication.media.subtitles.cloud.HttpCloudSubtitleApi(get<OkHttpClient>(named(CATALOG_HTTP)), catalogApiBase(androidContext()))
    }
    // Перевод субтитров ИИ делает телефон на ключе пользователя (BYOK); сервер файлы только отдаёт.
    single { com.example.myapplication.media.subtitles.cloud.ByokSubtitleTranslator(get(), get()) }
    single<com.example.myapplication.media.subtitles.cloud.CloudSubtitleApi> {
        com.example.myapplication.media.subtitles.cloud.ByokAwareCloudSubtitleApi(get(named(SERVER_SUBTITLES)), get())
    }
    // Агент работает на ключе пользователя (BYOK): без подключения он отвечает «подключите ИИ».
    single {
        val context = androidContext()
        com.example.myapplication.agent.ByokAgentApi(
            connector = get(),
            endpoint = get(),
            loadTools = { context.assets.open("byok/agent-tools.json").bufferedReader().use { it.readText() } },
            catalog = com.example.myapplication.agent.ByokCatalog(get<OkHttpClient>(named(CATALOG_HTTP)), catalogApiBase(context)),
        )
    }
    single<com.example.myapplication.agent.AgentApi> { get<com.example.myapplication.agent.ByokAgentApi>() }
    // Публичные анонимные отзывы под тайтлами: читает и пишет Worker api.vetrostudio.bid/v1/reviews, пишет только вошедший в аккаунт.
    single<com.example.myapplication.reviews.ReviewsApi> {
        com.example.myapplication.reviews.HttpReviewsApi(get<OkHttpClient>(named(CATALOG_HTTP)), catalogApiBase(androidContext()))
    }
    single { com.example.myapplication.reviews.ReviewShareStore(get(named("settings"))) }
    single {
        val auth = get<com.example.myapplication.sync.supabase.AuthRepository>()
        com.example.myapplication.reviews.ReviewsService(api = get(), links = get(), store = get(), accountToken = { auth.accessTokenOrNull() })
    }
    single {
        val source = get<com.example.myapplication.media.subtitles.ExternalSubtitleService>()
        com.example.myapplication.media.subtitles.cloud.CloudSubtitleService(
            api = get(), loadSource = { source.load(it) }, dir = File(androidContext().cacheDir, "subtitles"),
        )
    }
    single<com.example.myapplication.data.local.VetroLinks> { com.example.myapplication.data.local.VetroLinkStore(get()) }
    single<com.example.myapplication.mediacatalog.VetroLibrary> { com.example.myapplication.mediacatalog.AnimeVetroLibrary(get(), get()) }
    // Обложка каталога приходит байтами (AVIF): во временный файл и дальше обычным путём сохранения обложки тайтла.
    single { com.example.myapplication.mediacatalog.CoverBytesStore(androidContext().cacheDir, get()) }
    single {
        val covers = get<com.example.myapplication.mediacatalog.CoverBytesStore>()
        com.example.myapplication.mediacatalog.VetroLinkService(
            catalog = get(),
            store = get(),
            library = get(),
            storeCover = { bytes, animeId -> covers.save(bytes, animeId) },
        )
    }
    // Заглушки вместо обложек (Shikimori «404 not found») в уже сохранённой коллекции: заменяются обложкой каталога или убираются.
    single<com.example.myapplication.mediacatalog.CheckedCovers> { com.example.myapplication.mediacatalog.PrefsCheckedCovers(androidContext()) }
    single {
        val covers = get<com.example.myapplication.mediacatalog.CoverBytesStore>()
        val detector = get<com.example.myapplication.micromlintegration.StockCoverDetector>()
        com.example.myapplication.mediacatalog.StockCoverRepair(
            library = get(),
            links = get(),
            catalog = get(),
            linker = get(),
            isStockFile = { path -> detector.isStockFile(path) },
            storeCover = { bytes, animeId -> covers.save(bytes, animeId) },
            checked = get(),
        )
    }
    single {
        com.example.myapplication.mediacatalog.StockCoverRepairRunner(
            repair = get(), detector = get(), engine = get(), gate = get(), scope = get<com.example.myapplication.AppScope>(),
        )
    }
    single { com.example.myapplication.domain.recommendations.VetroIdentityFilter(get(), get(), get()) }
    single { com.example.myapplication.mediacatalog.VetroLinkGate(get(named("settings")), get(), get(), get<com.example.myapplication.AppScope>()) }
    single { com.example.myapplication.audiobooks.catalog.BookCatalogApi(get<OkHttpClient>(named(CATALOG_HTTP)), catalogApiBase(androidContext())) }
    single { com.example.myapplication.audiobooks.catalog.BookCatalog(get(), get(), get<com.example.myapplication.AppScope>()) }
    single {
        com.example.myapplication.audiobooks.data.BookSearchAdder(
            get(named(SOURCES)), get(), get(), alternatives = get(),
            catalog = get(),
            pending = JsonMapFileStore(
                File(androidContext().filesDir, "audiobooks/catalog_pending.json"),
                com.example.myapplication.audiobooks.data.PendingCatalogAudio.serializer(),
                "CatalogPending",
            ),
            // Только при включённом сборе («Умные модели» в настройках): книги чужих сайтов, которых нет в каталоге, уходят владельцу.
            onExternalOnly = { books -> get<com.example.myapplication.microml.contribution.ContributionService>().recordSourceBooks(books) },
        )
    }
    single { NarrationChain(get(), get(named(SOURCES)), get(), get()) }
    // Резолвер знает все источники манифестов: сайты и локальную папку; принятые восстановленные
    // главы накладываются поверх разметки источника.
    single {
        com.example.myapplication.audiobooks.chapters.RecoveredChapterStore(
            File(androidContext().filesDir, "audiobooks/recovered_chapters.json"),
        )
    }
    // Озвучка ИИ ключом пользователя: задания и готовые главы лежат в filesDir/narrations.
    single { com.example.myapplication.audiobooks.narration.NarrationStore(File(androidContext().filesDir, "narrations")) }
    single { com.example.myapplication.audiobooks.narration.NarrationFilesSource(get()) }
    // Озвучка на ПК пользователя (Vetro Mind, режим VCA): тот же клиент без редиректов, токен в шифрованном файле.
    single<com.example.myapplication.audiobooks.narration.vca.VcaHostStore> {
        com.example.myapplication.audiobooks.narration.vca.EncryptedVcaHostStore(androidContext())
    }
    single {
        com.example.myapplication.audiobooks.narration.vca.VcaClient(
            get(com.example.myapplication.network.di.BYOK_HTTP_CLIENT),
            com.example.myapplication.audiobooks.narration.vca.TunnelVcaRoute(androidContext()),
        )
    }
    single { com.example.myapplication.audiobooks.narration.vca.VcaRunner(get(), get()) }
    single {
        com.example.myapplication.audiobooks.narration.NarrationManager(
            androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
        )
    }
    single {
        ManifestResolver(
            sources = get<List<AudiobookSource>>(named(SOURCES)) + get<LocalFolderSource>() +
                get<com.example.myapplication.audiobooks.narration.NarrationFilesSource>(),
            chapterOverride = get<com.example.myapplication.audiobooks.chapters.RecoveredChapterStore>(),
        )
    }
    single {
        com.example.myapplication.audiobooks.chapters.ChapterRecoveryManager(
            context = androidContext(),
            resolver = get(),
            store = get(),
            reader = get(),
            local = get(),
            speech = get(),
            scope = get<com.example.myapplication.AppScope>(),
            workDir = File(androidContext().filesDir, "audiobooks/chapter-scan"),
        )
    }
    // Звук книги без плеера — для поиска глав и синхронизации текста.
    single {
        com.example.myapplication.audiobooks.chapters.BookAudioReader(
            com.example.myapplication.audiobooks.playback.VetroAudioDataSource.factory(androidContext(), get(), get()),
        )
    }
    // Субтитры аудиокниг: текст книги (источники от своего файла к общественному достоянию) и,
    // отдельно, распознавание на устройстве.
    single {
        val http = com.example.myapplication.audiobooks.text.source.TextHttp(get<OkHttpClient>())
        listOf(
            com.example.myapplication.audiobooks.text.source.LocalTextSource(androidContext(), get()),
            com.example.myapplication.audiobooks.text.source.GutenbergTextSource(http),
            com.example.myapplication.audiobooks.text.source.StandardEbooksTextSource(http),
            com.example.myapplication.audiobooks.text.source.WikisourceTextSource(http),
            com.example.myapplication.audiobooks.text.source.OpenLibraryTextSource(http),
        )
    }
    single {
        com.example.myapplication.audiobooks.text.BookAlignmentManager(
            context = androidContext(),
            resolver = get(),
            repository = get(),
            sources = get(),
            store = com.example.myapplication.audiobooks.text.AlignmentStore(File(androidContext().filesDir, "audiobooks/alignment")),
            reader = get(),
            speech = get(),
            scope = get<com.example.myapplication.AppScope>(),
        )
    }
    single {
        com.example.myapplication.audiobooks.text.DeviceSubtitleManager(
            context = androidContext(),
            resolver = get(),
            reader = get(),
            speech = get(),
            scope = get<com.example.myapplication.AppScope>(),
            root = File(androidContext().filesDir, "audiobooks/asr-subtitles"),
        )
    }
    single { com.example.myapplication.audiobooks.ui.AudiobookSubtitleModes(androidContext()) }
    // Автор и чтец, поправленные руками: переживают повторное открытие книги у источника.
    single {
        com.example.myapplication.audiobooks.data.BookPeopleOverrides(
            JsonMapFileStore(
                File(androidContext().filesDir, "audiobooks/people.json"),
                kotlinx.serialization.serializer<List<String>>(),
                "BookPeople",
            ),
        )
    }
    single { AudiobookRepository(get(), get()) }
    // Ручная смена обложки книги: «обновить» (другая картинка) и «импорт» (файл → облако).
    single { com.example.myapplication.audiobooks.data.BookCoverManager(androidContext(), get(), get(), get()) }
    // Обложка там, где сайт её не дал: другие сайты, витрина Apple, Open Library, Google Books — в том
    // числе по английскому названию (Wikidata → Open Library → ИИ пользователя, если подключён).
    // ИИ пользователя (BYOK) как справочник по книгам: перевод названия и автора, выбор книги из работ автора.
    single {
        val router = get<com.example.myapplication.data.ai.AiLlmFallbackRouter>()
        com.example.myapplication.audiobooks.domain.enrichment.BookAiIdentity(
            ask = { user, system -> router.completeText(userPrompt = user, systemPrompt = system, jsonMode = true).map { it.text } },
        )
    }
    single { com.example.myapplication.audiobooks.domain.enrichment.BookTitleAlternatives(get(), get(), get()) }
    single {
        com.example.myapplication.audiobooks.domain.enrichment.BookCoverFinder(
            search = get(),
            openLibrary = get(),
            googleBooks = get(),
            itunes = get(),
            alternatives = get(),
            client = get<OkHttpClient>(),
            wikidata = get(),
            identity = get(),
            catalog = get(),
        )
    }
    single {
        BooksCatalog(
            sources = get(named(SOURCES)),
            store = JsonMapFileStore(
                File(androidContext().filesDir, "audiobooks/catalog.json"),
                CachedShelf.serializer(),
                "BooksCatalog",
            ),
            metadata = get(),
            search = get(),
        )
    }
    single { AudiobookPlayerState() }
    single { AudiobookLauncher(androidContext(), get(named(SOURCES)), get(), get(), get(), get(), get()) }
    single {
        com.example.myapplication.audiobooks.data.local.LocalLibraryImporter(
            local = get(),
            resolver = get(),
            search = get(),
            sources = get(named(SOURCES)),
            repository = get(),
            coverFinder = get(),
            microMl = get(),
        )
    }
    viewModel { BooksHomeViewModel(get(), get(), get(), get(), get(), get(named("settings"))) }
    viewModel { (workId: String) ->
        com.example.myapplication.audiobooks.narration.NarrationViewModel(workId, get(), get())
    }
    viewModel { (source: String, key: String, title: String) ->
        BookDetailsViewModel(
            source, key, title, get(named(SOURCES)), get(), get(), get(),
            workEnrichment = get(),
            coverFinder = get(),
            covers = get(),
            resolver = get(),
            language = { com.example.myapplication.data.local.AppLanguagePrefs.current(get(named("settings"))) },
        )
    }
}

internal const val AUDIOBOOK_SOURCES = "audiobook_sources"
private const val SOURCES = AUDIOBOOK_SOURCES

/** Сеть сайта-источника: общий клиент и свой вежливый лимит — 2 запроса в секунду с запасом 3. */
/** Имя клиента с перехватчиком токена установки (его берёт и загрузчик изображений: обложки каталога тоже требуют токен). */
const val CATALOG_HTTP = "catalogHttp"
/** Серверные (по подписке) реализации, под которые надстроен BYOK: см. [audiobookModule]. */
const val SERVER_SUBTITLES = "serverSubtitles"

/**
 * Адрес API каталога. В debug-сборке его можно подменить файлом `files/audiobooks/api-base.txt` (например, `http://localhost:8787/v1` через
 * `adb reverse` на локальный `wrangler dev`): так проверяется регистрация и работа с токеном без выкладки в Cloudflare. В релизе файла нет.
 */
private fun catalogApiBase(context: Context): String =
    (if (BuildConfig.DEBUG) File(context.filesDir, "audiobooks/api-base.txt").takeIf { it.isFile }?.readText()?.trim() else null)
        ?.takeIf { it.startsWith("http") }
        ?: com.example.myapplication.audiobooks.catalog.BookCatalogConfig.API_V1

private fun site(http: OkHttpClient) =
    SourceHttp(http, TokenBucketRateLimiter(maxTokens = 3.0, refillTokensPerSecond = 2.0))
