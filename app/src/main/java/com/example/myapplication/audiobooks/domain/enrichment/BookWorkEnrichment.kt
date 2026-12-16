package com.example.myapplication.audiobooks.domain.enrichment

import com.example.myapplication.audiobooks.catalog.BookCatalog
import com.example.myapplication.audiobooks.catalog.CatalogDetails
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.network.LookupResult
import com.example.myapplication.network.enrichment.BookEdition
import com.example.myapplication.network.enrichment.BookWork
import com.example.myapplication.network.enrichment.GoogleBooksClient
import com.example.myapplication.network.enrichment.OpenLibraryClient
import java.util.Locale
import kotlin.math.ln
import kotlinx.coroutines.CancellationException

/** Сколько записей каталога просматривается при поиске «той же» книги. */
private const val MATCH_CANDIDATES = 10
/** Скольким совпадениям задать вопрос «есть ли текст». */
private const val READ_CANDIDATES = 3

/**
 * Произведение за озвучкой: Work → Edition → Narration. Источник аудиокниги знает озвучку; Open
 * Library — произведение (оригинальное название, год первого издания) и издание на языке книги
 * (ISBN, обложка). Описание добирается, только если его нет у источника.
 */
data class BookWorkInfo(
    val workKey: String,
    /** Название произведения, если оно другое («三体» у «Задачи трёх тел»). */
    val originalTitle: String?,
    val firstPublishYear: Int?,
    val editionCount: Int,
    val edition: BookEdition?,
    val coverUrl: String?,
    /** Только когда у источника описания нет. */
    val description: String?,
    /** Карточка книги из каталога Vetro (жанры, серия, оценка…), если книга там найдена. */
    val catalog: CatalogDetails? = null,
    /** Жанры каталога на языке интерфейса (канонические названия, без шума источников). */
    val genres: List<String> = emptyList(),
    /** «Ойкумена · 2» — серия каталога на языке интерфейса. */
    val seriesLine: String? = null,
)

