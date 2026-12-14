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
     * Стирает торрент-папки и недокачанные куски в папках загрузок, которыми не владеет ни одна
     * загрузка ([liveDirs]). [startedAt] защищает то, что появилось уже после запуска приложения.
     */
    fun removeStaleDownloads(root: File, liveDirs: Set<String>, startedAt: Long) {
        root.walkTopDown()
            .maxDepth(DOWNLOAD_DEPTH)
            .toList()
            .filter { isLeftover(it) }
            .filter { it.parentFile?.absolutePath !in liveDirs && it.lastModified() < startedAt }
            .forEach { it.deleteRecursively() }
    }

    private fun isLeftover(file: File): Boolean =
        if (file.isDirectory) {
            file.name.startsWith(".torrent_")
        } else {
            ".candidate." in file.name || file.name.endsWith(".seg.tmp")
        }

    private fun trashDir(cacheDir: File) = File(cacheDir, "torrent-trash")

    /** Movies / Vetro / название / сезон / файл. */
    private const val DOWNLOAD_DEPTH = 4
}
