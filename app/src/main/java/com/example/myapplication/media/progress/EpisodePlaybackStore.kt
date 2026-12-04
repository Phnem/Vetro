package com.example.myapplication.media.progress

import com.example.myapplication.network.AppStoreJson
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.security.MessageDigest

@Serializable
data class PlaybackEpisodeKey(
    val season: Int,
    val episode: Int,
)

@Serializable
data class EpisodePlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = 0L,
    /**
     * Сколько раз серию пересматривали после досмотра (см. [REWATCH_GAP_MS]). Считается на
     * устройстве: в облачную строку прогресса поле не входит, при слиянии берётся большее.
     */
    val rewatchCount: Int = 0,
    /**
     * Ручная отметка «не смотрел». Нужна поверх позиции: серию, лежащую не дальше отметки
     * «просмотрено до» (счётчик серий), одним обнулением позиции её не снять. Только на
     * устройстве, как и [rewatchCount]; любая запись воспроизведения создаёт запись заново и
     * отметку снимает.
     */
    val unwatched: Boolean = false,
) {
    val fraction: Float
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        } else {
            0f
        }

    val watched: Boolean
        get() = !unwatched && isEpisodeWatched(positionMs, durationMs)
}

@Serializable
private data class PlaybackProgressEntry(
    val key: PlaybackEpisodeKey,
    val value: EpisodePlaybackProgress,
)

@Serializable
private data class PlaybackProgressSnapshot(
    val entries: List<PlaybackProgressEntry> = emptyList(),
)

/**
 * Per-title playback preferences in their own DataStore (`playback_prefs`).
 *
 * Progress is stored as one compact JSON snapshot per title so the episode menu can observe every
 * row with a single Flow. Preferred resolution is a separate integer preference and is also scoped
 * to the title.
 *
 * Раньше всё это лежало в общем `settings_prefs`: каждое сохранение позиции переписывало файл со
 * всеми настройками и будило всех подписчиков настроек. Ключи переезжают из [legacySettings] один
 * раз, при первом обращении (см. [ensureMigrated]).
 */
