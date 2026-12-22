package com.medram.aurelplayer.core

import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.jellyfin.sdk.api.sockets.SocketConnectionState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LineTest {
    private val door = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    private val line = Line(OkHttpClient())

    @After fun close() = door.close()

    /** Lets one caller in as a web socket and hands it to [talk]. */
    private fun answer(talk: (Socket) -> Unit) = thread(isDaemon = true) {
        val call = door.accept()
        val head = generateSequence { DataInputStream(call.getInputStream()).readLine() }.takeWhile { it.isNotEmpty() }.toList()
        val key = head.first { it.startsWith("Sec-WebSocket-Key", ignoreCase = true) }.substringAfter(": ")
        val proof = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
        call.getOutputStream().write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $proof\r\n\r\n".toByteArray())
        talk(call)
    }

    private fun text(words: String) = byteArrayOf(0x81.toByte(), words.length.toByte()) + words.toByteArray()

    private suspend fun call() = line.connect("http://127.0.0.1:${door.localPort}/socket", "Aurel Player", "test", "device", "Phone", "t".repeat(8), emptyList())

    @Test fun everythingSaidInOneBreathArrivesInOrder() = runBlocking {
        answer { socket -> socket.getOutputStream().write((0 until 60).fold(ByteArray(0)) { all, n -> all + text("word $n") }); Thread.sleep(5_000) }
        val heard = async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            line.state.filterIsInstance<SocketConnectionState.Message>().map { it.message }.take(60).toList()
        }
        assertTrue(call())
        assertEquals((0 until 60).map { "word $it" }, withTimeout(5_000) { heard.await() })
        line.disconnect()
        assertNull((line.state.value as SocketConnectionState.Disconnected).error)
    }

    @Test fun aServerThatClosesIsMissedAndNotTakenForGoodbye() = runBlocking {
        answer { socket -> socket.getOutputStream().write(text("hello") + byteArrayOf(0x88.toByte(), 2, 0x03, 0xE8.toByte())); Thread.sleep(5_000) }
        assertTrue(call())
        val end = withTimeout(5_000) { line.state.first { it is SocketConnectionState.Disconnected } } as SocketConnectionState.Disconnected
        assertNotNull(end.error)
        assertFalse(line.send("anyone"))
    }

    @Test fun nobodyThereIsNoLine() = runBlocking {
        door.close()
        assertFalse(call())
        assertNotNull((line.state.value as SocketConnectionState.Disconnected).error)
    }
}
