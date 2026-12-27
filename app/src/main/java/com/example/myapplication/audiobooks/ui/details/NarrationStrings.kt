package com.example.myapplication.audiobooks.ui.details

import com.example.myapplication.audiobooks.narration.NarrationEngine
import com.example.myapplication.audiobooks.narration.NarrationJob
import com.example.myapplication.audiobooks.narration.PcPairing
import com.example.myapplication.network.AppLanguage
import java.util.Locale

/** Строки озвучки ИИ. Отдельным классом: в общий набор строк новые поля не добавляются. */
internal class NarrationStrings(language: AppLanguage) {
    private val ru = language == AppLanguage.RU
    private fun t(russian: String, english: String) = if (ru) russian else english

    val action = t("Озвучить ИИ", "Narrate with AI")
    val title = t("Озвучка ИИ", "AI narration")
    val hint = t(
        "Книгу озвучит ваш ключ или ваш компьютер, готовое аудио сохранится на телефоне.",
        "Your own key or your own computer narrates the book; the audio is saved on the phone.",
    )
    val preparing = t("Готовим текст книги…", "Preparing the book text…")
    val noText = t(
        "Текста этой книги в каталоге нет. Загрузите свой файл: EPUB, FB2 или TXT, на русском или английском.",
        "The catalog has no text for this book. Add your own EPUB, FB2 or TXT file in Russian or English.",
    )
    val wrongLanguage = t(
        "Озвучиваются только русские и английские книги. Выберите другой файл.",
        "Only Russian and English books can be narrated. Choose another file.",
    )
    val unreadable = t(
        "Не получилось прочитать текст. Нужен EPUB, FB2 или TXT (PDF не подходит).",
        "The text could not be read. Use EPUB, FB2 or TXT (PDF will not work).",
    )
    val pickFile = t("Выбрать файл книги", "Choose a book file")
    val otherFile = t("Другой файл", "Another file")
    val needKey = t(
        "Нужен ключ с озвучкой: Google Gemini или OpenRouter.",
        "You need a key with speech support: Google Gemini or OpenRouter.",
    )
    val keyWithoutVoice = t(
        "У подключённого ключа нет озвучки по API. Добавьте ключ OpenRouter или Google Gemini.",
        "Your connected key has no speech API. Add an OpenRouter or Google Gemini key.",
    )
    val addKey = t("Добавить ключ", "Add a key")
    val textLanguage = t("Язык", "Language")
    val russian = t("Русский", "Russian")
    val english = t("Английский", "English")
    val volume = t("Объём", "Length")
    val audio = t("Звука получится", "Audio")
    val time = t("Займёт примерно", "Takes about")
    val cost = t("Стоимость примерно", "Estimated cost")
    val engine = t("Сервис", "Service")
    val voice = t("Голос", "Voice")
    val geminiFree = t(
        "На бесплатном тарифе Google лимиты маленькие: озвучка может растянуться на несколько дней, а данные " +
            "Google может использовать для улучшения своих продуктов.",
        "Google's free tier has small limits: narration may take days, and Google may use the data to improve " +
            "its products.",
    )
    val start = t("Начать озвучку", "Start narrating")
    val running = t("Озвучиваем", "Narrating")
    val queued = t("Ждём сеть", "Waiting for network")
    val done = t("Озвучка готова", "Narration is ready")
    val listen = t("Слушать", "Listen")
    val delete = t("Удалить", "Delete")
    val cancel = t("Отменить", "Cancel")
    val resume = t("Продолжить", "Continue")
    val launchFailed = t("Не удалось запустить плеер", "Could not start the player")

    val byKey = t("По ключу", "With a key")
    val onPc = t("На своём ПК", "On my PC")
    val pcIntro = t(
        "Бесплатно: книгу озвучит ваш компьютер (лучше с видеокартой).\n" +
            "1. Скачайте на ПК Vetro Mind и запустите.\n" +
            "2. Нажмите в нём «Озвучка книг для Vetro Collection».\n" +
            "3. Наведите камеру телефона на QR-код.",
        "Free: your own computer narrates the book (a graphics card helps).\n" +
            "1. Download Vetro Mind on the PC and run it.\n" +
            "2. Press the book narration button for Vetro Collection.\n" +
            "3. Point the phone camera at the QR code.",
    )
    val pcDownload = t("Скачать Vetro Mind", "Get Vetro Mind")
    val pcScan = t("Сканировать QR", "Scan the QR code")
    val pcRescan = t("Подключить другой", "Connect another")
    val pcScanHint = t("Наведите камеру на QR-код в Vetro Mind", "Point the camera at the QR code in Vetro Mind")
    val pcCameraDenied = t("Чтобы прочитать код, нужна камера.", "The camera is needed to read the code.")
    val pcAllowCamera = t("Разрешить камеру", "Allow the camera")
    val pcConnecting = t("Подключаемся к компьютеру…", "Connecting to the computer…")
    val pcComputer = t("Компьютер", "Computer")
    val pcForget = t("Забыть этот компьютер", "Forget this computer")
    val pcStart = t("Озвучить на ПК", "Narrate on the PC")
    val pcTime = t("Посчитает компьютер после замера", "The computer will measure it")
    val pcFree = t("Бесплатно", "Free")
    val pcRoute = t(
        "Книга и аудио идут по зашифрованному каналу. Вне домашней сети связь идёт через iroh или ваш релей " +
            "Cloudflare, если он настроен в Vetro Mind.",
        "The book and audio travel over an encrypted channel. Away from home the link goes through iroh or your " +
            "Cloudflare relay if Vetro Mind has one.",
    )
    val pcUnsupported = t(
        "В этой сборке нет модуля связи с компьютером: озвучка на ПК работает на 64-битных телефонах.",
        "This build has no PC link module: narration on a PC needs a 64-bit phone.",
    )
    val checkNow = t("Проверить сейчас", "Check now")