class EpisodePlaybackStore(
    private val store: DataStore<Preferences>,
    private val legacySettings: DataStore<Preferences>? = null,
) {
    private val json = AppStoreJson
    private val writeMutex = Mutex()
    private val migrationMutex = Mutex()

    @Volatile
    private var migrated = legacySettings == null

    /** Данные хранилища — после переезда ключей из настроек. */
    private val data: Flow<Preferences> = flow {
        ensureMigrated()
        emitAll(store.data)
    }

    private suspend fun edit(transform: suspend (MutablePreferences) -> Unit) {
        ensureMigrated()
        store.edit(transform)
    }

    /**
     * Переносит `episode_progress_*` и `episode_quality_*` из настроек. Сначала запись в новое
     * хранилище вместе с отметкой, потом удаление из старого: обрыв между шагами оставит в
     * настройках только мусор, но не потеряет прогресс.
     */
    private suspend fun ensureMigrated() {
        if (migrated) return
        migrationMutex.withLock {
            if (migrated) return
            val legacy = legacySettings ?: return
            if (store.data.first()[MIGRATED_KEY] != true) {
                val moved = legacy.data.first().asMap().filterKeys { key ->
                    key.name.startsWith(PROGRESS_PREFIX) || key.name.startsWith(QUALITY_PREFIX)
                }
                store.edit { preferences ->
                    for ((key, value) in moved) {
                        @Suppress("UNCHECKED_CAST")
                        preferences[key as Preferences.Key<Any>] = value
                    }
                    preferences[MIGRATED_KEY] = true
                }
                if (moved.isNotEmpty()) {
                    legacy.edit { preferences -> moved.keys.forEach { preferences.remove(it) } }
                }
            }
            migrated = true
        }
    }

    fun progressFlow(animeId: String): Flow<Map<PlaybackEpisodeKey, EpisodePlaybackProgress>> {
        val key = progressKey(animeId)
        return data.map { preferences ->
            decode(preferences[key])
        }.distinctUntilChanged()
            // Разбор JSON — не на главном потоке: подписчики сидят в композиции и VM.
            .flowOn(Dispatchers.Default)
    }

    fun episodeFlow(
        animeId: String,
        season: Int,
        episode: Int,
    ): Flow<EpisodePlaybackProgress?> {
        val target = PlaybackEpisodeKey(season, episode)
        return progressFlow(animeId)
            .map { it[target] }
            .distinctUntilChanged()
    }

    suspend fun saveProgress(
        animeId: String,
        season: Int,
        episode: Int,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (durationMs <= 0L) return
        val target = PlaybackEpisodeKey(season.coerceAtLeast(1), episode.coerceAtLeast(1))
        val normalized = EpisodePlaybackProgress(
            positionMs = positionMs.coerceIn(0L, durationMs),
            durationMs = durationMs,
            updatedAt = System.currentTimeMillis(),
        )
        val preferenceKey = progressKey(animeId)
        var becameWatched = false
        writeMutex.withLock {
            edit { preferences ->
                val current = decode(preferences[preferenceKey]).toMutableMap()
                val previous = current[target]
                becameWatched = previous?.watched != true && normalized.watched
                // Возврат: серия была досмотрена, прошёл перерыв, и её открыли заново с начала.
                // Вторая запись того же просмотра уже видит позицию «не досмотрено» и не считается.
                val restarted = previous != null && previous.watched &&
                    normalized.updatedAt - previous.updatedAt >= REWATCH_GAP_MS &&
                    normalized.positionMs.toDouble() / durationMs <= REWATCH_RESTART_FRACTION
                current[target] = normalized.copy(
                    rewatchCount = (previous?.rewatchCount ?: 0) + if (restarted) 1 else 0,
                )
                preferences[preferenceKey] = encode(current)
            }
        }
        if (becameWatched) reportWatched(animeId, listOf(target))
    }

    /** Досмотренные серии — очки активности для напоминания о поддержке (дедуп и суточный лимит — в нём). */
    private fun reportWatched(animeId: String, keys: Collection<PlaybackEpisodeKey>) {
        for (key in keys) {
            com.example.myapplication.support.SupportActivity.report(com.example.myapplication.support.SupportActivityEvent.EpisodeWatched(animeId, key.season, key.episode))
        }
    }

    /**
     * Ручная отметка «просмотрено» (досмотрел где-то ещё): серии без записи или недосмотренные
     * становятся досмотренными, уже досмотренные не трогаются, чтобы не стирать счётчик пересмотров.
     */
    suspend fun markWatched(animeId: String, episodes: Collection<PlaybackEpisodeKey>) {
        if (episodes.isEmpty()) return
        val preferenceKey = progressKey(animeId)
        val now = System.currentTimeMillis()
        val newlyWatched = ArrayList<PlaybackEpisodeKey>()
        writeMutex.withLock {
            edit { preferences ->
                newlyWatched.clear()
                val current = decode(preferences[preferenceKey]).toMutableMap()
                for (key in episodes) {
                    val previous = current[key]
                    if (previous?.watched == true) continue
                    newlyWatched += key
                    current[key] = EpisodePlaybackProgress(
                        positionMs = MANUAL_MARK_DURATION_MS,
                        durationMs = MANUAL_MARK_DURATION_MS,
                        updatedAt = now,
                        rewatchCount = previous?.rewatchCount ?: 0,
                    )
                }
                preferences[preferenceKey] = encode(current)
            }
        }
        reportWatched(animeId, newlyWatched)
    }

    /**
     * Ручная отметка «не смотрел»: серии перестают считаться просмотренными, позиция обнуляется.
     * Запись остаётся с [EpisodePlaybackProgress.unwatched], чтобы снять и «просмотрено» по
     * счётчику серий, у которого собственной записи нет. Счётчик пересмотров сохраняется.
     */
    suspend fun markUnwatched(animeId: String, episodes: Collection<PlaybackEpisodeKey>) {
        if (episodes.isEmpty()) return
        val preferenceKey = progressKey(animeId)
        val now = System.currentTimeMillis()
        writeMutex.withLock {
            edit { preferences ->
                val current = decode(preferences[preferenceKey]).toMutableMap()
                for (key in episodes) {
                    val previous = current[key]
                    current[key] = EpisodePlaybackProgress(
                        positionMs = 0L,
                        durationMs = previous?.durationMs?.takeIf { it > 0L } ?: MANUAL_MARK_DURATION_MS,
                        updatedAt = now,
                        rewatchCount = previous?.rewatchCount ?: 0,
                        unwatched = true,
                    )
                }
                preferences[preferenceKey] = encode(current)
            }
        }
    }

    /**
     * Дальше всего продвинутая серия по каждому тайтлу: animeId → (сезон, серия).
     *
     * Один Flow на всю коллекцию, а не [progressFlow] на каждую запись: ключ прогресса — хэш от
     * animeId, поэтому по снимку Preferences нельзя перечислить тайтлы, но МОЖНО дёшево спросить
     * ключ для каждого известного id.
     *
     * Засчитываем только ОСМЫСЛЕННЫЙ просмотр: серия либо досмотрена, либо отыграна дольше
     * [MEANINGFUL_WATCH_MS]. Плеер сохраняет позицию раз в секунду с самого старта, поэтому любое
     * случайное открытие серии (проверить, играет ли источник) оставляет запись с позицией в
     * пару секунд — по ней прогресс просмотра рисовать нельзя.
     */
    fun furthestEpisodeFlow(
        animeIds: List<String>,
        completedOnly: Boolean = false,
    ): Flow<Map<String, PlaybackEpisodeKey>> {
        val keys = animeIds.associateWith { progressKey(it) }
        return data.map { preferences ->
            buildMap {
                for ((animeId, key) in keys) {
                    val furthest = decode(preferences[key])
                        .filterValues { it.watched || (!completedOnly && it.positionMs >= MEANINGFUL_WATCH_MS) }
                        .keys
                        .maxWithOrNull(compareBy({ it.season }, { it.episode }))
                    if (furthest != null) put(animeId, furthest)
                }
            }
        }.distinctUntilChanged()
            // Разбор JSON — не на главном потоке: подписчики сидят в композиции и VM.
            .flowOn(Dispatchers.Default)
    }

    /**
     * Разовый снимок прогресса по списку тайтлов — для push в облако.
     *
     * Ключ хранения — хэш от animeId, перечислить тайтлы по снимку Preferences нельзя, поэтому
     * список id приходит снаружи (из коллекции). Читаем DataStore ОДИН раз и спрашиваем ключи по
     * нему, а не по [progressFlow] на каждый тайтл.
     */
    suspend fun snapshotAll(animeIds: List<String>): Map<String, Map<PlaybackEpisodeKey, EpisodePlaybackProgress>> {
        if (animeIds.isEmpty()) return emptyMap()
        val preferences = data.first()
        return buildMap {
            for (animeId in animeIds) {
                val progress = decode(preferences[progressKey(animeId)])
                if (progress.isNotEmpty()) put(animeId, progress)
            }
        }
    }

    /** Preserve the furthest playback or watched marker for each episode before deleting duplicates. */
    internal suspend fun mergeTitleProgress(keepId: String, dropIds: List<String>) {
        writeMutex.withLock {
            edit { prefs ->
                val key = progressKey(keepId)
                val original = decode(prefs[key])
                val merged = original.toMutableMap()
                for (id in dropIds) for ((episode, copy) in decode(prefs[progressKey(id)])) {
                    val keep = merged[episode]
                    val preferred = when {
                        keep == null -> copy
                        keep.unwatched && keep.updatedAt >= copy.updatedAt -> keep
                        copy.watched && !keep.watched -> copy
                        keep.watched && !copy.watched -> keep
                        !copy.unwatched && copy.fraction > keep.fraction -> copy
                        else -> keep
                    }
                    merged[episode] = preferred.copy(rewatchCount = maxOf(copy.rewatchCount, keep?.rewatchCount ?: 0))
                }
                if (merged != original) {
                    val now = System.currentTimeMillis()
                    prefs[key] = encode(merged.mapValues { (episode, value) ->
                        if (original[episode] == value) value else value.copy(updatedAt = maxOf(value.updatedAt, now))
                    })
                }
            }
        }
    }

    /**
     * Применение облачных записей поверх локальных: последняя запись выигрывает по [updatedAt].
     *
     * @return сколько записей реально применено — вызывающий не знает заранее, сколько строк
     * окажется старше локальных.
     */
    suspend fun mergeRemote(remote: Map<String, Map<PlaybackEpisodeKey, EpisodePlaybackProgress>>): Int {
        if (remote.isEmpty()) return 0
        var applied = 0
        writeMutex.withLock {
            edit { preferences ->
                for ((animeId, incoming) in remote) {
                    val preferenceKey = progressKey(animeId)
                    val current = decode(preferences[preferenceKey]).toMutableMap()
                    var changed = false
                    for ((episodeKey, value) in incoming) {
                        val local = current[episodeKey]
                        if (local != null && local.updatedAt >= value.updatedAt) continue
                        current[episodeKey] = value.copy(
                            rewatchCount = maxOf(value.rewatchCount, local?.rewatchCount ?: 0),
                        )
                        changed = true
                        applied++
                    }
                    if (changed) preferences[preferenceKey] = encode(current)
                }
            }
        }
        return applied
    }

    fun preferredQualityFlow(animeId: String): Flow<Int?> {
        val key = qualityKey(animeId)
        return data
            .map { it[key]?.takeIf { value -> value > 0 } }
            .distinctUntilChanged()
    }

    suspend fun savePreferredQuality(animeId: String, resolution: Int) {
        if (resolution <= 0) return
        edit { it[qualityKey(animeId)] = resolution }
    }

    private fun decode(raw: String?): Map<PlaybackEpisodeKey, EpisodePlaybackProgress> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            json.decodeFromString<PlaybackProgressSnapshot>(raw)
                .entries
                .associate { it.key to it.value }
        }.getOrElse { emptyMap() }
    }

    private fun encode(value: Map<PlaybackEpisodeKey, EpisodePlaybackProgress>): String =
        json.encodeToString(
            PlaybackProgressSnapshot(
                entries = value.entries
                    .sortedWith(compareBy({ it.key.season }, { it.key.episode }))
                    .map { PlaybackProgressEntry(it.key, it.value) }
            )
        )

    private companion object {
        /** Меньше минуты в серии — это не просмотр, а проба источника. */
        const val MEANINGFUL_WATCH_MS = 60_000L

        /** Длительность условной записи для серии, отмеченной вручную: длина типовой серии. */
        const val MANUAL_MARK_DURATION_MS = 24L * 60_000L

        /** Перерыв между досмотром и новым заходом, после которого заход считается пересмотром. */
        const val REWATCH_GAP_MS = 30L * 60_000L

        /** Пересмотр начинается с начала серии, а не с перемотки к финалу. */
        const val REWATCH_RESTART_FRACTION = 0.3
        const val PROGRESS_PREFIX = "episode_progress_"
        const val QUALITY_PREFIX = "episode_quality_"
        val MIGRATED_KEY = booleanPreferencesKey("migrated_from_settings_v1")
    }

    private fun progressKey(animeId: String) =
        stringPreferencesKey("$PROGRESS_PREFIX${stableSuffix(animeId)}")

    private fun qualityKey(animeId: String) =
        intPreferencesKey("$QUALITY_PREFIX${stableSuffix(animeId)}")

    private fun stableSuffix(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
}

/**
 * Anime episodes count as watched at 85%, or when only the usual ending/credits tail remains.
 */
fun isEpisodeWatched(
    positionMs: Long,
    durationMs: Long,
    completionRatio: Double = 0.85,
    creditsTailMs: Long = 105_000L,
): Boolean {
    if (durationMs <= 0L || positionMs <= 0L) return false
    val safePosition = positionMs.coerceAtMost(durationMs)
    val fraction = safePosition.toDouble() / durationMs.toDouble()
    val remaining = durationMs - safePosition
    // Хвост титров засчитываем только у настоящей серии и после её середины: у короткого ролика
    // (заглушка источника, трейлер, свежая серия с неполным файлом) «до конца меньше 105 секунд»
    // верно с самой первой секунды, и серия становилась просмотренной, едва её открыли.
    val tailApplies = durationMs >= MIN_EPISODE_FOR_CREDITS_TAIL_MS && fraction >= 0.5
    return fraction >= completionRatio || (tailApplies && remaining <= creditsTailMs)
}

private const val MIN_EPISODE_FOR_CREDITS_TAIL_MS = 8L * 60_000L
