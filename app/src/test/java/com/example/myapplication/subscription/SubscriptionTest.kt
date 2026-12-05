package com.example.myapplication.subscription

import com.example.myapplication.media.subtitles.cloud.CloudStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionTest {
    @Test
    fun `token goes after the hash and never into the query`() {
        val url = SubscriptionSite.url("va_abc123XYZ.sig-1_2")!!
        assertEquals("${SubscriptionSite.PAGE}#token=va_abc123XYZ.sig-1_2", url)
        assertTrue("?" !in url)
    }

    @Test
    fun `missing or foreign tokens do not open the page`() {
        assertNull(SubscriptionSite.url(null))
        assertNull(SubscriptionSite.url("   "))
        assertNull(SubscriptionSite.url("vk_pro_abcdefgh"))
        assertNull(SubscriptionSite.url("va_short"))
        assertNull(SubscriptionSite.url("va_abc def12345"))
        assertNull(SubscriptionSite.url("va_abc12345&x=1"))
    }

    @Test
    fun `subtitle follows the server status`() {
        val ru = SubscriptionStrings(ru = true)
        assertTrue(ru.subtitle(CloudStatus.Entitled("ultra", 3, 40), false).startsWith("Активна: Ultra"))
        assertEquals("Подписка скоро запустится", ru.subtitle(CloudStatus.Disabled, false))
        assertEquals("Нет связи с сервером", ru.subtitle(CloudStatus.Unavailable, false))
        assertTrue(ru.subtitle(CloudStatus.NotEntitled, true).startsWith("Не удалось подтвердить"))
        assertEquals("Active: Pro. Renew or change", SubscriptionStrings(ru = false).subtitle(CloudStatus.Entitled("pro", 0, 10), false))
    }
}
