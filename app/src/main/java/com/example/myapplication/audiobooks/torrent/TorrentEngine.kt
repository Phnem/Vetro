package com.example.myapplication.audiobooks.torrent

import android.content.Context
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.swig.settings_pack
import org.libtorrent4j.swig.torrent_flags_t

/**
 * Торрент-движок аудиокниг (libtorrent). Раздача качается в папку приложения по порядку файлов,
 * слушать можно сразу: [TorrentDataSource] просит нужные куски с дедлайном и ждёт их. Скачанное
 * остаётся на устройстве — книга потом играет без сети.
 *
 * Отдача ограничена: протокол требует делиться, но трафик пользователя не должен уходить на чужие
 * загрузки.
 */
class TorrentEngine(private val root: File) {
    constructor(context: Context) : this(File(context.filesDir, "audiobooks/torrents"))

    private val metaDir = File(root, ".meta").apply { mkdirs() }
    private val infos = ConcurrentHashMap<String, TorrentInfo>()

    private val session: SessionManager by lazy {
        SessionManager(false).apply {
            val settings = SettingsPack()
                .uploadRateLimit(UPLOAD_LIMIT_BYTES)
                .activeDownloads(3)
                .activeSeeds(2)
                .connectionsLimit(200)
            // Запрошенный блок молчащий пир держит 50 с (по умолчанию) — для потокового чтения это
            // минута тишины в книге; через 10 с блок уходит другому.
            settings.setInteger(settings_pack.int_types.request_timeout.swigValue(), REQUEST_TIMEOUT_SEC)
            start(SessionParams(settings))
        }
    }

    /** Файл торрента — из кэша, по magnet (DHT и трекеры) или готовые байты `.torrent`. */
    suspend fun metadata(link: TorrentLink, fetchFile: suspend (TorrentLink.File) -> ByteArray?): TorrentInfo =
        withContext(Dispatchers.IO) {
            link.hash?.let { cached(it) }?.let { return@withContext it }
            val bytes = when (link) {
                is TorrentLink.Magnet -> session.fetchMagnet(link.uri, MAGNET_TIMEOUT_SEC, metaDir)
                is TorrentLink.File -> fetchFile(link)
            } ?: throw IOException("torrent metadata unavailable")
            val info = TorrentInfo(bytes)
            val hash = info.infoHash().toHex()
            // Видео качает в кэш, а кэш система может стереть в любой момент.
            metaDir.mkdirs()
            File(metaDir, "$hash.torrent").writeBytes(bytes)
            infos[hash] = info
            info
        }

    /** Уже известный торрент по хешу (кэш в памяти или на диске). */
    fun cached(hash: String): TorrentInfo? {
        val key = hash.lowercase()
        infos[key]?.let { return it }
        val file = File(metaDir, "$key.torrent").takeIf { it.isFile } ?: return null
        return runCatching { TorrentInfo(file) }.getOrNull()?.also { infos[key] = it }
    }

    /**
     * Раздача запущена: аудиофайлы качаются по порядку ([audio] — их индексы), остальное (картинки,
     * тексты) — нет. Повторный вызов возвращает ту же раздачу.
     */
    @Synchronized
    fun ensure(info: TorrentInfo, audio: Set<Int>): TorrentHandle {
        val hash = info.infoHash()
        session.find(hash)?.takeIf { it.isValid }?.let { return it }
        val priorities = Array(info.numFiles()) { if (it in audio) Priority.DEFAULT else Priority.IGNORE }
        val dir = File(root, hash.toHex()).apply { mkdirs() }
        session.download(info, dir, null, priorities, null, TorrentFlags.SEQUENTIAL_DOWNLOAD)
        return session.find(hash) ?: throw IOException("torrent did not start")
    }

    /** Файл [index] сейчас слушают: он важнее остальных. */
    fun focus(handle: TorrentHandle, index: Int) {
        if (handle.filePriority(index) != Priority.TOP_PRIORITY) handle.filePriority(index, Priority.TOP_PRIORITY)
    }

    /** Где на диске лежит файл раздачи (куски пишутся на свои места по мере загрузки). */
    fun fileOnDisk(handle: TorrentHandle, index: Int): File =
        File(handle.savePath(), handle.torrentFile().files().filePath(index))

