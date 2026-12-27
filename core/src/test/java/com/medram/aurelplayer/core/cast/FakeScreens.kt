package com.medram.aurelplayer.core.cast

import java.io.DataInputStream
import java.net.InetAddress
import java.net.Socket
import java.nio.file.Files
import java.security.KeyStore
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

/** A Chromecast with a certificate of its own making, which shows whatever is sent to it. */
internal class FakeChromecast : AutoCloseable {
    val heard = CopyOnWriteArrayList<JSONObject>()
    private val server = tls.serverSocketFactory.createServerSocket(0, 5, InetAddress.getLoopbackAddress())
    val port: Int get() = server.localPort
    @Volatile private var line: Socket? = null
    @Volatile var title = 0
    @Volatile var state = "PLAYING"
    @Volatile var at = 0.0
    @Volatile private var runs = false
    /** Turns down the first so many titles. */
    @Volatile var refuses = 0
    @Volatile var buffering = false
    val lines = CopyOnWriteArrayList<Socket>()

    init {
        thread(isDaemon = true) {
            while (true) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                lines += s
                line = s
                thread(isDaemon = true) { runCatching { serve(s) } }
            }
        }
    }

    private fun serve(s: Socket) {
        val input = DataInputStream(s.getInputStream())
        while (true) {
            val m = CastMessage.decode(ByteArray(input.readInt()).also(input::readFully))
            val o = JSONObject(m.text)
            if (o.getString("type") in listOf("PING", "PONG", "CONNECT")) continue
            heard += o
            val number = o.getInt("requestId")
            when (o.getString("type")) {
                "LAUNCH" -> { runs = true; receiver(s, number) }
                "STOP" -> { runs = false; receiver(s, number) }
                "SET_VOLUME" -> receiver(s, number)
                "GET_STATUS" -> if (m.to == "receiver-0") receiver(s, number) else if (buffering) {
                    buffering = false
                    state = "PLAYING"
                    say(s, MEDIA, JSONObject().put("type", "MEDIA_STATUS").put("requestId", number).put("status", JSONArray()))
                } else media(s, number)
                "LOAD" -> if (refuses-- > 0) say(s, MEDIA, JSONObject().put("type", "LOAD_FAILED").put("requestId", number)) else {
                    title++
                    state = if (buffering) "BUFFERING" else "PLAYING"
                    at = o.getDouble("currentTime")
                    media(s, number)
                }
                "PAUSE" -> { state = "PAUSED"; media(s, number) }
                "PLAY" -> { state = "PLAYING"; media(s, number) }
                "SEEK" -> { at = o.getDouble("currentTime"); media(s, number) }
                else -> media(s, number)
            }
        }
    }

    private fun receiver(s: Socket, number: Int) {
        val apps = if (runs) JSONArray().put(JSONObject().put("appId", "CC1AD845").put("sessionId", "one").put("transportId", "web-1")) else JSONArray()
        say(s, "urn:x-cast:com.google.cast.receiver", JSONObject().put("type", "RECEIVER_STATUS").put("requestId", number).put("status", JSONObject().put("applications", apps).put("volume", JSONObject().put("level", 0.4).put("muted", false).put("controlType", "attenuation"))))
    }

    private fun media(s: Socket, number: Int, reason: String? = null) = say(s, MEDIA, JSONObject().put("type", "MEDIA_STATUS").put("requestId", number)
        .put("status", if (reason == null && state == "IDLE") JSONArray() else JSONArray().put(JSONObject().put("mediaSessionId", title).put("playerState", state).putOpt("idleReason", reason).put("currentTime", at))))

    /** The title ends, for one [reason] or another, and the screen says so once. */
    fun end(reason: String) {
        state = "IDLE"
        media(line!!, 0, reason)
    }

    private fun say(s: Socket, about: String, what: JSONObject) {
        val bytes = CastMessage("web-1", "sender-0", about, what.toString()).encode()
        synchronized(s) { s.getOutputStream().apply { write(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array() + bytes); flush() } }
    }

    fun types() = heard.map { it.getString("type") }
    fun last(type: String) = heard.last { it.getString("type") == type }

    override fun close() {
        server.close()
        lines.forEach { runCatching { it.close() } }
    }

    private companion object {
        const val MEDIA = "urn:x-cast:com.google.cast.media"

        val tls: SSLContext by lazy {
            val store = Files.createTempDirectory("cast").resolve("own.p12")
            val tool = java.io.File(System.getProperty("java.home"), "bin/keytool").path
            check(ProcessBuilder(tool, "-genkeypair", "-keyalg", "RSA", "-alias", "cast", "-dname", "CN=screen", "-storetype", "PKCS12", "-keystore", "$store", "-storepass", "secret").start().waitFor() == 0)
            val keys = KeyStore.getInstance("PKCS12").apply { Files.newInputStream(store).use { load(it, "secret".toCharArray()) } }
            val mine = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, "secret".toCharArray()) }
            SSLContext.getInstance("TLS").apply { init(mine.keyManagers, null, null) }
        }
    }
}

