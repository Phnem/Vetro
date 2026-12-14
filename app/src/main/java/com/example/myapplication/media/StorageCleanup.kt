package com.example.myapplication.media

import java.io.File

/**
 * Что приложение обязано убирать за собой: куски торрентов, которые смотрели онлайн, и остатки
 * загрузок, оборванных вместе с процессом. Скачанные серии здесь не трогаются.
 */
object StorageCleanup {

    /** Онлайн-просмотр торрента — это кэш: в настройках Android он виден как «Кэш». */
    fun streamCacheDir(cacheDir: File) = File(cacheDir, "torrent-stream")

    /**
     * Куда торрент качает файлы для папки [outDir]. Только внутренняя память: libtorrent поверх
     * FUSE общей памяти роняет системный MediaProvider, и Android убивает приложение вместе с ним.
     * Не кэш (его могут стереть посреди загрузки) и не попадает в резервную копию.
     */
    fun torrentDownloadDir(noBackupDir: File, outDir: File) =
        File(torrentDownloads(noBackupDir), Integer.toHexString(outDir.absolutePath.hashCode()))

    /** Стирает внутренние папки торрент-загрузок, за которыми не осталось ни одной загрузки. */
    fun removeOrphanedTorrentDownloads(noBackupDir: File, liveDirs: Set<String>, startedAt: Long) {
        val live = liveDirs.map { torrentDownloadDir(noBackupDir, File(it)) }.toSet()
        torrentDownloads(noBackupDir).listFiles().orEmpty()
            .filter { it !in live && it.lastModified() < startedAt }
            .forEach { it.deleteRecursively() }
    }

    /**
     * Убирает с дороги всё, что осталось от прошлых просмотров, пока никто не открыл новый.
     * Только переименования, поэтому годится для главного потока; стирает [emptyTrash].
     * Раньше раздачи копились в `filesDir/video/torrents` и не удалялись никогда.
     */
    fun retireStreams(filesDir: File, cacheDir: File) {
        val legacy = File(filesDir, "video/torrents").listFiles { file -> file.name != ".meta" }.orEmpty()
        val leftovers = legacy.toList() + listOf(streamCacheDir(cacheDir)).filter { it.exists() }
        if (leftovers.isEmpty()) return
        val trash = trashDir(cacheDir).apply { mkdirs() }
        leftovers.forEachIndexed { index, file ->
            file.renameTo(File(trash, "${System.nanoTime()}-$index"))
        }
    }

    fun emptyTrash(cacheDir: File) {
        trashDir(cacheDir).deleteRecursively()
    }

    /**
     * Чистит общую память: торрент-папки прошлых версий (туда больше никто не качает) и недокачанные
     * куски в папках, которыми не владеет ни одна загрузка ([liveDirs]). [startedAt] защищает то,
     * что появилось уже после запуска приложения.
     */
    fun removeStaleDownloads(root: File, liveDirs: Set<String>, startedAt: Long) {
        root.walkTopDown()
            .maxDepth(DOWNLOAD_DEPTH)
            .toList()
            .filter { isLeftover(it, liveDirs) && it.lastModified() < startedAt }
            .forEach { it.deleteRecursively() }
    }

    private fun isLeftover(file: File, liveDirs: Set<String>): Boolean =
        if (file.isDirectory) {
            file.name.startsWith(".torrent_")
        } else {
            (".candidate." in file.name || file.name.endsWith(".seg.tmp")) &&
                file.parentFile?.absolutePath !in liveDirs
        }

    private fun torrentDownloads(noBackupDir: File) = File(noBackupDir, "video/downloads")

    private fun trashDir(cacheDir: File) = File(cacheDir, "torrent-trash")

    /** Movies / Vetro / название / сезон / файл. */
    private const val DOWNLOAD_DEPTH = 4
}
