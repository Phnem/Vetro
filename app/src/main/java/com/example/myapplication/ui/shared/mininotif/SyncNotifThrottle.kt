package com.example.myapplication.ui.shared.mininotif

import android.content.Context

/**
 * Плашка «Синхронизация…» не должна выскакивать при каждом входе в приложение: облачный синк идёт сам на
 * каждый запуск и возврат из недавних. Между показами проходит не меньше [MIN_GAP_MS]; сам синк это не
 * касается, подавляется только плашка. Время хранится на диске, поэтому перезапуск процесса его не обнуляет.
 */
internal object SyncNotifThrottle {
    const val MIN_GAP_MS = 30 * 60 * 1000L

    private const val PREFS = "sync_notif_throttle"
    private const val KEY_LAST_SHOWN = "last_shown_at"

    /** Прошло ли с прошлого показа достаточно времени. Часы, ушедшие назад, не блокируют плашку навсегда. */
    fun allowed(lastShownAt: Long, now: Long): Boolean =
        lastShownAt <= 0L || now < lastShownAt || now - lastShownAt >= MIN_GAP_MS

    fun allowed(context: Context, now: Long = System.currentTimeMillis()): Boolean =
        allowed(prefs(context).getLong(KEY_LAST_SHOWN, 0L), now)

    fun markShown(context: Context, now: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(KEY_LAST_SHOWN, now).apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
