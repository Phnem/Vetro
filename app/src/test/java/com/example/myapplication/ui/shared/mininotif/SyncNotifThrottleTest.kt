package com.example.myapplication.ui.shared.mininotif

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncNotifThrottleTest {
    private val gap = SyncNotifThrottle.MIN_GAP_MS

    @Test
    fun `first ever show is allowed`() = assertTrue(SyncNotifThrottle.allowed(0L, 1_000L))

    @Test
    fun `second show inside thirty minutes is suppressed`() =
        assertFalse(SyncNotifThrottle.allowed(lastShownAt = 10_000L, now = 10_000L + gap - 1))

    @Test
    fun `show after thirty minutes is allowed`() =
        assertTrue(SyncNotifThrottle.allowed(lastShownAt = 10_000L, now = 10_000L + gap))

    @Test
    fun `clock moved back does not block the plate forever`() =
        assertTrue(SyncNotifThrottle.allowed(lastShownAt = 50_000L, now = 10_000L))
}
