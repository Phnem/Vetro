package com.example.myapplication.reader.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.myapplication.ui.shared.theme.DarkSurface

/**
 * Цвета читалки по макетам: лист, чернила и монохромные кнопки. Тема листа своя и не обязана совпадать с темой
 * приложения, поэтому эти тона не берутся из [androidx.compose.material3.MaterialTheme].
 */
@Immutable
data class ReaderColors(
    val page: Color,
    /** Развёрнутая нижняя панель. На тёмном листе тень не видна, поэтому панель светлее листа. */
    val panel: Color,
    val ink: Color,
    val muted: Color,
    /** Заливка круглых кнопок, выбранного сегмента и пройденной части ползунка. */
    val control: Color,
    val onControl: Color,
    val isDark: Boolean,
)

enum class ReaderTheme { LIGHT, SEPIA, DARK }

fun readerColors(theme: ReaderTheme): ReaderColors = when (theme) {
    ReaderTheme.LIGHT -> ReaderColors(
        page = Color(0xFFF5F4F0), panel = Color(0xFFF5F4F0), ink = Color(0xFF121212), muted = Color(0xFF77746F),
        control = Color(0xFF0E0E0E), onControl = Color.White, isDark = false,
    )
    ReaderTheme.SEPIA -> ReaderColors(
        page = Color(0xFFF8EBD9), panel = Color(0xFFF8EBD9), ink = Color(0xFF2E2419), muted = Color(0xFF85725C),
        control = Color(0xFF2E2419), onControl = Color(0xFFF8EBD9), isDark = false,
    )
    ReaderTheme.DARK -> ReaderColors(
        page = Color(0xFF141211), panel = DarkSurface, ink = Color(0xFFE6E2DD), muted = Color(0xFF8E8983),
        control = Color(0xFFECE8E3), onControl = Color(0xFF141211), isDark = true,
    )
}