class BookWorkEnrichment(
    private val openLibrary: OpenLibraryClient,
    private val googleBooks: GoogleBooksClient,
    /** Каталог Vetro — первый источник подробностей: свои описание, жанры, серия и оригинал раньше внешних сайтов. */
    private val catalog: BookCatalog? = null,
) {
    /**
     * Каталог Vetro первым (описание на языке интерфейса, оригинальное название, год, жанры, серия), потом Open Library и
     * Google Books — за тем, чего в каталоге нет (издание, обложка) и за описанием, если своего нет.
     */
    suspend fun lookup(
        title: String,
        authors: List<String>,
        sourceDescription: String?,
        language: AppLanguage,
    ): BookWorkInfo? {
        val english = language != AppLanguage.RU
        val own = catalogDetails(title, authors)
        val ownDescription = own?.descriptionFor(english)
        val sourceText = sourceDescription?.takeIf { it.isNotBlank() }
        val external = lookupExternal(title, authors, sourceText ?: ownDescription, language)
        if (own == null) return external
        val base = external ?: BookWorkInfo(
            workKey = "vetro:${own.vid}", originalTitle = null, firstPublishYear = null, editionCount = 0,
            edition = null, coverUrl = null, description = null,
        )
        return base.copy(
            originalTitle = own.originalTitle?.takeIf { BookWorkMatching.normalize(it) != BookWorkMatching.normalize(title) }
                ?: base.originalTitle,
            firstPublishYear = own.year ?: base.firstPublishYear,
            description = if (sourceText == null) ownDescription ?: base.description else null,
            catalog = own,
            genres = own.genreLabels(english),
            seriesLine = own.seriesLine(english),
        )
    }

    /**
     * Id книги каталога, которую можно читать; null — текста нет. Одно произведение лежит в каталоге под
     * несколькими записями (издания, оригинал), поэтому смотрим несколько совпадений, а не первое.
     */
    suspend fun readableId(title: String, authors: List<String>): String? {
        val cat = catalog ?: return null
        if (BookWorkMatching.normalize(title).isBlank()) return null
        return try {
            cat.search(title, MATCH_CANDIDATES)
                .filter { b ->
                    BookWorkMatching.sameAsCatalog(title, authors, listOfNotNull(b.ru, b.en), listOfNotNull(b.ruAuthor, b.enAuthor))
                }
                .take(READ_CANDIDATES)
                .firstOrNull { cat.details(it.vid)?.hasText == true }
                ?.vid
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** Та же книга в каталоге: совпало название (без скобок и подзаголовка) и хотя бы одно слово автора. */
    private suspend fun catalogDetails(title: String, authors: List<String>): CatalogDetails? {
        val cat = catalog ?: return null
        if (BookWorkMatching.normalize(title).isBlank()) return null
        return try {
            val hit = cat.search(title, MATCH_CANDIDATES).firstOrNull { b ->
                BookWorkMatching.sameAsCatalog(title, authors, listOfNotNull(b.ru, b.en), listOfNotNull(b.ruAuthor, b.enAuthor))
            }
            hit?.let { cat.details(it.vid) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun lookupExternal(
        title: String,
        authors: List<String>,
        sourceDescription: String?,
        language: AppLanguage,
    ): BookWorkInfo? {
        val works = (openLibrary.searchWorks(title) as? LookupResult.Found)?.value ?: return null
        val work = BookWorkMatching.best(works, title, authors) ?: return null
        val edition = work.matchedEdition
        val description = if (sourceDescription.isNullOrBlank()) describe(work, edition, language) else null
        val coverId = edition?.coverIds?.firstOrNull() ?: work.coverId
        return BookWorkInfo(
            workKey = work.key,
            originalTitle = work.title.takeIf { BookWorkMatching.normalize(it) != BookWorkMatching.normalize(title) },
            firstPublishYear = work.firstPublishYear,
            editionCount = work.editionCount,
            edition = edition,
            coverUrl = coverId?.let { OpenLibraryClient.coverUrl(it) },
            description = description,
        )
    }

    /** Только обложка произведения (для «обновить обложку»): без описания и лишних запросов Google Books. */
    suspend fun coverUrl(title: String, authors: List<String>): String? {
        val works = (openLibrary.searchWorks(title) as? LookupResult.Found)?.value ?: return null
        val work = BookWorkMatching.best(works, title, authors) ?: return null
        val coverId = work.matchedEdition?.coverIds?.firstOrNull() ?: work.coverId
        return coverId?.let { OpenLibraryClient.coverUrl(it) }
    }

    /**
     * Описание на языке интерфейса: Google Books по ISBN издания (у русских изданий — русская
     * аннотация), затем описание произведения Open Library — оно почти всегда английское, поэтому
     * только для английского интерфейса.
     */
    private suspend fun describe(work: BookWork, edition: BookEdition?, language: AppLanguage): String? {
        val ui = if (language == AppLanguage.RU) "ru" else "en"
        val isbn = edition?.isbn13?.firstOrNull() ?: edition?.isbn10?.firstOrNull()
        if (isbn != null) {
            val volume = (googleBooks.byIsbn(isbn) as? LookupResult.Found)?.value
                ?.takeIf { BookWorkMatching.sameBook(it.title, listOfNotNull(edition?.title, work.title)) }
            volume?.description?.takeIf { volume.language == null || volume.language == ui }?.let { return it }
        }
        if (ui != "en") return null
        return (openLibrary.work(work.key) as? LookupResult.Found)?.value?.description
    }
}

/** Выбор произведения из выдачи поиска: совпадение названия обязательно, автор и число изданий — ранг. */
internal object BookWorkMatching {

    fun best(works: List<BookWork>, title: String, authors: List<String>): BookWork? {
        val wanted = normalize(title)
        if (wanted.isBlank()) return null
        val authorWords = authors.flatMap(::words).toSet()
        return works
            .filter { w -> normalize(w.title) == wanted || w.matchedEdition?.title?.let(::normalize) == wanted }
            .maxByOrNull { w ->
                val overlap = w.authors.flatMap(::words).count { it in authorWords }
                // Совпавший автор важнее популярности; у пустышек (0 изданий, чужой автор) ранг ниже.
                overlap * 10.0 + ln(1.0 + w.editionCount)
            }
    }

    /**
     * «Задача трёх тел (The Three-Body Problem Series Book 1)» → «задача трех тел». Подзаголовок после
     * двоеточия и скобки отбрасываются: «The Dark Forest (… Book 2)» не совпадёт с «The Three-Body
     * Problem», а «Dune: Deluxe Edition» — совпадёт с «Dune».
     */
    /**
     * Google Books по ISBN иногда отдаёт чужую книгу (на ISBN «Задачи трёх тел» — сборник стихов):
     * описание берётся, только если название тома совпадает с изданием или произведением.
     */
    fun sameBook(volumeTitle: String, titles: List<String>): Boolean {
        val volume = normalize(volumeTitle)
        return volume.isNotBlank() && titles.any { normalize(it) == volume }
    }

    fun normalize(text: String): String = text
        .lowercase(Locale.ROOT)
        .replace('ё', 'е')
        .replace(Regex("""\([^)]*\)|\[[^\]]*\]"""), " ")
        .substringBefore(':')
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()

    fun words(name: String): List<String> = normalize(name).split(' ').filter { it.length > 1 }

    /**
     * «Та же книга» в каталоге Vetro: название (без скобок и подзаголовка) совпало с одним из названий записи и есть
     * общее слово автора. Автор книги неизвестен — хватает названия.
     */
    fun sameAsCatalog(title: String, authors: List<String>, catalogTitles: List<String>, catalogAuthors: List<String>): Boolean {
        val wanted = normalize(title)
        if (wanted.isBlank() || catalogTitles.none { normalize(it) == wanted }) return false
        val authorWords = authors.flatMap(::words).toSet()
        return authorWords.isEmpty() || catalogAuthors.flatMap(::words).any { it in authorWords }
    }
}
