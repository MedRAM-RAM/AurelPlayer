package com.medram.aurelplayer.core.cast

import android.util.Xml
import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.LocalNetworks
import com.medram.aurelplayer.core.await
import java.io.IOException
import java.io.StringReader
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser

/** What a DLNA screen answers when it will not. */
internal class Unwilling(val code: Int) : Exception("The screen refused ($code)")

/** Questions to DLNA screens: calls in XML over plain http. */
internal suspend fun <T> retryTimeout(block: suspend () -> T): T = try {
    block()
} catch (e: java.io.InterruptedIOException) {
    castLog("Timeout, retrying once", e)
    kotlinx.coroutines.delay(600)
    block()
}

internal class Soap(private val nets: LocalNetworks?) {
    fun local(host: String) = nets?.addressTo(host) ?: "127.0.0.1"
    fun event(request: Request) = client(request.url.toString()).newCall(request).also { it.timeout().timeout(3, TimeUnit.SECONDS) }

    private val http = OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).followRedirects(false).build()

    /** A screen is on the home network, which need not be the way to the internet. */
    private fun client(url: String) = nets?.networkFor(Addresses.host(url))?.let { http.newBuilder().socketFactory(it.socketFactory).build() } ?: http

    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        client(url).newCall(Request.Builder().url(url).build()).await().use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            it.peekBody(MOST).string()
        }
    }

    suspend fun ask(url: String, service: String, call: String, vararg with: Pair<String, Any>): Map<String, String> = withContext(Dispatchers.IO) {
        val body = """<?xml version="1.0" encoding="utf-8"?>""" +
            """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""" +
            """<u:$call xmlns:u="$service">${with.joinToString("") { (name, value) -> "<$name>${escape(value.toString())}</$name>" }}</u:$call></s:Body></s:Envelope>"""
        // Some screens take the type to the letter only.
        val request = Request.Builder().url(url).header("SOAPAction", "\"$service#$call\"").post(body.toByteArray().toRequestBody(XML)).build()
        retryTimeout { client(url).newCall(request).await().use {
            val answer = read(it.peekBody(MOST).string())
            answer["errorCode"]?.trim()?.toIntOrNull()?.takeIf { code -> code != 0 }?.let { code -> throw Unwilling(code) }
            // Several renderers send an empty SOAP fault when an action or its arguments are unsupported.
            if (it.code == 500) throw Unwilling(500)
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            answer
        } }
    }

    companion object {
        private const val MOST = 1L shl 20
        private val XML = "text/xml; charset=\"utf-8\"".toMediaType()

        fun escape(text: String): String = buildString {
            for (c in text) when {
                c == '&' -> append("&amp;")
                c == '<' -> append("&lt;")
                c == '>' -> append("&gt;")
                c == '"' -> append("&quot;")
                c < ' ' && c != '\n' && c != '\t' -> Unit
                else -> append(c)
            }
        }

        /** Not every screen says what its prefixes stand for, so nobody asks. */
        fun parser(xml: String): XmlPullParser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(StringReader(xml))
        }

        /** The words of an answer, by the names they stand under. */
        fun read(xml: String): Map<String, String> {
            val out = HashMap<String, String>()
            if (xml.isBlank()) return out
            try {
                val p = parser(xml)
                var tag: String? = null
                while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
                    XmlPullParser.START_TAG -> tag = p.name.substringAfter(':')
                    XmlPullParser.END_TAG -> tag = null
                    XmlPullParser.TEXT -> tag?.let { out[it] = out[it].orEmpty() + p.text }
                }
            } catch (_: Exception) {
                // Some screens write what no reader takes to the end; what was read until there counts.
            }
            return out
        }
    }
}

/** Speaks to a DLNA screen: most televisions, Kodi, VLC, set-top boxes. */
internal class Dlna(private val to: Renderer, private val soap: Soap, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) : Beam {
    private var began = false
    private var sentAt = 0L
    /** Where to go as soon as the film runs: before that no screen can. */
    private var first: Long? = null
    private var verifyAt = 0L
    private var attempts = 0
    private var address = ""
    private var last = 0L
    private var volume: Int? = null
    private var muted = false
    private var asked = 0
    private var stoppedAt: Long? = null
    private var foreignAt: Long? = null
    private val events = to.events?.let { Events(it, soap, now) }
    private var refused = false

    private suspend fun transport(call: String, vararg with: Pair<String, Any>) = soap.ask(to.transport, Screens.TRANSPORT, call, "InstanceID" to 0, *with)
    private suspend fun sound(call: String, vararg with: Pair<String, Any>) = to.sound?.let { soap.ask(it, Screens.SOUND, call, "InstanceID" to 0, "Channel" to "Master", *with) }.orEmpty()

    override suspend fun probe() { transport("GetTransportInfo") }

