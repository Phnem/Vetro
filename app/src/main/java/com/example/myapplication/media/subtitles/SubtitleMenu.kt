package com.example.myapplication.media.subtitles

import com.example.myapplication.localplayer.ui.SubtitleOption
import com.example.myapplication.media.subtitles.cloud.CloudFailure
import com.example.myapplication.media.subtitles.cloud.CloudSource
import com.example.myapplication.media.subtitles.cloud.WyzieOffer
import com.example.myapplication.media.subtitles.cloud.cloudTrackKey
import com.example.myapplication.media.subtitles.sync.SyncState
import com.example.myapplication.media.subtitles.sync.SyncVerdict
import com.example.myapplication.media.subtitles.whisper.WhisperProgress
import com.example.myapplication.media.subtitles.whisper.WhisperStatus
import java.util.Locale

/**
 * Раздел меню «Субтитры». [SEARCH] — «Поиск субтитров» (файл серии → Wyzie → язык → ИИ-перевод), [GENERATE] — «Генерация субтитров»
 * (облачный Whisper + язык), [OPENSUBTITLES] — файлы с аккаунта пользователя, [SYNC] — «Синхронизация»: проверка, не съехали ли
 * подгруженные субтитры.
 */
enum class SubtitlePage { ROOT, SEARCH, GENERATE, OPENSUBTITLES, SYNC }

/** Откуда сейчас идут субтитры. Активен ровно один источник: выбор одного выключает остальные. */
enum class SubtitleSource { OFF, SEARCH, GENERATED, OPENSUBTITLES }

data class OpenSubtitlesUi(
    /** Учётка с ключом добавлена в «Источниках». */
    val configured: Boolean,
    val offers: List<SubtitleOffer>,
    val searching: Boolean,
    /** Включена подгруженная с OpenSubtitles дорожка. */
    val active: Boolean = false,
    /** Облако: файлы Wyzie с сервера и ИИ-перевод на своём ключе. null — облака нет: только то, что есть в файле серии. */
    val cloud: CloudUi? = null,
    /** Проверка синхронизации; null — пункт «Синхронизация» скрыт (выбрана не подгруженная дорожка). */
    val sync: SyncState? = null,
)

/** Состояние облачной части «Поиска субтитров». */
data class CloudUi(
    /** Код языка, который сейчас готовится (скачивается файл или идёт ИИ-перевод); null — ничего не идёт. */
    val busy: String? = null,
    /** Включена дорожка из поиска: файл Wyzie или ИИ-перевод файла серии. */
    val searchActive: Boolean = false,
    /** Включён ИИ-перевод сгенерированных субтитров. */
    val generatedActive: Boolean = false,
    /** Файлы субтитров на сервере (Wyzie): для них не нужен аккаунт OpenSubtitles. */
    val wyzie: List<WyzieOffer> = emptyList(),
    /** Сервер умеет отдавать файлы Wyzie. */
    val sourcesEnabled: Boolean = false,
    /** Подключён ключ ИИ: языки без готовой дорожки переведёт модель. */
    val translate: Boolean = false,
    val searching: Boolean = false,
    /** Чем кончилась последняя попытка поиска/перевода; null — без ошибок. */
    val failure: CloudFailure? = null,
)

/**
 * Файл, который уходит на облачный перевод: английский (самый полный), иначе первый найденный. При равенстве файл с сервера (Wyzie)
 * раньше файла OpenSubtitles: ему не нужен аккаунт пользователя и не тратится его суточный лимит скачиваний.
 */
fun cloudSource(openSubtitles: List<SubtitleOffer>, wyzie: List<WyzieOffer>): CloudSource? {
    val all = wyzie.map { CloudSource.Wyzie(it) } + openSubtitles.map { CloudSource.OpenSubtitles(it) }
    return all.firstOrNull { it.language == "en" } ?: all.firstOrNull()
}

/** «Генерация субтитров»: распознавание в облаке и, если выбран другой язык, ИИ-перевод готового текста. */
data class WhisperUi(
    /** Есть ключ с распознаванием речи: «Генерация» работает. */
    val available: Boolean = false,
    val progress: WhisperProgress? = null,
    /** Субтитры Whisper сейчас на экране. */
    val showing: Boolean = false,
    /** Длительность видео известна — можно планировать распознавание. */
    val durationKnown: Boolean = false,
    /** Язык, выбранный в «Генерации»; null — «Оригинал», на языке видео. */
    val target: String? = null,
    /** Идёт ИИ-перевод готового распознавания. */
    val translating: Boolean = false,
    /** Номер источника «сгенерированное» в ключе дорожки: по нему уже переведённый язык включается без нового запроса. */
    val generatedSourceKey: Long = 0,
    /** Чем кончилась последняя попытка (ключ, лимиты, сеть); null — без ошибок. */
    val failure: CloudFailure? = null,
)

