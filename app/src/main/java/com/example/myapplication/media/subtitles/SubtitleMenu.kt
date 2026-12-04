package com.example.myapplication.media.subtitles

import com.example.myapplication.localplayer.ui.PackBadge
import com.example.myapplication.localplayer.ui.PackBadgeKind
import com.example.myapplication.localplayer.ui.SubtitleOption
import com.example.myapplication.media.subtitles.cloud.CloudSource
import com.example.myapplication.media.subtitles.cloud.WyzieOffer
import com.example.myapplication.media.subtitles.cloud.cloudTrackKey
import com.example.myapplication.media.subtitles.sync.SyncState
import com.example.myapplication.media.subtitles.sync.SyncVerdict
import com.example.myapplication.media.subtitles.whisper.ModelFailure
import com.example.myapplication.media.subtitles.whisper.ModelState
import com.example.myapplication.media.subtitles.whisper.WhisperLanguage
import com.example.myapplication.media.subtitles.whisper.WhisperModel
import com.example.myapplication.media.subtitles.whisper.WhisperProgress
import com.example.myapplication.media.subtitles.whisper.WhisperStatus
import java.util.Locale

/**
 * Раздел меню «Субтитры». [WHISPER] — «Генерация субтитров», [TRANSLATE] — список языков перевода,
 * [CLOUD] — «Перевод ИИ» (по подписке), [SYNC] — «Синхронизация»: проверка, не съехали ли подгруженные субтитры.
 */
enum class SubtitlePage { ROOT, EMBEDDED, OPENSUBTITLES, WHISPER, TRANSLATE, CLOUD, SYNC }

/** Откуда сейчас идут субтитры. Активен ровно один источник: выбор одного выключает остальные. */
enum class SubtitleSource { OFF, EMBEDDED, OPENSUBTITLES, GENERATED, CLOUD }

data class OpenSubtitlesUi(
    /** Учётка с ключом добавлена в «Источниках». */
    val configured: Boolean,
    val offers: List<SubtitleOffer>,
    val searching: Boolean,
    /** Включена подгруженная с OpenSubtitles дорожка. */
    val active: Boolean = false,
    /** Облачный перевод ИИ; null — не показывать раздел вовсе (нет подписки или сервер выключен). */
    val cloud: CloudUi? = null,
    /** Проверка синхронизации; null — пункт «Синхронизация» скрыт (выбрана не подгруженная дорожка). */
    val sync: SyncState? = null,
)

/** Состояние раздела «Перевод ИИ». */
data class CloudUi(
    /** Идёт перевод серии: повторный запуск не нужен. */
    val busy: Boolean = false,
    /** Включена дорожка облачного перевода. */
    val active: Boolean = false,
    /** Файлы субтитров на сервере (Wyzie): для них не нужен аккаунт OpenSubtitles. */
    val wyzie: List<WyzieOffer> = emptyList(),
    /** Сервер умеет отдавать файлы Wyzie. */
    val sourcesEnabled: Boolean = false,
    val searching: Boolean = false,
)

/**
 * Файл, который уходит на облачный перевод: английский (самый полный), иначе первый найденный. При равенстве файл с сервера (Wyzie)
 * раньше файла OpenSubtitles: ему не нужен аккаунт пользователя и не тратится его суточный лимит скачиваний.
 */
fun cloudSource(openSubtitles: List<SubtitleOffer>, wyzie: List<WyzieOffer>): CloudSource? {
    val all = wyzie.map { CloudSource.Wyzie(it) } + openSubtitles.map { CloudSource.OpenSubtitles(it) }
    return all.firstOrNull { it.language == "en" } ?: all.firstOrNull()
}

data class WhisperUi(
    /** Нативный движок есть в сборке. */
    val engineAvailable: Boolean,
    val model: WhisperModel,
    val modelState: ModelState,
    /** Модель по силам устройства: если выбрана тяжелее — показываем лёгкую рядом. */
    val recommended: WhisperModel,
    val language: WhisperLanguage,
    val progress: WhisperProgress?,
    /** Субтитры Whisper сейчас на экране. */
    val showing: Boolean,
    /** Длительность видео известна — можно планировать распознавание. */
    val durationKnown: Boolean,
    /** Подключён ключ OpenRouter: без скачанной модели распознаёт облако. */
    val cloudAvailable: Boolean = false,
    /** Код языка, на который выбран перевод; null — субтитры на языке видео («Оригинал»). */
    val translateTo: String? = null,
    /**
     * Языковые пакеты переводчика по кодам языков. Языка нет в карте — пакета ещё нет в хранилище («скоро»).
     * null — пакеты не учитываются, любой язык переводится сразу.
     */
    val packs: Map<String, PackStatus>? = null,
)