    override suspend fun load(reel: Reel) {
        began = false
        last = 0
        asked = 0
        events?.close()
        stoppedAt = null
        foreignAt = null
        refused = false
        address = file(reel.url)
        attempts = 0
        first = reel.startMs.takeIf { it > 0 }
        // Many take a new title only when they rest.
        try { transport("Stop") } catch (e: Unwilling) { castLog("Optional renderer command", e) }
        try {
            try {
                transport("SetAVTransportURI", "CurrentURI" to reel.url, "CurrentURIMetaData" to describe(reel, to.sinks))
            } catch (e: Unwilling) {
                castLog("Retry without DIDL", e)
                // Some televisions accept the video URL but reject DIDL or its subtitle extensions.
                transport("SetAVTransportURI", "CurrentURI" to reel.url, "CurrentURIMetaData" to "")
            }
            transport("Play", "Speed" to 1)
            sentAt = now()
        } catch (e: Unwilling) {
            castLog("Renderer refused media", e)
            refused = true
        }
    }

    override suspend fun told(): Told {
        if (refused) return Told(Stage.FAILED)
        val state = events?.state()?.let { mapOf("CurrentTransportState" to it) } ?: transport("GetTransportInfo")
        if (asked++ % 4 == 0) runCatchingAnswers {
            volume = sound("GetVolume")["CurrentVolume"]?.trim()?.toIntOrNull()
            muted = sound("GetMute")["CurrentMute"]?.trim() in listOf("1", "true")
        }
        fun say(stage: Stage) = Told(stage, last, volume, muted)
        when (state["CurrentTransportState"]?.trim()) {
            "PLAYING", "PAUSED_PLAYBACK" -> stoppedAt = null
            "ERROR_OCCURRED" -> return say(Stage.FAILED)
            "TRANSITIONING" -> {
                stoppedAt = null
                return say(Stage.WAITING)
            }
            else -> {
                if (state["CurrentTransportStatus"]?.trim() == "ERROR_OCCURRED") return say(Stage.FAILED)
                if (!began) return say(if (now() - sentAt > PATIENCE_MS) Stage.FAILED else Stage.WAITING)
                if (state["CurrentTransportState"]?.trim() !in setOf("STOPPED", "NO_MEDIA_PRESENT")) return say(Stage.WAITING)
                if (stoppedAt == null) stoppedAt = now()
                return say(if (now() - stoppedAt!! >= GRACE_MS) Stage.STOPPED else Stage.WAITING)
            }
        }
        val place = try { transport("GetPositionInfo") } catch (e: Unwilling) { castLog("Position unavailable", e); emptyMap() }
        val track = place["TrackURI"]?.trim().orEmpty()
        // Somebody else sent a title of theirs.
        if (track.startsWith("http") && file(track) != address) {
            if (foreignAt == null) foreignAt = now()
            if (now() - foreignAt!! >= GRACE_MS) return say(Stage.GONE)
            return say(Stage.WAITING)
        }
        foreignAt = null
        began = true
        first?.let {
            val observed = millis(place["RelTime"])
            if (attempts > 0 && (observed == null || kotlin.math.abs(observed - it) <= 5000)) {
                first = null
            } else {
                // Some renderers acknowledge Seek before they can actually seek.
                if (attempts > 0 && now() < verifyAt) return say(Stage.WAITING)
                if (attempts >= 2) return say(Stage.FAILED)
                attempts++
                verifyAt = now() + 2500
                last = it
                runCatchingAnswers { seek(it) }
                return say(Stage.WAITING)
            }
        }
        millis(place["RelTime"])?.let { last = it }
        return say(if (state["CurrentTransportState"]?.trim() == "PLAYING") Stage.PLAYING else Stage.PAUSED)
    }

    /** What a screen will not do is not worth the film. */
    private suspend fun runCatchingAnswers(block: suspend () -> Unit) = try { block() } catch (e: Unwilling) { castLog("Optional renderer command", e) }

    override suspend fun play() { events?.invalidate(); transport("Play", "Speed" to 1) }
    override suspend fun pause() { events?.invalidate(); transport("Pause") }
    override suspend fun stop() { transport("Stop") }
    override suspend fun seek(positionMs: Long) { transport("Seek", "Unit" to "REL_TIME", "Target" to clock(positionMs)) }

    // shortcut: every screen met so far counts to 100. If one does not, read its range from the service's description.
    override suspend fun volume(percent: Int) {
        sound("SetVolume", "DesiredVolume" to percent.coerceIn(0, 100))
        volume = percent
    }

    override suspend fun mute(on: Boolean) {
        sound("SetMute", "DesiredMute" to if (on) 1 else 0)
        muted = on
    }

    /** The subtitle goes along with the title, so another one means sending it again. */
    override suspend fun lines(index: Int?): Boolean = false

