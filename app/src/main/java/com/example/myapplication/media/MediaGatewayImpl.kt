package com.example.myapplication.media

import com.example.myapplication.data.local.AppLanguagePrefs
import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.example.myapplication.data.models.Anime
import com.example.myapplication.domain.seasons.SeasonInfo
import com.example.myapplication.media.download.MediaDownloadWorker
import com.example.myapplication.media.download.DownloadControl
import com.example.myapplication.media.download.DownloadJobRecord
import com.example.myapplication.media.download.MediaJobBus
import com.example.myapplication.media.source.SourceEngine
import com.example.myapplication.media.source.PlaybackRequest
import com.example.myapplication.media.source.PlaybackResolution
import com.example.myapplication.media.source.VetroHoster
import com.example.myapplication.media.source.VetroVideo
import com.example.myapplication.media.source.withoutPersistedSecrets
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.media.download.DownloadQuality
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class MediaGatewayImpl(
    private val context: Context,
    private val sourceEngine: SourceEngine,
    private val settingsDataStore: DataStore<Preferences>,
) : MediaGateway {

    private val json = Json { encodeDefaults = true }

    override suspend fun resolvePlayback(
        anime: Anime,
        episodeNumber: Int,
        seasonInfo: SeasonInfo?,
    ): PlaybackResolution {
        val language = currentLanguage()
        return try {
            sourceEngine.resolve(PlaybackRequest(anime, episodeNumber, seasonInfo, language))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "native resolve failed: ${error.message}")
            PlaybackResolution.Failure
        }
    }

    override suspend fun resolveBestVideo(hosters: List<VetroHoster>): VetroVideo? =
        sourceEngine.resolveBestVideo(hosters)

    override suspend fun enqueueDownload(
        video: VetroVideo,
        fallbackVideos: List<VetroVideo>,
        quality: DownloadQuality,
        outDir: File,
        animeId: String,
        episodeNumber: Int,
        durationSec: Int?,
    ): JobId {
        outDir.mkdirs()
        val jobId = UUID.randomUUID().toString()
        MediaJobBus.update(
            com.example.myapplication.media.download.MediaJobProgress(jobId, "queued")
        )

        val candidates = downloadableCandidates(video, fallbackVideos)
        val persistedCandidates = fitCandidatesToBudget(
            candidates.map(VetroVideo::withoutPersistedSecrets),
            CANDIDATES_BUDGET_BYTES,
        ) { json.encodeToString(it) }
        val record = DownloadJobRecord(
            jobId = jobId,
            animeId = animeId,
            outDir = outDir.absolutePath,
            episode = episodeNumber,
            url = video.url,
            label = video.label,
            quality = quality.label,
            durationSec = durationSec ?: -1,
            headersJson = json.encodeToString(video.withoutPersistedSecrets().headers),
            candidatesJson = json.encodeToString(persistedCandidates),
        )
        DownloadControl.supersede(context, record)
        DownloadControl.start(context, record)
        return JobId(jobId)
    }



    private suspend fun currentLanguage(): AppLanguage =
        settingsDataStore.data.map { prefs ->
            AppLanguagePrefs.from(prefs)
        }.first()

    companion object {
        /** Из 10 КБ входа задачи: остальное — URL, заголовки, путь, ключи. */
        private const val CANDIDATES_BUDGET_BYTES = 6_000

        private const val TAG = "MediaGateway"
    }
}
