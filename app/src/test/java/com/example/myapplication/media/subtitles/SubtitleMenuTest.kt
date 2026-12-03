package com.example.myapplication.media.subtitles

import com.example.myapplication.localplayer.ui.PackBadge
import com.example.myapplication.localplayer.ui.PackBadgeKind
import com.example.myapplication.localplayer.ui.SubtitleOption
import com.example.myapplication.media.subtitles.whisper.ModelState
import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import com.example.myapplication.media.subtitles.whisper.WhisperLanguage
import com.example.myapplication.media.subtitles.whisper.WhisperModel
import com.example.myapplication.media.subtitles.whisper.WhisperProgress
import com.example.myapplication.media.subtitles.whisper.WhisperStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleMenuTest {
    private val noOs = OpenSubtitlesUi(configured = false, offers = emptyList(), searching = false)
    private fun whisper(state: ModelState = ModelState.Absent, progress: WhisperProgress? = null, recommended: WhisperModel = WhisperModel.SMALL) =
        WhisperUi(true, WhisperModel.SMALL, state, recommended, WhisperLanguage.AUTO, progress, showing = false, durationKnown = true)

    private val ready = ModelState.Ready(File("m"))
    private val track = SubtitleOption("0:0", "English", true, 0, 0)

    private fun labels(options: List<SubtitleOption>) = options.map { it.label }
    private fun selected(options: List<SubtitleOption>) = options.filter { it.isSelected }.map { it.label }

    @Test
    fun `root always offers OpenSubtitles and generation, even without built-in tracks`() {
        val root = subtitleMenu(SubtitlePage.ROOT, emptyList(), noOs, whisper(), ru = true)
        assertEquals(listOf("Выкл", "OpenSubtitles", "Генерация субтитров"), labels(root))
        assertTrue(root.first().isSelected)
        assertTrue("разделы не закрывают меню", root.drop(1).all { it.keepsMenuOpen })
        val withEmbedded = subtitleMenu(SubtitlePage.ROOT, listOf(track.copy(isSelected = false)), noOs, whisper(), ru = true)
        assertEquals(listOf("Выкл", "Встроенные · 1", "OpenSubtitles", "Генерация субтитров"), labels(withEmbedded))
        assertEquals(listOf("Выкл"), selected(withEmbedded))
    }

    @Test
    fun `exactly one source is selected at the root`() {
        fun root(embedded: List<SubtitleOption>, os: OpenSubtitlesUi, w: WhisperUi) =
            selected(subtitleMenu(SubtitlePage.ROOT, embedded, os, w, ru = true))

        assertEquals(listOf("Встроенные · 1"), root(listOf(track), noOs, whisper()))
        assertEquals(listOf("OpenSubtitles"), root(emptyList(), noOs.copy(active = true), whisper()))
        assertEquals(listOf("Генерация субтитров"), root(emptyList(), noOs, whisper().copy(showing = true)))
        // Показ генерации перекрывает всё остальное: ни встроенные, ни OpenSubtitles не остаются отмеченными.
        assertEquals(listOf("Генерация субтитров"), root(listOf(track), noOs.copy(active = true), whisper().copy(showing = true)))
        assertEquals(SubtitleSource.EMBEDDED, activeSubtitleSource(listOf(track), noOs.copy(active = true), whisper()))
        assertEquals(SubtitleSource.OFF, activeSubtitleSource(emptyList(), noOs, whisper()))
    }

    @Test
    fun `the open section rides up as a parent and keeps the id of its row`() {
        assertTrue(subtitleParents(SubtitlePage.ROOT, 0, true).isEmpty())

        val root = subtitleMenu(SubtitlePage.ROOT, listOf(track), noOs, whisper(), true)
        for (page in listOf(SubtitlePage.EMBEDDED, SubtitlePage.OPENSUBTITLES, SubtitlePage.WHISPER)) {
            val parent = subtitleParents(page, 1, true).single()
            assertEquals("page:ROOT", parent.action)
            assertEquals("родитель — та же строка, что и в корне", root.single { it.id == parent.id }.label, parent.label)
        }

        val translate = subtitleParents(SubtitlePage.TRANSLATE, 0, true)
        assertEquals(listOf("Генерация субтитров", "Перевод"), labels(translate))
        assertEquals(listOf("page:ROOT", "page:WHISPER"), translate.map { it.action })
        val generationPage = subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, whisper(ready), true)
        assertEquals("w-translate", translate.last().id)
        assertTrue("«Перевод» в родителях — та же строка, что на странице генерации", generationPage.any { it.id == "w-translate" })
        assertTrue("родители не дублируются в дочерних", subtitleMenu(SubtitlePage.TRANSLATE, emptyList(), noOs, whisper(), true).none { it.id == "w-translate" })
    }

    @Test
    fun `opensubtitles section is BYOK`() {
        assertEquals(listOf("Добавьте свой ключ в «Источниках»"), labels(subtitleMenu(SubtitlePage.OPENSUBTITLES, emptyList(), noOs, whisper(), true)))
        val offers = OpenSubtitlesUi(true, listOf(SubtitleOffer(7, "ru", "WEB", false)), searching = false)
        val page = subtitleMenu(SubtitlePage.OPENSUBTITLES, emptyList(), offers, whisper(), true)
        assertEquals("7", page[0].externalKey)
    }

    @Test
    fun `without a model an OpenRouter key recognizes in the cloud, the model stays an offline option`() {
        val cloud = whisper(recommended = WhisperModel.SMALL).copy(cloudAvailable = true)
        assertEquals(
            listOf("Через OpenRouter · Whisper Large V3 Turbo", "Оригинал", "Перевод", "Язык речи: определить", "Скачать модель · Обычная · 145 МБ — без сети"),
            labels(subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, cloud, true)),
        )
        // Без нативного движка (не arm64) облако всё равно работает, скачивать нечего.
        val noEngine = cloud.copy(engineAvailable = false)
        assertEquals(
            listOf("Через OpenRouter · Whisper Large V3 Turbo", "Оригинал", "Перевод", "Язык речи: определить"),
            labels(subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, noEngine, true)),
        )
        // Скачанная модель важнее облака.
        val local = cloud.copy(modelState = ready)
        assertEquals(listOf("Оригинал", "Перевод", "Язык речи: определить", "Удалить модель"), labels(subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, local, true)))
    }

    @Test
    fun `generation walks from download to original or translation`() {
        val absent = subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, whisper(recommended = WhisperModel.BASE), true)
        assertEquals(
            listOf("Скачать модель · Обычная · 145 МБ", "Для этого телефона лучше лёгкая модель", "Скачать модель · Лёгкая · 51 МБ"),
            labels(absent),
        )
        assertEquals(SubtitleMenuAction.DownloadModel(WhisperModel.BASE), SubtitleMenuAction.decode(absent[2].action))

        val downloading = subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, whisper(ModelState.Downloading(95_000_000, 190_000_000)), true)
        assertEquals("Загрузка модели 50%", downloading[0].label)

        val fresh = subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, whisper(ready), true)
        assertEquals(listOf("Оригинал", "Перевод", "Язык речи: определить", "Удалить модель"), labels(fresh))
        assertEquals(SubtitleMenuAction.Generate, SubtitleMenuAction.decode(fresh[0].action))
        assertFalse("запуск закрывает меню — распознавание идёт в фоне", fresh[0].keepsMenuOpen)
        assertEquals(SubtitleMenuAction.Open(SubtitlePage.TRANSLATE), SubtitleMenuAction.decode(fresh[1].action))
        assertTrue("«Перевод» только открывает список языков", fresh[1].keepsMenuOpen)

        val running = WhisperProgress(WhisperStatus.RUNNING, listOf(SubtitleCue(0, 1000, "Привет")), 30_000, 120_000, "ru")
        val live = subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, whisper(ready, running), true)
        assertEquals(listOf("Оригинал", "Перевод", "Распознано 25%", "Остановить", "Язык речи: определить", "Удалить модель"), labels(live))
        assertEquals("идёт распознавание — «Оригинал» только показывает", SubtitleMenuAction.Show, SubtitleMenuAction.decode(live[0].action))

        val done = running.copy(status = WhisperStatus.DONE, coveredMs = 120_000)
        val finished = subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, whisper(ready, done), true)
        assertEquals(SubtitleMenuAction.Show, SubtitleMenuAction.decode(finished[0].action))
    }

    @Test
    fun `original and translation are told apart by the chosen language`() {
        val original = whisper(ready).copy(showing = true)
        val originalPage = subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, original, true)
        assertEquals(listOf("Оригинал"), selected(originalPage))

        val translated = original.copy(translateTo = "es")
        val translatedPage = subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, translated, true)
        assertEquals(listOf("Перевод"), selected(translatedPage))
        assertEquals(listOf("Испанский"), selected(subtitleMenu(SubtitlePage.TRANSLATE, emptyList(), noOs, translated, true)))
    }

    @Test
    fun `translation page lists every language and closes the menu on pick`() {
        val page = subtitleMenu(SubtitlePage.TRANSLATE, emptyList(), noOs, whisper(ready), true)
        assertEquals(SubtitleLanguages.all.size, page.size)
        assertEquals("Албанский", page.first().label)
        assertEquals("Японский", page.last().label)
        assertTrue(page.none { it.isSelected })
        assertTrue(page.none { it.keepsMenuOpen })
        val spanish = page.single { it.label == "Испанский" }
        assertEquals(SubtitleMenuAction.Translate("es"), SubtitleMenuAction.decode(spanish.action))
        // По-английски — по алфавиту английских названий.
        val en = subtitleMenu(SubtitlePage.TRANSLATE, emptyList(), noOs, whisper(ready), false)
        assertEquals(en.map { it.label }.sorted(), en.map { it.label })
        assertTrue(en.any { it.label == "Spanish" })
    }

    @Test
    fun `language table has unique two-letter codes and unique names`() {
        val all = SubtitleLanguages.all
        assertEquals(all.size, all.map { it.code }.toSet().size)
        assertEquals(all.size, all.map { it.nameRu }.toSet().size)
        assertTrue(all.all { it.code.length == 2 && it.code == it.code.lowercase() })
        assertEquals("Русский", SubtitleLanguages.byCode("ru")?.nameRu)
    }

    @Test
    fun `english is a plain choice without a pack and carries the single selection mark`() {
        val packs = mapOf("en" to PackStatus.Ready, "de" to PackStatus.Missing)
        val ui = whisper(ready).copy(packs = packs, showing = true, translateTo = "en")
        val page = subtitleMenu(SubtitlePage.TRANSLATE, emptyList(), noOs, ui, true)
        val english = page.single { it.id == "tr:en" }
        assertNull("у английского нет значка загрузки", english.pack)
        assertEquals(SubtitleMenuAction.Translate("en"), SubtitleMenuAction.decode(english.action))
        assertEquals("выбран ровно один язык", listOf("Английский"), page.filter { it.isSelected }.map { it.label })
    }

    @Test
    fun `language plates show the pack state and only a ready pack starts translation`() {
        val packs = mapOf(
            "es" to PackStatus.Ready,
            "de" to PackStatus.Missing,
            "fr" to PackStatus.Loading(0.4f),
        )
        val page = subtitleMenu(SubtitlePage.TRANSLATE, emptyList(), noOs, whisper(ready).copy(packs = packs), true)
        fun plate(code: String) = page.single { it.id == "tr:$code" }

        assertEquals(SubtitleMenuAction.Translate("es"), SubtitleMenuAction.decode(plate("es").action))
        assertNull("у готового пакета значка нет", plate("es").pack)
        assertFalse("выбор готового языка закрывает меню", plate("es").keepsMenuOpen)

        assertEquals(PackBadgeKind.DOWNLOAD, plate("de").pack?.kind)
        assertEquals(SubtitleMenuAction.DownloadPack("de"), SubtitleMenuAction.decode(plate("de").action))
        assertTrue("загрузка не закрывает меню", plate("de").keepsMenuOpen)

        assertEquals(PackBadge(PackBadgeKind.LOADING, 0.4f), plate("fr").pack)
        assertEquals(SubtitleMenuAction.CancelPack("fr"), SubtitleMenuAction.decode(plate("fr").action))

        assertEquals(PackBadgeKind.SOON, plate("ja").pack?.kind)
        assertEquals(SubtitleMenuAction.None, SubtitleMenuAction.decode(plate("ja").action))
        assertTrue(plate("ja").keepsMenuOpen)
        // Языки с пакетом в хранилище идут первыми, «скоро» — в конце.
        val firstSoon = page.indexOfFirst { it.pack?.kind == PackBadgeKind.SOON }
        assertTrue(page.take(firstSoon).none { it.pack?.kind == PackBadgeKind.SOON })
        assertTrue(page.drop(firstSoon).all { it.pack?.kind == PackBadgeKind.SOON })
        assertEquals(SubtitleLanguages.all.size, page.size)
    }

    @Test
    fun `generation without the native engine says so`() {
        val page = subtitleMenu(SubtitlePage.WHISPER, emptyList(), noOs, whisper().copy(engineAvailable = false), true)
        assertEquals(listOf("Недоступно в этой сборке"), labels(page))
    }
}