    /**
     * Раздача качается как в обычном торрент-клиенте: нужный файл целиком, куски в порядке
     * редкости (так быстрее всего), без потоковых дедлайнов. Если раздачу уже запускали для
     * просмотра, потоковый режим с неё снимается. [saveDir] — куда класть данные (по умолчанию
     * общая папка движка).
     */
    @Synchronized
    fun ensureDownload(info: TorrentInfo, fileIndex: Int, saveDir: File? = null): TorrentHandle {
        val hash = info.infoHash()
        session.find(hash)?.takeIf { it.isValid }?.let { existing ->
            existing.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
            existing.filePriority(fileIndex, Priority.DEFAULT)
            existing.resume()
            return existing
        }
        val priorities = Array(info.numFiles()) { if (it == fileIndex) Priority.DEFAULT else Priority.IGNORE }
        val dir = (saveDir ?: File(root, hash.toHex())).apply { mkdirs() }
        // Пустые флаги: раздача не auto-managed, очередь «3 активные загрузки» её не усыпит.
        session.download(info, dir, null, priorities, null, torrent_flags_t())
        return session.find(hash) ?: throw IOException("torrent did not start")
    }

    /** Сколько байт файла [index] уже лежит на диске (считаются только проверенные куски). */
    fun fileBytesDone(handle: TorrentHandle, index: Int): Long =
        handle.fileProgress(TorrentHandle.PIECE_GRANULARITY).getOrElse(index) { 0L }

    fun peerCount(handle: TorrentHandle): Int = runCatching { handle.status().numPeers() }.getOrDefault(0)

    /** Дописывает на диск то, что ещё в кэше записи. */
    fun flush(handle: TorrentHandle) {
        runCatching { handle.flushCache() }
    }

    /** Файл раздачи больше не качать. */
    fun stopFile(handle: TorrentHandle, index: Int) {
        runCatching { handle.filePriority(index, Priority.IGNORE) }
    }

    /** Снимает раздачу с сессии; [deleteFiles] стирает и скачанное. */
    @Synchronized
    fun release(hash: Sha1Hash, deleteFiles: Boolean) {
        val handle = session.find(hash)?.takeIf { it.isValid } ?: return
        if (deleteFiles) session.remove(handle, SessionHandle.DELETE_FILES) else session.remove(handle)
    }

    /** Снятие раздачи асинхронно: ждём, пока движок закроет её файлы. */
    fun awaitReleased(hash: Sha1Hash, timeoutMs: Long = 15_000L) {
        val end = System.currentTimeMillis() + timeoutMs
        while (session.find(hash)?.isValid == true && System.currentTimeMillis() < end) {
            Thread.sleep(100)
        }
    }

    /** Раздача скачана целиком — её можно слушать без сети. */
    fun isComplete(hash: String): Boolean =
        runCatching { session.find(Sha1Hash.parseHex(hash))?.status()?.isFinished == true }.getOrDefault(false)

    companion object {
        private const val UPLOAD_LIMIT_BYTES = 64 * 1024
        private const val MAGNET_TIMEOUT_SEC = 45
        private const val REQUEST_TIMEOUT_SEC = 10

        /**
         * Есть ли libtorrent под этот телефон. В APK движок только для arm64-v8a (и x86_64 в debug
         * для эмулятора): 32-битная сборка весила 13 МБ ради почти исчезнувших устройств.
         */
        val isSupported: Boolean by lazy {
            runCatching { System.loadLibrary("torrent4j") }.isSuccess
        }
    }
}

/** Где взять торрент: magnet (с хешем) или файл `.torrent` по ссылке. */
sealed interface TorrentLink {
    val hash: String?

    data class Magnet(val uri: String) : TorrentLink {
        override val hash: String? =
            Regex("""urn:btih:([0-9a-fA-F]{40})""").find(uri)?.groupValues?.get(1)?.lowercase()
    }

    data class File(val url: String, val headers: Map<String, String> = emptyMap(), override val hash: String? = null) : TorrentLink

    companion object {
        /** Magnet из хеша и трекеров со страницы (как у AudioBookBay). */
        fun magnet(hash: String, name: String?, trackers: List<String>): Magnet {
            val dn = name?.let { "&dn=" + java.net.URLEncoder.encode(it, "UTF-8") }.orEmpty()
            val tr = trackers.joinToString("") { "&tr=" + java.net.URLEncoder.encode(it, "UTF-8") }
            return Magnet("magnet:?xt=urn:btih:${hash.lowercase()}$dn$tr")
        }
    }
}
