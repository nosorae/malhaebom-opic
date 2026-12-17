package io.github.nosorae.aiopic.libs.livegemini

import kotlinx.coroutines.channels.Channel

internal class FakeSocket : LiveSocket {
    val sent = mutableListOf<String>()
    var closedByClient = false
    var sendError: Exception? = null
    private val frames = Channel<String>(Channel.UNLIMITED)
    override var closeReason: LiveEvent.Disconnected? = null

    fun server(text: String) {
        frames.trySend(text)
    }

    fun serverFail(error: Exception) {
        frames.close(error)
    }

    fun serverClose(code: Int, reason: String) {
        closeReason = LiveEvent.Disconnected(code, reason)
        frames.close()
    }

    override suspend fun send(text: String) {
        sendError?.let { throw it }
        sent += text
    }

    /** 원인 없이 닫히면 null, 원인을 담아 닫히면 그 예외를 던진다. */
    override suspend fun receive(): String? = frames.receiveCatching().let { result -> result.exceptionOrNull()?.let { throw it } ?: result.getOrNull() }

    override suspend fun close() {
        closedByClient = true
        frames.close()
    }
}
