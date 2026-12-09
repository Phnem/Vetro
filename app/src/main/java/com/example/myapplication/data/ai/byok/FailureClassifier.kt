package com.example.myapplication.data.ai.byok

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Сетевая ошибка → причина недоступности. DNS, TLS и «нет сети» показываются отдельно от ответа
 * провайдера: пользователю нужно понимать, что виноват не ключ.
 */
fun classifyFailure(error: Throwable): ProbeOutcome.Unreachable {
    val chain = generateSequence(error) { it.cause }.take(8).toList()
    val reason = when {
        chain.any { it is UnknownHostException } -> UnreachableReason.DNS
        chain.any { it is SSLException } -> UnreachableReason.TLS
        chain.any { it is SocketTimeoutException || it.javaClass.simpleName.contains("Timeout", ignoreCase = true) } ->
            UnreachableReason.TIMEOUT
        chain.any { it is ConnectException || it is NoRouteToHostException } -> UnreachableReason.OFFLINE
        else -> UnreachableReason.OTHER
    }
    return ProbeOutcome.Unreachable(reason)
}