/** Что сделать по пункту меню; кодируется в [SubtitleOption.action]. */
sealed interface SubtitleMenuAction {
    data class Open(val page: SubtitlePage) : SubtitleMenuAction

    /** Язык из «Поиска субтитров», которого нет среди готовых дорожек: файл Wyzie или ИИ-перевод. */
    data class SearchLanguage(val code: String) : SubtitleMenuAction

    /** «Генерация»: распознать речь; [code] — потом перевести на этот язык, null — «Оригинал». */
    data class Generate(val code: String?) : SubtitleMenuAction

    /** Сверить подгруженную дорожку с речью в серии. */
    data object SyncCheck : SubtitleMenuAction
    data object SyncCancel : SubtitleMenuAction

    /** Включить исправленную копию дорожки. */
    data object SyncApply : SubtitleMenuAction

    /** Вернуться к дорожке до исправления. */
    data object SyncRevert : SubtitleMenuAction
    data object Stop : SubtitleMenuAction

    /** Показать уже распознанное, не запуская заново. */
    data object Show : SubtitleMenuAction

    /** Только подпись — нажатие ничего не делает. */
    data object None : SubtitleMenuAction

    companion object {
        fun decode(action: String?): SubtitleMenuAction? = when {
            action == null -> null
            action.startsWith("page:") -> Open(SubtitlePage.valueOf(action.removePrefix("page:")))
            action.startsWith("search:") -> SearchLanguage(action.removePrefix("search:"))
            action.startsWith("generate:") -> Generate(action.removePrefix("generate:"))
            action == "generate" -> Generate(null)
            action == "sync:check" -> SyncCheck
            action == "sync:cancel" -> SyncCancel
            action == "sync:apply" -> SyncApply
            action == "sync:revert" -> SyncRevert
            action == "stop" -> Stop
            action == "show" -> Show
            else -> None
        }
    }
}

/** Единственный активный источник субтитров: показ Whisper перекрывает дорожки плеера. */
fun activeSubtitleSource(embedded: List<SubtitleOption>, openSubtitles: OpenSubtitlesUi, whisper: WhisperUi): SubtitleSource = when {
    whisper.showing -> SubtitleSource.GENERATED
    embedded.any { it.isSelected } -> SubtitleSource.SEARCH
    openSubtitles.cloud?.generatedActive == true -> SubtitleSource.GENERATED
    openSubtitles.cloud?.searchActive == true -> SubtitleSource.SEARCH
    openSubtitles.active -> SubtitleSource.OPENSUBTITLES
    else -> SubtitleSource.OFF
}

/**
 * «Родители» над списком: открытый раздел уезжает вверх и остаётся строкой, остальное прячется.
 * Нажатие на родителя поднимает меню на уровень выше. Id родителя совпадает с id этого же пункта
 * в списке уровнем выше — так шторка двигает ту же строку, а не рисует новую.
 */
fun subtitleParents(page: SubtitlePage, ru: Boolean): List<SubtitleOption> {
    fun parent(id: String, label: String) = SubtitleOption(id, label, false, keepsMenuOpen = true, action = "page:${SubtitlePage.ROOT.name}")
    return when (page) {
        SubtitlePage.ROOT -> emptyList()
        SubtitlePage.SEARCH -> listOf(parent("search", searchLabel(ru)))
        SubtitlePage.GENERATE -> listOf(parent("gen", generationLabel(ru)))
        SubtitlePage.OPENSUBTITLES -> listOf(parent("os", "OpenSubtitles"))
        SubtitlePage.SYNC -> listOf(parent("sync", syncLabel(ru)))
    }
}

/**
 * Меню «Субтитры»: корень — «Выкл», «Поиск субтитров», «Генерация субтитров», «OpenSubtitles» (и «Синхронизация», когда включена
 * подгруженная дорожка). [embedded] — встроенные дорожки со своим выбором и языком. Возвращает только дочерние пункты страницы;
 * родителей даёт [subtitleParents].
 */