    override fun close() { events?.close() }

    companion object {
        /** A screen that has not begun by then never will. */
        private const val GRACE_MS = 10_000L
        private const val PATIENCE_MS = 15_000L

        private fun file(url: String) = url.substringBefore('?').lowercase()

        internal fun clock(ms: Long): String = (ms.coerceAtLeast(0) / 1000).let { "%d:%02d:%02d".format(java.util.Locale.ROOT, it / 3600, it / 60 % 60, it % 60) }

        /** From "1:02:03.500"; null for "NOT_IMPLEMENTED" and the like. */
        internal fun millis(clock: String?): Long? {
            val part = clock?.trim()?.split(':')?.takeIf { it.size == 3 } ?: return null
            val seconds = part[2].toDoubleOrNull() ?: return null
            return ((part[0].toLongOrNull() ?: return null) * 3600 + (part[1].toLongOrNull() ?: return null) * 60) * 1000 + (seconds * 1000).toLong()
        }

        /** The HTTP response and DIDL must advertise the same seek and conversion capabilities. */
        internal fun features(direct: Boolean): String {
            val how = if (direct) "DLNA.ORG_OP=01;DLNA.ORG_CI=0" else "DLNA.ORG_OP=00;DLNA.ORG_CI=1"
            return "$how;DLNA.ORG_FLAGS=01700000000000000000000000000000"
        }

        /** The title as DLNA describes it, with its subtitle said in each way that screens listen to. */
        internal fun describe(reel: Reel, sinks: List<String>): String {
            val e = Soap::escape
            val mime = mime(reel.mime, sinks)
            val lines = reel.lines.firstOrNull { it.index == reel.shown }
            val length = if (reel.durationMs > 0) """ duration="${clock(reel.durationMs)}.000"""" else ""
            val kind = if (reel.item.kind == ItemKind.MOVIE) "object.item.videoItem.movie" else "object.item.videoItem"
            return buildString {
                append("""<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/" """)
                append("""xmlns:sec="http://www.sec.co.kr/" xmlns:pv="http://www.pv.com/pvns/"><item id="1" parentID="0" restricted="1">""")
                append("<dc:title>${e(listOfNotNull(reel.title, reel.detail).joinToString(" · "))}</dc:title><upnp:class>$kind</upnp:class>")
                reel.picture?.let { append("<upnp:albumArtURI>${e(it)}</upnp:albumArtURI>") }
                append("<res protocolInfo=\"http-get:*:$mime:${features(reel.direct)}\"$length")
                lines?.let { append(""" pv:subtitleFileUri="${e(it.url)}" pv:subtitleFileType="SRT"""") }
                append(">${e(reel.url)}</res>")
                lines?.let {
                    append("""<res protocolInfo="http-get:*:text/srt:*">${e(it.url)}</res>""")
                    append("""<sec:SubtitleUri xmlns:sec="http://www.samsung.com/sec/">${e(it.url)}</sec:SubtitleUri>""")
                    append("""<sec:CaptionInfoEx sec:type="srt">${e(it.url)}</sec:CaptionInfoEx><sec:CaptionInfo sec:type="srt">${e(it.url)}</sec:CaptionInfo>""")
                }
                append("</item></DIDL-Lite>")
            }
        }

        private val twins = listOf(setOf("video/x-matroska", "video/x-mkv", "video/mkv"), setOf("video/mpeg", "video/vnd.dlna.mpeg-tts", "video/mp2t"), setOf("video/x-msvideo", "video/avi", "video/x-avi", "video/x-divx"))

        /** The screen's own name for a kind of file. */
        internal fun mime(ours: String, sinks: List<String>): String = if (ours in sinks) ours else twins.firstOrNull { ours in it }?.firstOrNull { it in sinks } ?: ours

        /** The containers the server may send as they are. A screen that says nothing gets those that nearly all know. */
        internal fun containers(sinks: List<String>): String {
            if (sinks.none { it.startsWith("video/") }) return "mp4,m4v,mkv,ts,mpegts"
            return buildList {
                if ("video/mp4" in sinks) addAll(listOf("mp4", "m4v", "mov"))
                if (sinks.any { it in twins[0] }) add("mkv")
                if (sinks.any { it in twins[1] }) addAll(listOf("ts", "mpegts", "m2ts"))
                if (sinks.any { it in twins[2] }) add("avi")
                if ("video/webm" in sinks) add("webm")
            }.joinToString(",")
        }

        internal fun mimeOf(container: String?): String = when (container?.substringBefore(',')?.lowercase()) {
            "mkv", "matroska" -> "video/x-matroska"
            "ts", "mpegts", "m2ts" -> "video/mpeg"
            "avi" -> "video/x-msvideo"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }
    }
}
