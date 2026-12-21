package com.example.myapplication.support

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.example.myapplication.support.SupportReminderPolicy.DAY
import kotlin.random.Random
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportMascotTest {
    private val clock = object : SupportClock {
        override fun wallMillis() = 100 * DAY
        override fun elapsedMillis() = DAY
        override fun bootCount() = 1
        override fun epochDay(wall: Long) = wall / DAY
    }
    private val store = SupportReminderStore(object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    })

    @Test
    fun `three visible seconds select once and early dismissal preserves history`() = runBlocking {
        val manager = SupportReminderManager(store, this, clock)
        manager.debugPreview()
        val first = requireNotNull(manager.offer.value)
        first.visibleNanos = 2_999_999_999
        assertNull(manager.startTransformation(first))
        assertNull(store.lastCharacter(true))
        first.visibleNanos++
        val choice = requireNotNull(manager.startTransformation(first))
        assertEquals(choice.name, store.lastCharacter(true))
        manager.debugPreview()
        assertSame(first, manager.offer.value)
        first.visibleNanos += 30_000_000_000
        assertEquals(choice, manager.startTransformation(first))
        manager.dismiss()
        manager.debugPreview()
        val short = requireNotNull(manager.offer.value)
        manager.dismiss()
        manager.debugPreview()
        short.visibleNanos = 3_000_000_000
        assertNull(manager.startTransformation(short))
        assertEquals(choice.name, store.lastCharacter(true))
        assertNull(manager.offer.value?.character)
    }

    @Test
    fun `real starts exclude the saved character across restarts and policy writes`() = runBlocking {
        var previous: SupportCharacter? = null
        val seen = mutableSetOf<SupportCharacter>()
        repeat(50) { index ->
            store.save(store.load().copy(
                firstLaunchAt = DAY, activeSessions = 5, activityScore = 50, sessionCounted = true,
                shownThisSession = false, nextEligibleAt = 0L,
            ))
            val manager = SupportReminderManager(store, this, clock, Random(index))
            assertFalse(manager.tryShow(safeContext = false))
            assertEquals(previous?.name, store.lastCharacter(false))
            assertTrue(manager.tryShow(safeContext = true))
            assertFalse(manager.tryShow(safeContext = true))
            val offer = requireNotNull(manager.offer.value)
            assertNull(offer.character)
            offer.visibleNanos = 3_001_000_000
            val current = requireNotNull(manager.startTransformation(offer))
            assertNotEquals(previous, current)
            seen += current
            previous = current
            assertEquals(index + 1, store.load().totalImpressions)
        }
        assertEquals(SupportCharacter.entries.toSet(), seen)
        assertEquals(4, seen.size)
    }

    @Test
    fun `preview is repeatable without changing real history or cooldowns`() = runBlocking {
        store.saveCharacter(false, SupportCharacter.Wick)
        val before = store.load()
        var previous: SupportCharacter? = null
        repeat(12) { index ->
            val manager = SupportReminderManager(store, this, clock, Random(42))
            manager.debugPreview()
            val offer = requireNotNull(manager.offer.value)
            assertEquals(listOf(SupportOption.DONATE, SupportOption.GITHUB), offer.options)
            offer.visibleNanos = 3_000_000_000
            val current = requireNotNull(manager.startTransformation(offer))
            assertNotEquals(previous, current)
            previous = current
            when (index % 3) {
                0 -> manager.dismiss()
                1 -> manager.donateClicked()
                else -> manager.githubClicked()
            }
            assertNull(manager.offer.value)
            assertEquals(before, store.load())
            assertEquals(SupportCharacter.Wick.name, store.lastCharacter(false))
        }
    }
}
