package com.example.myapplication.media.subtitles

import com.example.myapplication.localplayer.ui.SubtitleOption
import com.example.myapplication.media.subtitles.cloud.CloudFailure
import com.example.myapplication.media.subtitles.cloud.CloudSource
import com.example.myapplication.media.subtitles.cloud.WyzieOffer
import com.example.myapplication.media.subtitles.cloud.cloudTrackKey
import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import com.example.myapplication.media.subtitles.whisper.WhisperProgress
import com.example.myapplication.media.subtitles.whisper.WhisperStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleMenuTest {
    private val noOs = OpenSubtitlesUi(configured = false, offers = emptyList(), searching = false)
    private val track = SubtitleOption("0:0", "English", true, 0, 0, language = "en")
    private val russian = SubtitleOption("0:1", "Russian [Lib]", false, 0, 1, language = "ru")
    private val wyzieEn = WyzieOffer("ref-en", "en", "WEB", false)
    private val wyzieJa = WyzieOffer("ref-ja", "ja", null, false)

    /** Есть ключ с распознаванием речи, длительность известна. */
    private fun whisper(progress: WhisperProgress? = null) = WhisperUi(available = true, progress = progress, durationKnown = true)
    private fun cloud(vararg offers: WyzieOffer, busy: String? = null, failure: CloudFailure? = null, searching: Boolean = false) =
        noOs.copy(cloud = CloudUi(busy = busy, wyzie = offers.toList(), sourcesEnabled = true, translate = true, searching = searching, failure = failure))

    private fun labels(options: List<SubtitleOption>) = options.map { it.label }
    private fun selected(options: List<SubtitleOption>) = options.filter { it.isSelected }.map { it.label }

    @Test
    fun `root has four rows in the agreed order, even without any tracks`() {
        val root = subtitleMenu(SubtitlePage.ROOT, emptyList(), noOs, whisper(), ru = true)
        assertEquals(listOf("Выкл", "Поиск субтитров", "Генерация субтитров", "OpenSubtitles"), labels(root))
        assertTrue(root.first().isSelected)
        assertTrue("разделы не закрывают меню", root.drop(1).all { it.keepsMenuOpen })
        assertEquals(
            listOf("Off", "Search subtitles", "Generate subtitles", "OpenSubtitles"),
            labels(subtitleMenu(SubtitlePage.ROOT, emptyList(), noOs, whisper(), ru = false)),
        )
    }

    @Test
    fun `exactly one source is selected at the root`() {
        fun root(embedded: List<SubtitleOption>, os: OpenSubtitlesUi, w: WhisperUi) =
            selected(subtitleMenu(SubtitlePage.ROOT, embedded, os, w, ru = true))

        assertEquals(listOf("Поиск субтитров"), root(listOf(track), noOs, whisper()))
        assertEquals(listOf("OpenSubtitles"), root(emptyList(), noOs.copy(active = true), whisper()))
        assertEquals(listOf("Генерация субтитров"), root(emptyList(), noOs, whisper().copy(showing = true)))
        // Показ генерации перекрывает всё остальное.
        assertEquals(listOf("Генерация субтитров"), root(listOf(track), noOs.copy(active = true), whisper().copy(showing = true)))
        // Файл Wyzie и ИИ-перевод файла серии — «Поиск», перевод распознанного — «Генерация».
        assertEquals(listOf("Поиск субтитров"), root(emptyList(), cloud().copy(cloud = CloudUi(searchActive = true)), whisper()))
        assertEquals(listOf("Генерация субтитров"), root(emptyList(), cloud().copy(cloud = CloudUi(generatedActive = true)), whisper()))
        assertEquals(SubtitleSource.SEARCH, activeSubtitleSource(listOf(track), noOs.copy(active = true), whisper()))
        assertEquals(SubtitleSource.OFF, activeSubtitleSource(emptyList(), noOs, whisper()))
    }

    @Test
    fun `the open section rides up as a parent and keeps the id of its row`() {
        assertTrue(subtitleParents(SubtitlePage.ROOT, true).isEmpty())
        val root = subtitleMenu(SubtitlePage.ROOT, emptyList(), noOs.copy(sync = com.example.myapplication.media.subtitles.sync.SyncState.Idle), whisper(), true)
        for (page in listOf(SubtitlePage.SEARCH, SubtitlePage.GENERATE, SubtitlePage.OPENSUBTITLES, SubtitlePage.SYNC)) {
            val parent = subtitleParents(page, true).single()
            assertEquals("page:ROOT", parent.action)
            assertEquals("родитель — та же строка, что и в корне", root.single { it.id == parent.id }.label, parent.label)
        }
    }

    @Test
    fun `opensubtitles section is BYOK`() {
        assertEquals(listOf("Добавьте свой ключ в «Источниках»"), labels(subtitleMenu(SubtitlePage.OPENSUBTITLES, emptyList(), noOs, whisper(), true)))
        val offers = OpenSubtitlesUi(true, listOf(SubtitleOffer(7, "ru", "WEB", false)), searching = false)
        val page = subtitleMenu(SubtitlePage.OPENSUBTITLES, emptyList(), offers, whisper(), true)
        assertEquals("7", page[0].externalKey)
    }

    // ---- поиск субтитров ----

    @Test
    fun `search says why it is empty`() {
        fun only(ui: OpenSubtitlesUi) = labels(subtitleMenu(SubtitlePage.SEARCH, emptyList(), ui, whisper(), true))
        assertEquals(listOf("Поиск субтитров…"), only(cloud(searching = true)))
        assertEquals(listOf("Ничего не найдено. Попробуйте «Генерация субтитров»"), only(cloud()))
        assertEquals(listOf("В файле серии субтитров нет. Подключите ключ ИИ в настройках: он переведёт и сгенерирует их"), only(noOs))
    }

    @Test
    fun `server languages go first as direct picks, every other language is an AI translation of the best file`() {
        val page = subtitleMenu(SubtitlePage.SEARCH, emptyList(), cloud(wyzieJa, wyzieEn), whisper(), true)
        assertEquals(listOf("Английский", "Японский"), labels(page.take(2)))
        val en = page[0]
        assertEquals("search:en", en.action)
        assertEquals(CloudSource.Wyzie(wyzieEn).key.toString(), en.externalKey)
        assertFalse("выбор языка закрывает меню", en.keepsMenuOpen)
        assertEquals(SubtitleMenuAction.SearchLanguage("en"), SubtitleMenuAction.decode(en.action))

        val ai = page.drop(2)
        assertTrue(ai.all { it.label.endsWith(" · ИИ") })
        assertEquals(SubtitleLanguages.all.size - 2, ai.size)
        // Файл для перевода — английский: ключи дорожек строятся от него.
        val ru = ai.single { it.id == "ai:ru" }
        assertEquals("Русский · ИИ", ru.label)
        assertEquals(cloudTrackKey(CloudSource.Wyzie(wyzieEn).key, "ru").toString(), ru.externalKey)
        assertEquals(SubtitleMenuAction.SearchLanguage("ru"), SubtitleMenuAction.decode(ru.action))
        assertEquals("English · AI", subtitleMenu(SubtitlePage.SEARCH, emptyList(), cloud(wyzieJa), whisper(), false).first { it.id == "ai:en" }.label)
    }

    @Test
    fun `an embedded language is picked as the track itself, others fall to translation`() {
        val page = subtitleMenu(SubtitlePage.SEARCH, listOf(track, russian), cloud(), whisper(), true)
        assertEquals(listOf("Английский", "Русский"), labels(page.take(2)))
        val ru = page[1]
        assertNull("встроенная дорожка включается как дорожка, без действия", ru.action)
        assertEquals(0, ru.groupIndex)
        assertEquals(1, ru.trackIndex)
        assertTrue("выбранная дорожка помечена", page[0].isSelected)
        assertTrue(page.drop(2).all { it.action?.startsWith("search:") == true })
        // Без источника файла (только встроенные) ИИ-строки не знают ключа дорожки: перевод пойдёт через генерацию.
        assertNull(page.single { it.id == "ai:de" }.externalKey)
    }

    @Test
    fun `without the cloud only the languages already in the file are offered`() {
        val page = subtitleMenu(SubtitlePage.SEARCH, listOf(track, russian), noOs, whisper(), true)
        assertEquals(listOf("Английский", "Русский"), labels(page))
    }

    @Test
    fun `several tracks of one language keep their own names, tracks without a language go last`() {
        val signs = russian.copy(id = "0:2", label = "Russian (signs)", trackIndex = 2)
        val unknown = SubtitleOption("1:0", "Дорожка 3", false, 1, 0)
        val page = subtitleMenu(SubtitlePage.SEARCH, listOf(russian, signs, unknown), noOs, whisper(), true)
        assertEquals(listOf("Russian [Lib]", "Russian (signs)", "Дорожка 3"), labels(page))
    }

    @Test
    fun `a busy language and a failure are shown above the list`() {
        val busy = subtitleMenu(SubtitlePage.SEARCH, emptyList(), cloud(wyzieEn, busy = "de"), whisper(), true)
        assertEquals("Готовим: Немецкий…", busy.first().label)
        val failed = subtitleMenu(SubtitlePage.SEARCH, emptyList(), cloud(wyzieEn, failure = CloudFailure.RATE_LIMITED), whisper(), true)
        assertEquals("Слишком часто — подождите минуту", failed.first().label)
    }

    @Test
    fun `track languages are normalized to two letters`() {
        assertEquals("ru", iso2("rus"))
        assertEquals("ru", iso2("ru-RU"))
        assertEquals("en", iso2("eng"))
        assertEquals("fr", iso2("fre"))
        assertEquals("zh", iso2("zh"))
        assertNull(iso2(null))
        assertNull(iso2(" "))
        assertNull(iso2("und"))
    }

    // ---- генерация ----

    @Test
    fun `generation needs a speech key and the video length`() {
        assertEquals(
            listOf("Для генерации нужен ключ ИИ с распознаванием речи: подключите его в настройках"),
            labels(subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, WhisperUi(), true)),
        )
        assertEquals(
            listOf("Ждём длительность видео…"),
            labels(subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, WhisperUi(available = true), true)),
        )
    }

    @Test
    fun `generation offers the original and every language, closing the menu on pick`() {
        val page = subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, whisper(), true)
        assertEquals("Оригинал", page.first().label)
        assertEquals(SubtitleMenuAction.Generate(null), SubtitleMenuAction.decode(page.first().action))
        assertEquals(SubtitleLanguages.all.size + 1, page.size)
        val spanish = page.single { it.label == "Испанский" }
        assertEquals(SubtitleMenuAction.Generate("es"), SubtitleMenuAction.decode(spanish.action))
        assertTrue(page.none { it.keepsMenuOpen || it.isSelected })
        // По-английски — по алфавиту английских названий.
        val en = subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, whisper(), false).drop(1)
        assertEquals(en.map { it.label }.sorted(), en.map { it.label })
    }

    @Test
    fun `generation shows progress while running and only shows the result once finished`() {
        val running = WhisperProgress(WhisperStatus.RUNNING, listOf(SubtitleCue(0, 1000, "Привет")), 30_000, 120_000, "ru")
        val live = subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, whisper(running), true)
        assertEquals(listOf("Распознано 25%", "Остановить", "Оригинал"), labels(live.take(3)))
        assertEquals("идёт распознавание — «Оригинал» только показывает", SubtitleMenuAction.Show, SubtitleMenuAction.decode(live[2].action))
        assertEquals(SubtitleMenuAction.Stop, SubtitleMenuAction.decode(live[1].action))

        val done = running.copy(status = WhisperStatus.DONE, coveredMs = 120_000)
        val finished = subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, whisper(done), true)
        assertEquals(SubtitleMenuAction.Show, SubtitleMenuAction.decode(finished[0].action))

        val fresh = subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, whisper(), true)
        assertEquals(SubtitleMenuAction.Generate(null), SubtitleMenuAction.decode(fresh[0].action))
    }

    @Test
    fun `the chosen target is marked and a finished translation switches on as a track`() {
        val original = whisper().copy(showing = true)
        assertEquals(listOf("Оригинал"), selected(subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, original, true)))

        val spanish = original.copy(target = "es", generatedSourceKey = 10_000_000_001L)
        val page = subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, spanish, true)
        assertEquals(listOf("Испанский"), selected(page))
        assertEquals(cloudTrackKey(10_000_000_001L, "es").toString(), page.single { it.label == "Испанский" }.externalKey)

        val translating = whisper().copy(target = "es", translating = true)
        val wait = subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, translating, true)
        assertEquals("Переводим готовый текст ИИ…", wait.first().label)
        assertEquals(listOf("Испанский"), selected(wait))
    }

    @Test
    fun `a failed generation says why`() {
        val failed = WhisperProgress(WhisperStatus.FAILED, emptyList(), 0, 60_000, null)
        val page = subtitleMenu(SubtitlePage.GENERATE, emptyList(), noOs, whisper(failed).copy(failure = CloudFailure.NO_KEY), true)
        assertEquals("Подключите ключ ИИ в настройках", page.first().label)
    }

    @Test
    fun `language table has unique two-letter codes and unique names`() {
        val all = SubtitleLanguages.all
        assertEquals(all.size, all.map { it.code }.toSet().size)
        assertEquals(all.size, all.map { it.nameRu }.toSet().size)
        assertTrue(all.all { it.code.length == 2 && it.code == it.code.lowercase() })
        assertEquals("Русский", SubtitleLanguages.byCode("ru")?.nameRu)
    }
}