fun subtitleMenu(
    page: SubtitlePage,
    embedded: List<SubtitleOption>,
    openSubtitles: OpenSubtitlesUi,
    whisper: WhisperUi,
    ru: Boolean,
): List<SubtitleOption> {
    fun section(id: String, label: String, target: SubtitlePage, selected: Boolean = false) =
        SubtitleOption(id, label, selected, keepsMenuOpen = true, action = "page:${target.name}")
    fun info(id: String, label: String) = SubtitleOption(id, label, false, keepsMenuOpen = true, action = "info")
    fun act(id: String, label: String, action: String, keepOpen: Boolean = true, selected: Boolean = false) =
        SubtitleOption(id, label, selected, keepsMenuOpen = keepOpen, action = action)

    return when (page) {
        SubtitlePage.ROOT -> buildList {
            val active = activeSubtitleSource(embedded, openSubtitles, whisper)
            add(SubtitleOption("off", if (ru) "Выкл" else "Off", active == SubtitleSource.OFF, isOff = true))
            add(section("search", searchLabel(ru), SubtitlePage.SEARCH, active == SubtitleSource.SEARCH))
            add(section("gen", generationLabel(ru), SubtitlePage.GENERATE, active == SubtitleSource.GENERATED))
            add(section("os", "OpenSubtitles", SubtitlePage.OPENSUBTITLES, active == SubtitleSource.OPENSUBTITLES))
            if (openSubtitles.sync != null) add(section("sync", syncLabel(ru), SubtitlePage.SYNC))
        }
        SubtitlePage.SYNC -> buildList {
            when (val sync = openSubtitles.sync ?: SyncState.Idle) {
                SyncState.Idle -> {
                    add(info("sync-hint", if (ru) "Сверим реплики с речью в нескольких местах серии" else "We'll compare the cues with speech in several places"))
                    add(act("sync-check", if (ru) "Проверить" else "Check", "sync:check"))
                }
                is SyncState.Checking -> {
                    add(info("sync-running", (if (ru) "Проверяем… " else "Checking… ") + "${sync.percent}%"))
                    add(act("sync-cancel", if (ru) "Отмена" else "Cancel", "sync:cancel"))
                }
                is SyncState.Failed -> {
                    add(info("sync-failed", if (ru) "Не удалось прочитать файл или звук" else "Couldn't read the file or the audio"))
                    add(act("sync-check", if (ru) "Проверить заново" else "Check again", "sync:check"))
                }
                is SyncState.Applied -> {
                    add(info("sync-applied", if (ru) "Исправлено: включена синхронизированная копия" else "Fixed: the synchronized copy is on"))
                    add(act("sync-revert", if (ru) "Вернуть исходные" else "Back to the original", "sync:revert", keepOpen = false))
                }
                is SyncState.Done -> when (val verdict = sync.verdict) {
                    is SyncVerdict.NeedsFix -> {
                        add(info("sync-result", syncVerdictText(verdict, ru)))
                        add(act("sync-apply", if (ru) "Исправить" else "Fix", "sync:apply", keepOpen = false))
                    }
                    SyncVerdict.InSync -> {
                        add(info("sync-result", if (ru) "Субтитры совпадают с речью" else "The subtitles match the speech"))
                        add(act("sync-check", if (ru) "Проверить заново" else "Check again", "sync:check"))
                    }
                    SyncVerdict.Unknown -> {
                        add(info("sync-result", if (ru) "Не удалось определить: мало речи или звук перекрыт музыкой" else "Couldn't tell: little speech or the audio is drowned in music"))
                        add(act("sync-check", if (ru) "Проверить заново" else "Check again", "sync:check"))
                    }
                }
            }
        }
        SubtitlePage.SEARCH -> searchRows(embedded, openSubtitles, ru)
        SubtitlePage.OPENSUBTITLES -> buildList {
            when {
                !openSubtitles.configured -> add(info("os-key", if (ru) "Добавьте свой ключ в «Источниках»" else "Add your key in Sources"))
                openSubtitles.searching -> add(info("os-search", if (ru) "Поиск…" else "Searching…"))
                openSubtitles.offers.isEmpty() -> add(info("os-none", if (ru) "Ничего не найдено" else "Nothing found"))
                else -> openSubtitles.offers.forEach { offer ->
                    add(SubtitleOption("offer:${offer.fileId}", subtitleLabel(offer), false, externalKey = offer.fileId.toString()))
                }
            }
        }
        SubtitlePage.GENERATE -> buildList {
            if (!whisper.available) {
                add(info("gen-key", if (ru) "Для генерации нужен ключ ИИ с распознаванием речи: подключите его в настройках" else "Generation needs an AI key with speech recognition: connect one in settings"))
                return@buildList
            }
            if (!whisper.durationKnown) {
                add(info("gen-wait", if (ru) "Ждём длительность видео…" else "Waiting for the video length…"))
                return@buildList
            }
            val progress = whisper.progress
            val running = progress?.status == WhisperStatus.RUNNING
            when {
                running -> {
                    add(info("gen-running", (if (ru) "Распознано " else "Recognized ") + percent(progress!!) + "%"))
                    add(act("gen-stop", if (ru) "Остановить" else "Stop", "stop"))
                }
                whisper.translating -> add(info("gen-translating", if (ru) "Переводим готовый текст ИИ…" else "Translating the transcript with AI…"))
                progress?.status == WhisperStatus.FAILED -> add(info("gen-failed", cloudFailureText(whisper.failure, ru)))
            }
            // Идёт или закончено — «Оригинал» только показывает; иначе запускает (и продолжает начатое).
            val finished = running || progress?.status == WhisperStatus.DONE
            add(
                act(
                    "gen-original", if (ru) "Оригинал" else "Original", if (finished) "show" else "generate",
                    keepOpen = false, selected = whisper.showing && whisper.target == null,
                ),
            )
            SubtitleLanguages.all.sortedBy { it.label(ru) }.forEach { language ->
                add(
                    SubtitleOption(
                        "gen:${language.code}", language.label(ru),
                        whisper.target == language.code && (whisper.showing || whisper.translating),
                        keepsMenuOpen = false, action = "generate:${language.code}",
                        // Уже переведённая серия включается как дорожка плеера (externalKey), без нового запроса.
                        externalKey = whisper.generatedSourceKey.takeIf { it != 0L }?.let { cloudTrackKey(it, language.code).toString() },
                    ),
                )
            }
        }
    }
}

