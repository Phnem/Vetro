package com.example.myapplication.audiobooks.narration

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** Куски PCM одной главы → один аудиофайл. */
fun interface ChapterEncoder {
    fun encode(pcm: List<File>, sampleRate: Int, out: File)
}

/**
 * Проходит по плану и озвучивает то, чего ещё нет на диске. Каждый оплаченный кусок сохраняется сразу,
 * поэтому после обрыва, перезапуска или кончившихся денег работа продолжается с того же места.
 */
class NarrationGenerator(
    private val synthesizer: Synthesizer,
    private val encoder: ChapterEncoder,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {

    suspend fun generate(
        plan: List<NarrationChapter>,
        directory: File,
        onProgress: (doneChars: Int, etaSeconds: Long?) -> Unit,
    ) {
        val chunkDir = File(directory, "chunks").apply { mkdirs() }
        val bookDir = bookDirectory(directory).apply { mkdirs() }
        val total = plan.sumOf { it.chars }
        var done = 0
        // Скорость считаем только по тому, что синтезировано в этом запуске.
        var freshChars = 0
        var freshMs = 0L

        for ((chapterIndex, chapter) in plan.withIndex()) {
            val out = File(bookDir, fileName(chapterIndex, chapter.title))
            if (out.isFile && out.length() > 0) {
                done += chapter.chars
                onProgress(done, eta(total - done, freshChars, freshMs))
                continue
            }
            var rate = 0
            val pieces = chapter.chunks.mapIndexed { chunkIndex, text ->
                currentCoroutineContext().ensureActive()
                val stem = "c${chapterIndex}_$chunkIndex."
                val existing = chunkDir.listFiles()?.firstOrNull { it.name.startsWith(stem) && it.name.endsWith(PCM) }
                val piece = existing ?: run {
                    val started = nowMs()
                    val audio = withRetries { synthesizer.synthesize(text) }
                    freshMs += nowMs() - started
                    freshChars += text.length
                    // Частота в имени: после перезапуска она нужна кодировщику.
                    val file = File(chunkDir, "$stem${audio.sampleRate}$PCM")
                    val part = File(chunkDir, file.name + ".part")
                    part.writeBytes(audio.pcm)
                    Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    file
                }
                rate = piece.name.removeSuffix(PCM).substringAfterLast('.').toInt()
                done += text.length
                onProgress(done, eta(total - done, freshChars, freshMs))
                piece
            }
            if (pieces.isEmpty()) continue
            val part = File(bookDir, out.name + ".part")
            encoder.encode(pieces, rate, part)
            Files.move(part.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING)
            pieces.forEach { it.delete() }
        }
    }

    private suspend fun withRetries(block: suspend () -> TtsAudio): TtsAudio {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: TtsException) {
                attempt++
                val wait = e.retryAfterMs ?: (BASE_DELAY_MS shl (attempt - 1))
                // Долгое ожидание (суточная квота) отдаём планировщику, а не держим в памяти.
                if (!e.retryable || attempt >= ATTEMPTS || wait > MAX_INLINE_WAIT_MS) throw e
                pause(wait)
            }
        }
    }

    private fun eta(left: Int, chars: Int, ms: Long): Long? =
        if (chars <= 0 || ms <= 0) null else left.toLong() * ms / chars / 1000

    companion object {
        private const val PCM = ".pcm"
        private const val ATTEMPTS = 4
        private const val BASE_DELAY_MS = 5_000L
        private const val MAX_INLINE_WAIT_MS = 120_000L

        fun bookDirectory(directory: File): File = File(directory, "book")

        /** Номер в начале задаёт порядок глав в плеере. */
        fun fileName(index: Int, title: String): String {
            val safe = title.replace(UNSAFE, " ").replace(SPACES, " ").trim().take(60).trim()
            val number = (index + 1).toString().padStart(3, '0')
            return if (safe.isEmpty()) "$number.m4a" else "$number $safe.m4a"
        }

        private val UNSAFE = Regex("[\\\\/:*?\"<>|.\\p{Cntrl}]")
        private val SPACES = Regex("\\s+")
    }
}
