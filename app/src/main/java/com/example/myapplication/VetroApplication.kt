package com.example.myapplication

import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import android.app.Application
import android.os.Environment
import android.util.Log
import com.example.myapplication.media.StorageCleanup
import com.example.myapplication.media.download.DownloadJobStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import okio.Path.Companion.toOkioPath
import androidx.work.WorkManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.myapplication.media.download.DownloadControl
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.example.myapplication.di.appModule
import com.example.myapplication.di.databaseModule
import com.example.myapplication.di.viewModelModule
import com.example.myapplication.di.audiobookModule
import com.example.myapplication.network.di.coreNetworkModule

class VetroApplication : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        val startedAt = System.currentTimeMillis()
        // Прошлые онлайн-просмотры торрентов убираются с дороги раньше, чем кто-то начнёт новый.
        StorageCleanup.retireStreams(filesDir, cacheDir)
        com.example.myapplication.security.AppLockManager.get(this)
        startKoin {
            androidContext(this@VetroApplication)
            modules(
                coreNetworkModule,
                com.example.myapplication.sync.supabase.supabaseModule,
                appModule,
                com.example.myapplication.media.source.vfmodule.vfModule,
                com.example.myapplication.media.source.vftmodule.vftModule,
                audiobookModule,
                com.example.myapplication.di.readerModule,
                com.example.myapplication.di.enrichmentModule,
                com.example.myapplication.di.whisperModule,
                com.example.myapplication.di.remotePlaybackModule,
                databaseModule,
                viewModelModule
            )
        }
        // Ничего ниже не нужно для первого кадра. Раньше это шло прямо здесь, на главном потоке до
        // первого кадра: инициализация WorkManager (своя БД), сборка координатора объяснений с
        // AI-цепочкой и шифрованным хранилищем и его подписка на всю коллекцию — вторым полным
        // чтением БД параллельно с главной. Теперь — в фоне, когда старт уже позади.
        val koin = org.koin.core.context.GlobalContext.get()
        // Учёт сессий для напоминания о поддержке: подписка на ProcessLifecycleOwner — на главном потоке,
        // до первого onStart; сама работа — только на событиях, без таймеров и фона.
        koin.get<com.example.myapplication.support.SupportReminderManager>().start()
        koin.get<AppScope>().launch(Dispatchers.IO) { cleanUpStorage(startedAt) }
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    koin.get<AppScope>().launch(Dispatchers.IO) {
                        runCatching { DownloadControl.resumeWaitingForForeground(this@VetroApplication) }
                            .onFailure { Log.w("VetroApplication", "Download resume failed", it) }
                    }
                }
            },
        )
        koin.get<AppScope>().launch {
            delay(DEFERRED_STARTUP_MS)
            WorkManager.getInstance(this@VetroApplication).cancelUniqueWork("AiRecommendationWork")
            // Фоновые AI-объяснения статистики: живут независимо от открытия шторки (кэш по
            // отпечатку коллекции, поэтому отложенный старт ничего не теряет).
            koin.get<com.example.myapplication.domain.stats.StatsExplanationCoordinator>().start()
            // Live Maintenance (обогащение коллекции): периодика раз в 6 ч, если фича включена
            // (по умолчанию — да). Постановка с KEEP — повторный вызов безвреден.
            koin.get<com.example.myapplication.domain.enrichment.CollectionEnrichmentCoordinator>()
                .ensureScheduled()
            // Автообновление: только в сборке, подписанной ключом автора (иначе расписание снимается).
            com.example.myapplication.update.AppUpdateScheduler.sync(
                this@VetroApplication,
                koin.get<com.example.myapplication.update.UpdatePolicy>().mode,
            )
            koin.get<com.example.myapplication.update.AppUpdateManager>().refreshInBackground()
        }
    }

    private fun cleanUpStorage(startedAt: Long) {
        runCatching {
            StorageCleanup.emptyTrash(cacheDir)
            val liveDirs = DownloadJobStore.from(this).all()
                .map { File(it.outDir).absolutePath }
                .toSet()
            StorageCleanup.removeOrphanedTorrentDownloads(noBackupFilesDir, liveDirs, startedAt)
            val movies = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: return
            StorageCleanup.removeStaleDownloads(movies, liveDirs, startedAt)
        }.onFailure { Log.w("VetroApplication", "Storage cleanup failed", it) }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        // Страницы манги идут через свой загрузчик — со своим дисковым кэшем и регион-декодером
        // (см. MangaImageLoader), чтобы глава не вытесняла обложки коллекции.
        return ImageLoader.Builder(context)
            // Картинки — через корневой OkHttp (общий пул соединений с остальной сетью), а не через
            // отдельный клиент, который Coil создаёт сам.
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        // Клиент с перехватчиком токена установки: обложки каталога (api.vetrostudio.bid/covers) требуют токен, чужие хосты его не видят.
                        callFactory = {
                            org.koin.core.context.GlobalContext.get().get<okhttp3.OkHttpClient>(
                                org.koin.core.qualifier.named(com.example.myapplication.di.CATALOG_HTTP),
                            )
                        },
                    ),
                )
                // Загруженные вручную обложки книг лежат в облаке: collection-attachment://<id>.
                add(
                    com.example.myapplication.sync.supabase.CloudAttachmentFetcher.Factory {
                        org.koin.core.context.GlobalContext.get().get()
                    },
                )
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache").toOkioPath())
                    .maxSizeBytes(50L * 1024 * 1024) // 50MB
                    .build()
            }
            .build()
    }
}

/** Через сколько после старта процесса запускать фоновые координаторы. */
private const val DEFERRED_STARTUP_MS = 5_000L