    fun pairing(result: PcPairing): String = when (result) {
        PcPairing.PAIRED -> ""
        PcPairing.BAD_CODE -> t("Это не код Vetro Mind.", "This is not a Vetro Mind code.")
        PcPairing.EXPIRED -> t(
            "Код устарел. Обновите QR на компьютере и отсканируйте снова.",
            "The code expired. Refresh the QR on the computer and scan again.",
        )
        PcPairing.UNREACHABLE -> t(
            "Не получилось достучаться до компьютера. Проверьте, что Vetro Mind запущен, и отсканируйте ещё раз.",
            "Could not reach the computer. Check that Vetro Mind is running and scan again.",
        )
    }

    /** Чем занят компьютер; значения — стадии задания в Vetro Mind. */
    fun pcStage(stage: String?, downloadPercent: Int?): String = when (stage) {
        "queued" -> t("Книга в очереди на компьютере", "Queued on the computer")
        "preparing_engine" -> t("Компьютер готовит движок озвучки", "The computer is preparing the engine")
        "downloading_model" -> t("Компьютер скачивает модель", "The computer is downloading the model") +
            (downloadPercent?.let { " · $it%" } ?: "")
        "measuring" -> t("Замеряем скорость компьютера", "Measuring the computer's speed")
        "narrating" -> t("Озвучиваем на компьютере", "Narrating on the computer")
        "done" -> t("Забираем главы на телефон", "Fetching the chapters")
        else -> t("Отправляем книгу на компьютер", "Sending the book to the computer")
    }

    fun service(engine: NarrationEngine): String = when (engine) {
        NarrationEngine.GEMINI -> "Google Gemini"
        NarrationEngine.OPENROUTER -> "OpenRouter · HeyGen"
        NarrationEngine.PC -> "Vetro Mind · Qwen3-TTS"
    }

    fun characters(count: Int): String = String.format(Locale.US, "%,d", count).replace(',', ' ') + t(" зн.", " chars")

    fun duration(seconds: Long): String {
        val minutes = ((seconds + 59) / 60).coerceAtLeast(1)
        return if (minutes < 60) "$minutes ${t("мин", "min")}"
        else "${minutes / 60} ${t("ч", "h")} ${minutes % 60} ${t("мин", "min")}"
    }

    /** Подпись внутри кольца: минуты, а от ста минут — часы. */
    fun ring(seconds: Long): String {
        val minutes = ((seconds + 59) / 60).coerceAtLeast(1)
        return if (minutes < 100) "$minutes${t("м", "m")}" else "${(minutes + 30) / 60}${t("ч", "h")}"
    }

    fun money(usd: Double): String = if (usd < 0.01) "< $0.01" else String.format(Locale.US, "$%.2f", usd)

    fun progress(percent: Int, eta: Long?): String {
        if (eta == null || eta <= 0) return "$percent%"
        return "$percent% · " + t("ещё ${duration(eta)}", "${duration(eta)} left")
    }

    fun problem(problem: NarrationJob.Problem?): String = when (problem) {
        NarrationJob.Problem.KEY -> t("Ключ не подошёл или отключён.", "The key was rejected or removed.")
        NarrationJob.Problem.CREDITS -> t(
            "На балансе ключа не хватает денег. Пополните и нажмите «Продолжить» — готовое не пропадёт.",
            "The key is out of credits. Top up and continue; finished parts are kept.",
        )
        NarrationJob.Problem.LIMIT -> t(
            "Лимит провайдера. Продолжим сами, когда он обновится.",
            "Provider limit reached. It will continue by itself.",
        )
        NarrationJob.Problem.NETWORK ->
            t("Провайдер не отвечает. Попробуем ещё раз.", "The provider is not responding. It will retry.")
        NarrationJob.Problem.REJECTED -> t("Провайдер отклонил запрос.", "The provider rejected the request.")
        NarrationJob.Problem.STORAGE ->
            t("Не удалось сохранить аудио: проверьте свободное место.", "Could not save the audio: check free space.")
        NarrationJob.Problem.UNPAIRED -> t(
            "Компьютер больше не узнаёт телефон. Отсканируйте QR заново.",
            "The computer no longer knows this phone. Scan the QR code again.",
        )
        NarrationJob.Problem.OFFLINE -> t(
            "Компьютер не отвечает. Проверьте, что он включён и Vetro Mind запущен.",
            "The computer is not responding. Check that it is on and Vetro Mind is running.",
        )
        NarrationJob.Problem.PC -> t("Компьютер не смог озвучить книгу.", "The computer could not narrate the book.")
        null -> ""
    }
}