/**
 * «Поиск субтитров»: сначала дорожки внутри файла серии, потом Wyzie. Нашлось хоть что-то на любом языке — список языков:
 * язык есть в файле или на сервере — включается сразу, нет — его переведёт ИИ на ключе пользователя.
 */
private fun searchRows(embedded: List<SubtitleOption>, openSubtitles: OpenSubtitlesUi, ru: Boolean): List<SubtitleOption> = buildList {
    fun info(id: String, label: String) = SubtitleOption(id, label, false, keepsMenuOpen = true, action = "info")
    val cloud = openSubtitles.cloud
    val wyzie = cloud?.wyzie.orEmpty()
    val byEmbeddedLanguage = embedded.filter { it.language != null }.groupBy { it.language!! }
    val byWyzieLanguage = wyzie.groupBy { iso2(it.language) ?: it.language }
    // Файлы OpenSubtitles пользователя — тоже находка: из них ИИ переведёт на любой язык, хотя сами они живут в своём разделе.
    val found = embedded.isNotEmpty() || wyzie.isNotEmpty() || openSubtitles.offers.isNotEmpty()
    if (!found) {
        add(
            when {
                cloud?.searching == true -> info("search-wait", if (ru) "Поиск субтитров…" else "Searching subtitles…")
                cloud == null -> info("search-none", if (ru) "В файле серии субтитров нет. Подключите ключ ИИ в настройках: он переведёт и сгенерирует их" else "No subtitles in the file. Connect an AI key in settings to translate or generate them")
                else -> info("search-none", if (ru) "Ничего не найдено. Попробуйте «Генерация субтитров»" else "Nothing found. Try “Generate subtitles”")
            },
        )
        return@buildList
    }
    cloud?.busy?.let { code ->
        add(info("search-busy", (if (ru) "Готовим: " else "Preparing: ") + (SubtitleLanguages.byCode(code)?.label(ru) ?: code) + "…"))
    }
    cloud?.failure?.takeIf { cloud.busy == null }?.let { add(info("search-failed", cloudFailureText(it, ru))) }

    val source = cloudSource(openSubtitles.offers, wyzie)
    // Готовые: встроенные дорожки языка и файлы Wyzie. Остальные языки — ИИ, если подключён ключ.
    val ready = SubtitleLanguages.all.filter { it.code in byEmbeddedLanguage || it.code in byWyzieLanguage }.sortedBy { it.label(ru) }
    ready.forEach { language ->
        val tracks = byEmbeddedLanguage[language.code]
        if (tracks != null) {
            // Несколько дорожек одного языка (полные, только надписи) — каждая под своим названием.
            tracks.forEach { track -> add(if (tracks.size == 1) track.copy(label = language.label(ru)) else track) }
        } else {
            val offer = byWyzieLanguage.getValue(language.code).first()
            add(
                SubtitleOption(
                    "sr:${language.code}", language.label(ru), false, keepsMenuOpen = false, action = "search:${language.code}",
                    externalKey = CloudSource.Wyzie(offer).key.toString(),
                ),
            )
        }
    }
    // Дорожки без языка в формате — под своими названиями, после языков.
    embedded.filter { it.language == null }.forEach { add(it) }
    if (cloud?.translate == true) {
        val aiSuffix = if (ru) " · ИИ" else " · AI"
        SubtitleLanguages.all.filter { it.code !in byEmbeddedLanguage && it.code !in byWyzieLanguage }.sortedBy { it.label(ru) }.forEach { language ->
            add(
                SubtitleOption(
                    "ai:${language.code}", language.label(ru) + aiSuffix, false, keepsMenuOpen = false, action = "search:${language.code}",
                    externalKey = source?.let { cloudTrackKey(it.key, language.code).toString() },
                ),
            )
        }
    }
}

