package com.medram.aurelplayer.core

import java.io.IOException
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder
import org.jellyfin.sdk.api.sockets.SocketConnection
import org.jellyfin.sdk.api.sockets.SocketConnectionState

/**
 * The open line to the server. The SDK's own one keeps the newest message only, so what the server says in one breath gets
 * lost; it also stays silent for good once the server has closed it, as a restart does.
 */
internal class Line(private val http: OkHttpClient) : SocketConnection {
    private val said = MutableSharedFlow<SocketConnectionState>(replay = 1, extraBufferCapacity = 255, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        .apply { tryEmit(SocketConnectionState.Disconnected()) }

    override val state: StateFlow<SocketConnectionState> = EveryState(said)

    @Volatile private var open: WebSocket? = null

    private inner class Ear : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (webSocket === open) said.tryEmit(SocketConnectionState.Message(text))
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
            gone(webSocket, IOException("Closed by the server"))
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = gone(webSocket, t)
    }

    @Synchronized private fun gone(socket: WebSocket, why: Throwable) {
        if (socket !== open) return
        open = null
        said.tryEmit(SocketConnectionState.Disconnected(why))
    }

    override suspend fun connect(
        url: String, clientName: String, clientVersion: String, deviceId: String, deviceName: String, accessToken: String, languages: List<String>,
    ): Boolean {
        val request = Request.Builder().url(url)
            .header("Authorization", AuthorizationHeaderBuilder.buildHeader(clientName, clientVersion, deviceId, deviceName, accessToken))
            .apply { if (languages.isNotEmpty()) header("Accept-Language", languages.joinToString(",")) }
            .build()
        synchronized(this) {
            open?.close(NORMAL, null)
            said.tryEmit(SocketConnectionState.Connecting)
            open = http.newWebSocket(request, Ear())
        }
        return said.first { it != SocketConnectionState.Connecting } is SocketConnectionState.Message
    }

    override suspend fun send(message: String): Boolean = open?.send(message) == true

    override suspend fun disconnect() = synchronized(this) {
        val socket = open ?: return
        open = null
        socket.close(NORMAL, null)
        said.tryEmit(SocketConnectionState.Disconnected())
        Unit
    }

    private companion object {
        const val NORMAL = 1000
    }
}

/** A state that tells each value to those who listen, not just the newest. */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class EveryState<T>(private val told: SharedFlow<T>) : StateFlow<T>, SharedFlow<T> by told {
    override val value: T get() = told.replayCache.last()
}
