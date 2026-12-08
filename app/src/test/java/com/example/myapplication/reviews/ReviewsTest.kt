package com.example.myapplication.reviews

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewsTest {
    private val json = Json { ignoreUnknownKeys = true }

    private val page = """{
        "summary": {"count": 3, "rated": 2, "avg": 8.5, "hist": [0,0,0,0,0,0,0,1,0,1]},
        "items": [
            {"id": 12, "rating": 100, "text": "Masterpiece", "original": "Шедевр", "lang": "ru", "translated": true, "spoiler": false, "watched": 24, "total": null, "at": 1800000000000},
            {"id": 11, "rating": 70, "text": "Концовка сильная", "lang": "ru", "translated": false, "spoiler": true, "watched": null, "total": null, "at": 1799999000000},
            {"id": 10, "rating": null, "text": "Без оценки", "lang": "ru", "translated": false, "spoiler": false, "watched": null, "total": null, "at": 1799990000000},
            {"id": 9, "rating": 50, "text": "   ", "lang": "ru", "translated": false, "spoiler": false}
        ],
        "next": "1799990000000:10"
    }"""

    @Test fun `page is parsed with summary, translated flag, original text and cursor, blank texts dropped`() {
        val parsed = parseReviewPage(json, page)
        assertEquals(3, parsed.summary.count)
        assertEquals(2, parsed.summary.rated)
        assertEquals(8.5, parsed.summary.average!!, 0.0)
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 1, 0, 1), parsed.summary.histogram)
        assertEquals(listOf(12L, 11L, 10L), parsed.items.map { it.id })
        val first = parsed.items[0]
        assertTrue(first.translated)
        assertEquals("Шедевр", first.original)
        assertEquals(100, first.rating)
        assertEquals(24, first.watched)
        assertTrue(parsed.items[1].spoiler)
        assertNull(parsed.items[2].rating)
        assertEquals("1799990000000:10", parsed.next)
    }

    @Test fun `empty title gives an empty page with a ten-bucket histogram`() {
        val parsed = parseReviewPage(json, """{"summary":{"count":0,"rated":0,"avg":null,"hist":[]},"items":[],"next":null}""")
        assertEquals(0, parsed.summary.count)
        assertNull(parsed.summary.average)
        assertEquals(List(10) { 0 }, parsed.summary.histogram)
        assertTrue(parsed.items.isEmpty())
        assertNull(parsed.next)
    }

    @Test fun `publish answers map to outcomes the screen can explain`() {
        assertEquals(PublishOutcome.Published(true), parsePublishOutcome(json, 201, """{"ok":true,"spoiler":true}"""))
        assertEquals(PublishOutcome.Published(false), parsePublishOutcome(json, 200, """{"ok":true,"updated":true}"""))
        assertEquals(PublishOutcome.Rejected("slur"), parsePublishOutcome(json, 422, """{"error":"rejected","reason":"slur"}"""))
        assertEquals(PublishOutcome.Rejected("insult"), parsePublishOutcome(json, 422, "not json"))
        assertEquals(PublishOutcome.AccountRequired, parsePublishOutcome(json, 401, """{"error":"account_invalid"}"""))
        assertEquals(PublishOutcome.Pending, parsePublishOutcome(json, 202, """{"ok":true,"pending":true,"spoiler":false}"""))
        assertEquals(PublishOutcome.Busy, parsePublishOutcome(json, 503, """{"error":"reviews_unavailable"}"""))
        assertEquals(PublishOutcome.Busy, parsePublishOutcome(json, 429, """{"error":"rate_limited"}"""))
        assertEquals(PublishOutcome.Failed, parsePublishOutcome(json, 500, ""))
    }

    @Test fun `the share question is asked once per text and never for an already shared title`() {
        val text = "Концовка сильная"
        assertTrue(shouldOfferReview(ReviewShareState.None, text))
        assertFalse(shouldOfferReview(ReviewShareState.Shared, text))
        val declined = ReviewShareState.Declined(ReviewShareStore.hashOf(text))
        assertFalse("same text after a refusal", shouldOfferReview(declined, text))
        assertFalse("whitespace around the same text", shouldOfferReview(declined, "  $text "))
        assertTrue("a different text gets a new question", shouldOfferReview(declined, "Пересмотрел — уже не так"))
    }

    @Test fun `stored share state round-trips through its preference string`() {
        assertEquals(ReviewShareState.None, ReviewShareStore.decode(null))
        assertEquals(ReviewShareState.Shared, ReviewShareStore.decode("shared"))
        assertEquals(ReviewShareState.Declined("1a2b"), ReviewShareStore.decode("declined:1a2b"))
        assertEquals(ReviewShareState.None, ReviewShareStore.decode("garbage"))
    }

    @Test fun `russian plural forms follow the 1, 2-4, 5-20 rule with the 11-14 exception`() {
        fun forms(n: Int) = com.example.myapplication.ui.details.pluralRu(n, "отзыв", "отзыва", "отзывов")
        assertEquals("отзыв", forms(1))
        assertEquals("отзыва", forms(3))
        assertEquals("отзывов", forms(5))
        assertEquals("отзывов", forms(11))
        assertEquals("отзыв", forms(21))
        assertEquals("отзыва", forms(22))
        assertEquals("отзывов", forms(112))
    }
}