/** Где языковой пакет переводчика: скачан, не скачан или скачивается ([Loading.progress] от 0 до 1). */
sealed interface PackStatus {
    data object Ready : PackStatus
    data object Missing : PackStatus
    data class Loading(val progress: Float) : PackStatus
}

/** Что сделать по пункту меню; кодируется в [SubtitleOption.action]. */
sealed interface SubtitleMenuAction {
    data class Open(val page: SubtitlePage) : SubtitleMenuAction
    data class DownloadModel(val model: WhisperModel) : SubtitleMenuAction
    data object CancelDownload : SubtitleMenuAction
    /** «Оригинал»: распознать речь и показать на языке видео. */
    data object Generate : SubtitleMenuAction
    /** Распознать и перевести на язык [code] (ISO 639-1). */
    data class Translate(val code: String) : SubtitleMenuAction
    /** Скачать языковой пакет переводчика для языка [code]. */
    data class DownloadPack(val code: String) : SubtitleMenuAction
    data class CancelPack(val code: String) : SubtitleMenuAction
    /** Перевести файл субтитров серии на язык [code] облаком (по подписке). */
    data class CloudTranslate(val code: String) : SubtitleMenuAction
    /** Сверить подгруженную дорожку с речью в серии. */
    data object SyncCheck : SubtitleMenuAction
    data object SyncCancel : SubtitleMenuAction
    /** Включить исправленную копию дорожки. */
    data object SyncApply : SubtitleMenuAction
    /** Вернуться к дорожке до исправления. */
    data object SyncRevert : SubtitleMenuAction
    data object Stop : SubtitleMenuAction
    data object Show : SubtitleMenuAction
    data object CycleLanguage : SubtitleMenuAction
    data object DeleteModel : SubtitleMenuAction
    /** Только подпись — нажатие ничего не делает. */
    data object None : SubtitleMenuAction

    companion object {
        fun decode(action: String?): SubtitleMenuAction? = when {
            action == null -> null
            action.startsWith("page:") -> Open(SubtitlePage.valueOf(action.removePrefix("page:")))
            action.startsWith("download:") -> DownloadModel(WhisperModel.valueOf(action.removePrefix("download:")))
            action.startsWith("translate:") -> Translate(action.removePrefix("translate:"))
            action.startsWith("pack:") -> DownloadPack(action.removePrefix("pack:"))
            action.startsWith("packcancel:") -> CancelPack(action.removePrefix("packcancel:"))
            action.startsWith("cloud:") -> CloudTranslate(action.removePrefix("cloud:"))
            action == "sync:check" -> SyncCheck
            action == "sync:cancel" -> SyncCancel
            action == "sync:apply" -> SyncApply
            action == "sync:revert" -> SyncRevert
            action == "cancel" -> CancelDownload
            action == "generate" -> Generate
            action == "stop" -> Stop
            action == "show" -> Show
            action == "language" -> CycleLanguage
            action == "delete" -> DeleteModel
            else -> None
        }
    }
}

/** Единственный активный источник субтитров: показ Whisper перекрывает дорожки плеера. */
fun activeSubtitleSource(embedded: List<SubtitleOption>, openSubtitles: OpenSubtitlesUi, whisper: WhisperUi): SubtitleSource = when {
    whisper.showing -> SubtitleSource.GENERATED
    embedded.any { it.isSelected } -> SubtitleSource.EMBEDDED
    openSubtitles.cloud?.active == true -> SubtitleSource.CLOUD
    openSubtitles.active -> SubtitleSource.OPENSUBTITLES
    else -> SubtitleSource.OFF
}

/**
 * «Родители» над списком: открытый раздел уезжает вверх и остаётся строкой, остальное прячется.
 * Нажатие на родителя поднимает меню на уровень выше. Id родителя совпадает с id этого же пункта
 * в списке уровнем выше — так шторка двигает ту же строку, а не рисует новую.
 */
fun subtitleParents(page: SubtitlePage, embeddedCount: Int, ru: Boolean): List<SubtitleOption> {
    fun parent(id: String, label: String, backTo: SubtitlePage) =
        SubtitleOption(id, label, false, keepsMenuOpen = true, action = "page:${backTo.name}")
    val generation = parent("whisper", generationLabel(ru), SubtitlePage.ROOT)
    return when (page) {
        SubtitlePage.ROOT -> emptyList()
        SubtitlePage.EMBEDDED -> listOf(parent("embedded", embeddedLabel(embeddedCount, ru), SubtitlePage.ROOT))
        SubtitlePage.OPENSUBTITLES -> listOf(parent("os", "OpenSubtitles", SubtitlePage.ROOT))
        SubtitlePage.WHISPER -> listOf(generation)
        SubtitlePage.TRANSLATE -> listOf(generation, parent("w-translate", translationLabel(ru), SubtitlePage.WHISPER))
        SubtitlePage.CLOUD -> listOf(parent("cloud", cloudLabel(ru), SubtitlePage.ROOT))
        SubtitlePage.SYNC -> listOf(parent("sync", syncLabel(ru), SubtitlePage.ROOT))
    }
}