/** A television that speaks DLNA, over the server of prepared answers. */
internal class FakeTelevision : AutoCloseable {
    val server = com.medram.aurelplayer.core.FakeServer()
    val calls = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
    @Volatile var state = "NO_MEDIA_PRESENT"
    @Volatile var status = "OK"
    @Volatile var ignoreSeek = false
    @Volatile var at = "0:00:00"
    @Volatile var address = ""
    /** Plays the first so many titles not at all. */
    @Volatile var refuses = 0
    @Volatile var minimal = false
    @Volatile var refuseNextFile = false
    val place = "${server.url}/description.xml"

    init {
        fun reply(text: String, code: Int = 200) = com.medram.aurelplayer.core.FakeServer.Reply(code, text.toByteArray(), mapOf("Content-Type" to "text/xml"))
        server.reply("GET /description.xml") {
            reply(
                """<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device><deviceType>${Screens.RENDERER}</deviceType><friendlyName>Salon &amp; TV</friendlyName><modelName>BRAVIA</modelName><UDN>uuid:7</UDN><serviceList>
                <service><serviceType>${Screens.SOUND}</serviceType><controlURL>/sound</controlURL></service><service><serviceType>${Screens.MANAGER}</serviceType><controlURL>/manager</controlURL></service>
                <service><serviceType>${Screens.TRANSPORT}</serviceType><controlURL>/transport</controlURL></service></serviceList></device></root>""",
            )
        }
        listOf("/sound", "/manager", "/transport").forEach { path ->
            server.reply("POST $path") { ask ->
                val call = ask.headers["soapaction"]!!.trim('"').substringAfter('#')
                val with = Soap.read(ask.body)
                calls += call to with
                if (call == "Play" && refuseNextFile) {
                    refuseNextFile = false
                    return@reply reply("<Fault><errorCode>714</errorCode></Fault>", 500)
                }
                if (minimal && (call == "GetPositionInfo" || call == "GetVolume" || call == "SetAVTransportURI" && !with["CurrentURIMetaData"].isNullOrBlank())) {
                    return@reply reply("<Fault><errorCode>402</errorCode></Fault>", 500)
                }
                val answer = when (call) {
                    "GetProtocolInfo" -> "<Sink>http-get:*:video/mp4:*,http-get:*:video/x-mkv:*,http-get:*:audio/mpeg:*</Sink>"
                    "SetAVTransportURI" -> { address = with["CurrentURI"].orEmpty(); state = "STOPPED"; at = "0:00:00"; "" }
                    "Play" -> { if (refuses-- > 0) status = "ERROR_OCCURRED" else { status = "OK"; state = "PLAYING" }; "" }
                    "Pause" -> { state = "PAUSED_PLAYBACK"; "" }
                    "Stop" -> { state = "STOPPED"; "" }
                    "Seek" -> { if (!ignoreSeek) at = with["Target"].orEmpty(); "" }
                    "GetTransportInfo" -> "<CurrentTransportState>$state</CurrentTransportState><CurrentTransportStatus>$status</CurrentTransportStatus>"
                    "GetPositionInfo" -> "<TrackURI>${Soap.escape(address)}</TrackURI><RelTime>$at</RelTime>"
                    "GetVolume" -> "<CurrentVolume>30</CurrentVolume>"
                    "GetMute" -> "<CurrentMute>0</CurrentMute>"
                    else -> ""
                }
                reply("""<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:${call}Response>$answer</u:${call}Response></s:Body></s:Envelope>""")
            }
        }
    }

    fun count(call: String) = calls.count { it.first == call }
    fun last(call: String) = calls.last { it.first == call }.second

    override fun close() = server.close()
}
