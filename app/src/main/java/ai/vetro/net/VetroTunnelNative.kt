package ai.vetro.net

/**
 * Мост к `libvetro_tunnel.so` из репозитория Vetro Mind (крейт `tunnel/`): локальный прокси, который доходит
 * до ПК по iroh или релею Cloudflare с шифрованием. Пакет и имя класса зашиты в именах JNI-функций.
 *
 * Библиотеки нет в git (кладётся `tools/vca/sync-tunnel.ps1`); без неё озвучка на ПК просто не предлагается.
 */
object VetroTunnelNative {
    val available: Boolean = runCatching { System.loadLibrary("vetro_tunnel") }.isSuccess

    /** Запускает (или перезапускает) прокси по маршрутам из QR; порт на 127.0.0.1 или -1. */
    @JvmStatic external fun start(context: android.content.Context, config: String): Int

    @JvmStatic external fun status(): String

    @JvmStatic external fun stop()
}
