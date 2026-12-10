package com.example.myapplication.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStore
import com.example.myapplication.data.ai.AiCredentialsStore
import com.example.myapplication.data.local.AnimeLocalDataSource
import com.example.myapplication.data.local.DeveloperMirrorCoordinator
import com.example.myapplication.data.local.EncryptedGeminiApiKeyRepository
import com.example.myapplication.data.local.ImageCompressionMigrator
import com.example.myapplication.data.local.ImageStorageRepositoryImpl
import com.example.myapplication.data.local.LegacyCollectionSafMigrator
import com.example.myapplication.data.local.LegacyStorageMigrator
import com.example.myapplication.data.local.MigrationManager
import com.example.myapplication.data.local.SQLDelightDatabaseFactory
import com.example.myapplication.data.local.VetroPublicDbExporter
import com.example.myapplication.data.local.VetroStoragePaths
import com.example.myapplication.data.repository.GeminiApiKeyRepository
import com.example.myapplication.data.repository.ImageStorageRepository
import com.example.myapplication.domain.IdGenerator
import com.example.myapplication.domain.RealIdGenerator
import com.example.myapplication.domain.addedit.GetAnimeForEditUseCase
import com.example.myapplication.domain.addedit.SaveAnimeUseCase
import com.example.myapplication.sync.ExternalListSyncCoordinator
import java.io.File
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

private val Context.migrationDataStore: DataStore<Preferences> by preferencesDataStore(name = "migration_prefs")
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings_prefs")
/** Прогресс и качество серий — отдельно от настроек (см. EpisodePlaybackStore). */
private val Context.playbackDataStore: DataStore<Preferences> by preferencesDataStore(name = "playback_prefs")
/** Напоминание о поддержке: сессии, очки, интервалы (см. SupportReminderManager). */
private val Context.supportDataStore: DataStore<Preferences> by preferencesDataStore(name = "support_prefs")

val databaseModule = module {
    single<com.example.myapplication.agent.AgentJournal> {
        val file = File(androidContext().noBackupFilesDir, "agent_actions.preferences_pb")
        com.example.myapplication.agent.PreferencesAgentJournal(PreferenceDataStoreFactory.create { file })
    }
    single { VetroStoragePaths(androidContext()) }
    single { SQLDelightDatabaseFactory(androidContext()) }
    single { get<SQLDelightDatabaseFactory>().getDatabase() }
    single { VetroPublicDbExporter(androidContext(), get(), get()) }
    single { DeveloperMirrorCoordinator(settingsDataStore = get(named("settings")), exporter = get(), appScope = get()) }
    single { AnimeLocalDataSource(get(), get(), get()) }
    single<ImageStorageRepository> {
        ImageStorageRepositoryImpl(
            context = androidContext(),
            storagePaths = get(),
            httpClient = get(),
            stockCover = get(),
        )
    }
    single { com.example.myapplication.micromlintegration.StockCoverDetector(get<com.example.myapplication.microml.MicroMlEngine>()) }
    single<IdGenerator> { RealIdGenerator() }
    single { GetAnimeForEditUseCase(get()) }
    single { SaveAnimeUseCase(get(), get(), get(), get()) }
    single<GeminiApiKeyRepository> {
        EncryptedGeminiApiKeyRepository(context = androidContext())
    }
    single { AiCredentialsStore(context = androidContext()) }

    single<DataStore<Preferences>>(named("migration")) {
        androidContext().migrationDataStore
    }
    single<DataStore<Preferences>>(named("settings")) {
        androidContext().settingsDataStore
    }
    single<DataStore<Preferences>>(named("playback")) {
        androidContext().playbackDataStore
    }
    single { com.example.myapplication.support.SupportReminderStore(androidContext().supportDataStore) }
    single {
        com.example.myapplication.support.SupportReminderManager(
            store = get(),
            scope = get<com.example.myapplication.AppScope>(),
            clock = com.example.myapplication.support.AndroidSupportClock(androidContext()),
        )
    }
    single {
        LegacyStorageMigrator(
            context = androidContext(),
            storagePaths = get(),
            dataStore = get(named("migration")),
        )
    }
    single {
        LegacyCollectionSafMigrator(
            context = androidContext(),
            storagePaths = get(),
            localDataSource = get(),
            imageStorage = get(),
            dataStore = get(named("migration")),
        )
    }
    single {
        MigrationManager(
            context = androidContext(),
            localDataSource = get(),
            dataStore = get(named("migration")),
            storagePaths = get(),
        )
    }
    
    single {
        ImageCompressionMigrator(
            db = get(),
            storagePaths = get()
        )
    }
    single {
        com.example.myapplication.data.local.StartupSweeps(
            dataStore = get(named("migration")),
            legacyStorageMigrator = get(),
            legacyCollectionSafMigrator = get(),
            imageCompressionMigrator = get(),
            appScope = get(),
        )
    }

    single {
        ExternalListSyncCoordinator(
            context = androidContext(),
            animeLocalDataSource = get(),
            animeRepository = get(),
            addFromApiUseCase = get(),
            episodePlaybackStore = get(),
            seasonEpisodesStore = get(),
            shikiRateLimiter = get(com.example.myapplication.network.di.RATE_SHIKIMORI),
            aniListRemoteDataSource = get(),
            rootHttpClient = get(),
            appScope = get(),
        )
    }
}
