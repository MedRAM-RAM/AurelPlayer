package com.medram.aurelplayer.core

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** A Jellyfin server of prepared answers that remembers what it was asked. A path without an answer is 404. */
internal class FakeServer : AutoCloseable {
    class Ask(val method: String, val path: String, val query: Map<String, List<String>>, val body: String, val auth: String?) {
        fun one(name: String): String? = query[name]?.single()
    }

    val asked = CopyOnWriteArrayList<Ask>()
    private val answers = LinkedHashMap<String, String>()
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    val url = "http://127.0.0.1:${server.address.port}"

    init {
        server.executor = Executors.newFixedThreadPool(4) { Thread(it).apply { isDaemon = true } }
        server.createContext("/") { x ->
            val query = x.requestURI.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }
                .map { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
                .groupBy({ it.first.lowercase() }, { it.second })
            asked += Ask(x.requestMethod, x.requestURI.path, query, x.requestBody.readBytes().decodeToString(), x.requestHeaders.getFirst("Authorization"))
            val answer = answers["${x.requestMethod} ${x.requestURI.path}"]
            x.responseHeaders.add("Content-Type", "application/json")
            val bytes = answer.orEmpty().toByteArray()
            x.sendResponseHeaders(if (answer == null) 404 else if (bytes.isEmpty()) 204 else 200, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) x.responseBody.use { it.write(bytes) }
            x.close()
        }
        server.start()
    }

    /** [call] is the method and path, as in "GET /Items". An empty answer is "done, nothing to say". */
    fun on(call: String, answer: String = "") = apply { answers[call] = answer }

    fun last(path: String): Ask = asked.last { it.path == path }

    override fun close() = server.stop(0)

    companion object {
        fun list(vararg items: String) = """{"Items":[${items.joinToString(",")}],"TotalRecordCount":${items.size},"StartIndex":0}"""

        fun item(id: UUID, name: String, type: String = "Movie", more: String = "") =
            """{"Id":"$id","Name":"$name","Type":"$type","MediaType":"Video"${if (more.isEmpty()) "" else ",$more"}}"""
    }
}
