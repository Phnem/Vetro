package com.example.myapplication.ui.design

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Вид приложения, выбирается в «Настройки → Разработчик → Новый дизайн». [Classic] стоит по умолчанию: тогда
 * каждая функция этого пакета зовёт исходный код с исходными числами, и выключение возвращает прежний вид точно.
 */
enum class VetroDesign { Classic, Next }

/**
 * Один на процесс, а не CompositionLocal: токены приложения (`IosDesign`, `Redesign`, `MotionTokens`, цвета темы)
 * — обычные функции, их зовут и из фазы рисования, и из жестов, где композиции нет. Значение — снимок состояния,
 * поэтому экраны перерисовываются сами, без пересоздания и без потери состояния. Ставит его корень MainActivity.
 */
object DesignSwitch {
    var current by mutableStateOf(VetroDesign.Classic)

    /** Тема приложения: её знают только корень и composition, а цвета нужны и обычным функциям. */
    var dark by mutableStateOf(true)
}

internal val isNext: Boolean get() = DesignSwitch.current == VetroDesign.Next

/**
 * Красит ли новый вид экраны палитрой [DesignTones] и пейзажем. Нет: нынешние цвета понравились больше, и новый
 * вид отличается от прежнего только формой, текстом и движением. Всё, что про цвет и фон, спрашивает это имя,
 * а не [isNext], поэтому палитра возвращается одной правкой здесь.
 */
internal val nextColors: Boolean get() = PALETTE && isNext
private const val PALETTE = false