/**
 * Меню «Субтитры»: корень — «Выкл», «Встроенные», «OpenSubtitles», «Генерация субтитров»;
 * OpenSubtitles и генерация есть всегда, даже без встроенных дорожек. [embedded] — встроенные
 * дорожки со своим выбором. Возвращает только дочерние пункты страницы; родителей даёт [subtitleParents].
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
            if (embedded.isNotEmpty()) {
                add(section("embedded", embeddedLabel(embedded.size, ru), SubtitlePage.EMBEDDED, active == SubtitleSource.EMBEDDED))
            }
            add(section("os", "OpenSubtitles", SubtitlePage.OPENSUBTITLES, active == SubtitleSource.OPENSUBTITLES))
            add(section("whisper", generationLabel(ru), SubtitlePage.WHISPER, active == SubtitleSource.GENERATED))
            if (openSubtitles.cloud != null) add(section("cloud", cloudLabel(ru), SubtitlePage.CLOUD, active == SubtitleSource.CLOUD))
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
        SubtitlePage.CLOUD -> buildList {
            val cloud = openSubtitles.cloud
            val source = cloudSource(openSubtitles.offers, cloud?.wyzie.orEmpty())
            when {
                source == null && (openSubtitles.searching || cloud?.searching == true) -> add(info("cloud-search", if (ru) "Поиск субтитров…" else "Searching subtitles…"))
                source == null && !openSubtitles.configured && cloud?.sourcesEnabled != true ->
                    add(info("cloud-key", if (ru) "Нужен ключ OpenSubtitles в «Источниках»" else "Needs an OpenSubtitles key in Sources"))
                source == null -> add(info("cloud-none", if (ru) "Для этой серии нет файла субтитров" else "No subtitle file for this episode"))
                cloud?.busy == true -> add(info("cloud-busy", if (ru) "Переводим серию…" else "Translating the episode…"))
                else -> SubtitleLanguages.all.sortedBy { it.label(ru) }.forEach { language ->
                    // Уже переведённая серия включается как дорожка плеера (externalKey), без нового запроса.
                    add(
                        SubtitleOption(
                            "cl:${language.code}", language.label(ru), false, keepsMenuOpen = false,
                            action = "cloud:${language.code}", externalKey = cloudTrackKey(source.key, language.code).toString(),
                        ),
                    )
                }
            }
        }
        SubtitlePage.EMBEDDED -> embedded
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
        SubtitlePage.TRANSLATE -> {
            val packs = whisper.packs
            // Языки, для которых пакет уже есть в хранилище, идут первыми; «скоро» — в конце, у каждой группы по алфавиту.
            SubtitleLanguages.all
                .sortedWith(compareBy({ packs != null && it.code !in packs }, { it.label(ru) }))
                .map { language ->
                    val id = "tr:${language.code}"
                    val label = language.label(ru)
                    val status = packs?.get(language.code)
                    when {
                        packs == null || status == PackStatus.Ready -> act(
                            id, label, "translate:${language.code}", keepOpen = false,
                            selected = whisper.showing && whisper.translateTo == language.code,
                        )
                        status == null -> SubtitleOption(
                            id, label, false, keepsMenuOpen = true, action = "soon", pack = PackBadge(PackBadgeKind.SOON),
                        )
                        status is PackStatus.Loading -> SubtitleOption(
                            id, label, false, keepsMenuOpen = true, action = "packcancel:${language.code}",
                            pack = PackBadge(PackBadgeKind.LOADING, status.progress),
                        )
                        else -> SubtitleOption(
                            id, label, false, keepsMenuOpen = true, action = "pack:${language.code}",
                            pack = PackBadge(PackBadgeKind.DOWNLOAD),
                        )
                    }
                }
        }
        SubtitlePage.WHISPER -> buildList {
            if (!whisper.engineAvailable && !whisper.cloudAvailable) {
                add(info("w-engine", if (ru) "Недоступно в этой сборке" else "Not available in this build"))
                return@buildList
            }
            // Распознавание: «Оригинал» / «Перевод», прогресс, язык речи. Общее для модели на телефоне и облака.
            fun recognition() {
                val progress = whisper.progress
                val running = progress?.status == WhisperStatus.RUNNING
                if (whisper.durationKnown) {
                    // Идёт или закончено — «Оригинал» только показывает; иначе запускает (и продолжает начатое).
                    val action = if (running || progress?.status == WhisperStatus.DONE) "show" else "generate"
                    add(act("w-original", if (ru) "Оригинал" else "Original", action, keepOpen = false, selected = whisper.showing && whisper.translateTo == null))
                    add(section("w-translate", translationLabel(ru), SubtitlePage.TRANSLATE, whisper.showing && whisper.translateTo != null))
                } else {
                    add(info("w-wait", if (ru) "Ждём длительность видео…" else "Waiting for the video length…"))
                }
                if (running) {
                    add(info("w-running", (if (ru) "Распознано " else "Recognized ") + percent(progress!!) + "%"))
                    add(act("w-stop", if (ru) "Остановить" else "Stop", "stop"))
                }
                add(act("w-language", (if (ru) "Язык речи: " else "Speech language: ") + languageLabel(whisper.language, ru), "language"))
            }
            val state = whisper.modelState
            if (whisper.engineAvailable && state is ModelState.Ready) {
                recognition()
                if (whisper.progress?.slowerThanRealTime == true && whisper.recommended != whisper.model) {
                    add(info("w-slow", if (ru) "Медленнее видео — попробуйте лёгкую модель" else "Slower than the video — try a lighter model"))
                }
                add(act("w-delete", if (ru) "Удалить модель" else "Delete model", "delete"))
                return@buildList
            }
            if (whisper.cloudAvailable) {
                // Модели на телефоне нет — распознаёт Whisper через OpenRouter по ключу из AI Connect.
                add(info("w-cloud", if (ru) "Через OpenRouter · Whisper Large V3 Turbo" else "Via OpenRouter · Whisper Large V3 Turbo"))
                recognition()
                if (!whisper.engineAvailable) return@buildList
            }
            when (state) {
                ModelState.Absent, is ModelState.Failed -> {
                    if (state is ModelState.Failed) add(info("w-failed", failureText(state.reason, ru)))
                    val offline = if (whisper.cloudAvailable) (if (ru) " — без сети" else " — offline") else ""
                    add(act("w-download", downloadLabel(whisper.model, ru) + offline, "download:${whisper.model.name}"))
                    if (whisper.recommended != whisper.model) {
                        add(info("w-weak", if (ru) "Для этого телефона лучше лёгкая модель" else "A lighter model suits this phone"))
                        add(act("w-download-light", downloadLabel(whisper.recommended, ru), "download:${whisper.recommended.name}"))
                    }
                }
                is ModelState.Downloading -> {
                    add(info("w-progress", (if (ru) "Загрузка модели " else "Downloading model ") + "${state.percent}%"))
                    add(act("w-cancel", if (ru) "Отменить загрузку" else "Cancel download", "cancel"))
                }
                ModelState.Verifying -> add(info("w-verify", if (ru) "Проверка файла модели…" else "Checking the model file…"))
                is ModelState.Ready -> Unit
            }
        }
    }
}

private fun embeddedLabel(count: Int, ru: Boolean) = (if (ru) "Встроенные" else "Built-in") + " · $count"

private fun generationLabel(ru: Boolean) = if (ru) "Генерация субтитров" else "Generate subtitles"

private fun translationLabel(ru: Boolean) = if (ru) "Перевод" else "Translation"

private fun cloudLabel(ru: Boolean) = if (ru) "Перевод ИИ" else "AI translation"

private fun syncLabel(ru: Boolean) = if (ru) "Синхронизация" else "Synchronization"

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

private fun downloadLabel(model: WhisperModel, ru: Boolean): String {
    val mb = String.format(Locale.ROOT, "%.0f", model.sizeBytes / 1_000_000.0)
    val name = if (ru) model.titleRu else model.titleEn
    return if (ru) "Скачать модель · $name · $mb МБ" else "Download model · $name · $mb MB"
}

private fun languageLabel(language: WhisperLanguage, ru: Boolean): String = when (language) {
    WhisperLanguage.AUTO -> if (ru) "определить" else "auto"
    WhisperLanguage.RU -> if (ru) "русский" else "Russian"
    WhisperLanguage.EN -> if (ru) "английский" else "English"
}

private fun failureText(reason: ModelFailure, ru: Boolean): String = when (reason) {
    ModelFailure.NO_SPACE -> if (ru) "Не хватает места на устройстве" else "Not enough storage"
    ModelFailure.NETWORK -> if (ru) "Загрузка прервалась — можно продолжить" else "Download interrupted — you can resume"
    ModelFailure.CORRUPTED -> if (ru) "Файл модели повреждён — скачайте заново" else "The model file is corrupted — download again"
}