/** Код языка дорожки → ISO 639-1 (`rus`, `ru-RU`, `ru` → `ru`); неизвестный — null. */
internal fun iso2(tag: String?): String? {
    val code = tag?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
    val base = code.substringBefore('-').substringBefore('_')
    if (base.length == 2) return base
    return ISO3_TO_ISO2[base]
}

private val ISO3_TO_ISO2: Map<String, String> by lazy {
    buildMap {
        Locale.getISOLanguages().forEach { two ->
            runCatching { Locale.forLanguageTag(two).isO3Language }.getOrNull()?.let { put(it, two) }
        }
        // Библиографические коды (fre, ger, chi…) встречаются в контейнерах наравне с терминологическими.
        putAll(mapOf("fre" to "fr", "ger" to "de", "chi" to "zh", "dut" to "nl", "gre" to "el", "cze" to "cs", "rum" to "ro", "per" to "fa"))
    }
}

private fun searchLabel(ru: Boolean) = if (ru) "Поиск субтитров" else "Search subtitles"

private fun generationLabel(ru: Boolean) = if (ru) "Генерация субтитров" else "Generate subtitles"

private fun syncLabel(ru: Boolean) = if (ru) "Синхронизация" else "Synchronization"

private fun cloudFailureText(failure: CloudFailure?, ru: Boolean): String = when (failure) {
    CloudFailure.NO_KEY -> if (ru) "Подключите ключ ИИ в настройках" else "Connect an AI key in settings"
    CloudFailure.TOO_LARGE -> if (ru) "Серия слишком длинная" else "The episode is too long"
    CloudFailure.NO_CUES -> if (ru) "В файле нет реплик" else "The file has no cues"
    CloudFailure.RATE_LIMITED -> if (ru) "Слишком часто — подождите минуту" else "Too fast — wait a minute"
    CloudFailure.DISABLED -> if (ru) "Сервис сейчас недоступен" else "The service is unavailable right now"
    CloudFailure.NETWORK -> if (ru) "Нет связи с сервером" else "Can't reach the server"
    CloudFailure.SERVER, null -> if (ru) "Не получилось — попробуйте ещё раз" else "That didn't work — try again"
}

/**
 * Сдвиг > 0 — реплики нужно перенести позже, то есть сейчас они появляются раньше речи («спешат»).
 * Дрейф — файл сделан под другую частоту кадров, расхождение растёт по ходу серии.
 */
internal fun syncVerdictText(verdict: SyncVerdict.NeedsFix, ru: Boolean): String {
    val fix = verdict.correction
    if (verdict.drift) {
        val percent = String.format(Locale.ROOT, "%.1f", Math.abs(fix.scale - 1) * 100).let { if (ru) it.replace('.', ',') else it }
        return if (ru) "Темп субтитров не совпадает с видео (≈$percent%): расхождение растёт по ходу серии"
        else "The subtitle pace doesn't match the video (≈$percent%): the gap grows through the episode"
    }
    val seconds = String.format(Locale.ROOT, "%.1f", Math.abs(fix.offsetMs) / 1000.0).let { if (ru) it.replace('.', ',') else it }
    val early = fix.offsetMs > 0
    return if (ru) "Субтитры ${if (early) "спешат" else "отстают"} на $seconds с" else "The subtitles are $seconds s ${if (early) "early" else "late"}"
}

private fun percent(p: WhisperProgress): Int = if (p.durationMs > 0) (p.coveredMs * 100 / p.durationMs).toInt().coerceIn(0, 100) else 0

/**
 * Где языковой пакет офлайн-переводчика: скачан, не скачан или скачивается ([Loading.progress] от 0 до 1). Меню плеера пакеты
 * больше не показывает (перевод идёт в облаке), но хранилище пакетов ([com.example.myapplication.media.subtitles.translation.TranslationPackStore])
 * остаётся и описывает ими своё состояние.
 */
sealed interface PackStatus {
    data object Ready : PackStatus
    data object Missing : PackStatus
    data class Loading(val progress: Float) : PackStatus
}
