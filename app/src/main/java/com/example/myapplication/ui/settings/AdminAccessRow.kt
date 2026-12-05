package com.example.myapplication.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.agent.AdminAccessApi
import com.example.myapplication.agent.AdminResult
import com.example.myapplication.agent.AdminState
import com.example.myapplication.agent.AgentPreferences
import com.example.myapplication.ui.shared.components.IosRow
import com.example.myapplication.ui.shared.theme.BrandOrange
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private const val PIN_MIN = 4
private const val PIN_MAX = 12
private val KEY_SIZE = 64.dp

/**
 * Админский доступ для тестирования, пункт раздела «Разработчик»: по верному PIN сервер выдаёт этому устройству безлимитный тариф.
 * PIN вводится на своей цифровой панели, без системной клавиатуры (поля ввода тут нет совсем); сам PIN в приложении не хранится
 * и не проверяется — это делает сервер, а перебор там закрыт замками.
 */
@Composable
internal fun DevAdminRow(ru: Boolean, isDark: Boolean, devIcon: Color) {
    val api = koinInject<AdminAccessApi>()
    val agent = koinInject<AgentPreferences>()
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<AdminState?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var pinOpen by remember { mutableStateOf(false) }
    var lockOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        state = api.status()
        loaded = true
    }
    val date = state?.expiresAt?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) }
    IosRow(
        title = if (ru) "Админ-доступ" else "Admin access",
        subtitle = when {
            state?.admin == true -> if (ru) "Без лимитов на этом устройстве до $date" else "Unlimited on this device until $date"
            loaded && state?.enabled == false -> if (ru) "Сервер вход не принимает" else "The server does not accept sign-in"
            else -> if (ru) "Безлимитный доступ для тестирования, по PIN" else "Unlimited access for testing, by PIN"
        },
        isDark = isDark,
        icon = Icons.Filled.AdminPanelSettings,
        iconBackground = devIcon,
        showChevron = true,
        onClick = { if (state?.admin == true) lockOpen = true else pinOpen = true },
    )
    if (pinOpen) {
        PinDialog(
            ru = ru,
            onDismiss = { pinOpen = false },
            submit = { pin ->
                val result = api.unlock(pin)
                if (result is AdminResult.Unlocked) {
                    state = AdminState(enabled = true, admin = true, expiresAt = result.expiresAt)
                    agent.refresh() // квота в меню агента подтянется сразу
                }
                result
            },
        )
    }
    if (lockOpen) {
        AlertDialog(
            onDismissRequest = { lockOpen = false },
            title = { Text(if (ru) "Админ-доступ" else "Admin access") },
            text = {
                Text(
                    if (ru) "На этом устройстве лимитов нет до $date. Снять доступ?" else "This device has no limits until $date. Remove access?",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    lockOpen = false
                    scope.launch {
                        if (api.lock()) state = AdminState(enabled = true, admin = false, expiresAt = null)
                        agent.refresh()
                    }
                }) { Text(if (ru) "Снять" else "Remove") }
            },
            dismissButton = { TextButton(onClick = { lockOpen = false }) { Text(if (ru) "Закрыть" else "Close") } },
        )
    }
}

@Composable
private fun PinDialog(ru: Boolean, onDismiss: () -> Unit, submit: suspend (String) -> AdminResult) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun enter() {
        if (busy || pin.length < PIN_MIN) return
        busy = true
        message = null
        scope.launch {
            when (val result = submit(pin)) {
                is AdminResult.Unlocked -> onDismiss()
                is AdminResult.WrongPin -> {
                    pin = ""
                    message = if (ru) "Неверный PIN. Осталось попыток: ${result.attemptsLeft}" else "Wrong PIN. Attempts left: ${result.attemptsLeft}"
                }
                is AdminResult.Locked -> {
                    pin = ""
                    val minutes = (result.retryAfter + 59) / 60
                    message = if (ru) "Слишком много попыток. Повторите через $minutes мин." else "Too many attempts. Try again in $minutes min."
                }
                AdminResult.Disabled -> message = if (ru) "Сервер не принимает вход" else "The server does not accept sign-in"
                AdminResult.Network -> message = if (ru) "Нет связи с сервером" else "Cannot reach the server"
                AdminResult.Failed -> message = if (ru) "Не удалось войти" else "Sign-in failed"
            }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (ru) "Введите PIN" else "Enter PIN") },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.height(18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(pin.length) { Box(Modifier.size(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface)) }
                }
                Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) {
                    message?.let { Text(it, color = BrandOrange, fontSize = 13.sp, textAlign = TextAlign.Center) }
                }
                listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "<")).forEach { keys ->
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        keys.forEach { key ->
                            when (key) {
                                "" -> Box(Modifier.size(KEY_SIZE))
                                "<" -> Key(onClick = { pin = pin.dropLast(1); message = null }) {
                                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = if (ru) "Стереть" else "Delete", tint = MaterialTheme.colorScheme.onSurface)
                                }
                                else -> Key(onClick = { if (pin.length < PIN_MAX) { pin += key; message = null } }) {
                                    Text(key, fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = ::enter, enabled = pin.length >= PIN_MIN && !busy) { Text(if (ru) "Войти" else "Sign in") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(if (ru) "Отмена" else "Cancel") } },
    )
}

@Composable
private fun Key(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(KEY_SIZE).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
