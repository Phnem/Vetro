package com.example.myapplication.ui.shared.mininotif

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WittyLoadingTest {

    @Test
    fun phrasesGoRoundInOrderAndWrap() {
        val first = WittyLoading.phrase(0, russian = true)
        assertEquals("Листаем каталоги", first)
        // Шесть фраз, седьмая — снова первая.
        assertEquals(first, WittyLoading.phrase(6, russian = true))
        assertEquals(WittyLoading.phrase(5, russian = false), WittyLoading.phrase(-1, russian = false))
    }

    @Test
    fun neighbouringPhrasesDiffer() {
        for (i in 0 until 12) {
            assertNotEquals(WittyLoading.phrase(i, true), WittyLoading.phrase(i + 1, true))
            assertNotEquals(WittyLoading.phrase(i, false), WittyLoading.phrase(i + 1, false))
        }
    }

    @Test
    fun phrasesCarryNoEllipsis() {
        // Многоточие рисует остров волной; в самой фразе его быть не должно.
        for (i in 0 until 6) {
            assertFalse(WittyLoading.phrase(i, true).contains("."))
            assertFalse(WittyLoading.phrase(i, false).contains("."))
        }
    }
}
