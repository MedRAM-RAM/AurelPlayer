package com.medram.aurelplayer.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.SubtitleEdge
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MPVLib.MpvEndFileReason
import dev.jdtech.mpv.MPVLib.MpvEvent
import dev.jdtech.mpv.MPVLib.MpvFormat
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** libmpv: its own FFmpeg decoders, libass subtitles, hardware decoding through MediaCodec. */
class MpvEngine(
    private val context: Context,
    private val authHeader: String,
    s: PlayerSettings,
) : PlaybackEngine, MPVLib.EventObserver {
    override var listener: EngineListener? = null
    override val kind = EngineKind.MPV
    override val caps = Cap.entries.toSet()
    override val sessionPlayer: Player? = null

    private val main = Handler(Looper.getMainLooper())
    private val mpv: MPVLib = requireNotNull(MPVLib.create(context)) { "libmpv could not start" }
    private val seekStepSec = s.seekStepSec
    @Volatile private var released = false
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    private val focus = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setOnAudioFocusChangeListener({ change ->
            if (!released && change < 0) interrupted()
        }, main).build()
    private val unplug = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: android.content.Intent) {
            if (intent.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) interrupted()
        }
    }

    // Values pushed by mpv's property events.
    @Volatile private var timePos = 0.0
    @Volatile private var duration = 0.0
    @Volatile private var paused = true
    @Volatile internal var dialogue = ""
        private set
    @Volatile private var loaded = false
    @Volatile private var speed = 1.0
    @Volatile private var starved = false
    @Volatile private var seeking = false
    /** When it was last sent to another place, until mpv has arrived there. */
    @Volatile private var sentAt = 0L
    @Volatile private var cacheEnd = 0.0
    @Volatile private var width = 0
    @Volatile private var height = 0
    @Volatile private var videoCodec: String? = null
    @Volatile private var fps = 0.0
    @Volatile private var videoBitrate = 0.0
    @Volatile private var audioCodec: String? = null
    @Volatile private var channels = 0
    @Volatile private var dropped = 0L
    @Volatile private var arriving = 0L
    private val cushion = Cushion()

    private var selectedSid = "no"
    private var pending: MediaSpec? = null
    private var pendingExternal = mutableListOf<Pair<Uri, String?>>()
    private var subDelayMs = 0L
    private var subStretch = 1.0
    private var audioDelayMs = 0L

    init {
        set("config", "no")
        set("idle", "yes")
        // The Compose surface can arrive after the file opens, or be absent while minimized.
        set("vo", "null")
        set("gpu-context", "android")
        set("opengl-es", "yes")
        set("hwdec", "mediacodec,mediacodec-copy")
        set("hwdec-codecs", "all")
        set("ao", "audiotrack,opensles")
        set("audio-channels", "auto-safe")
        set("force-window", "no")
        set("keep-open", "yes")
        set("sid", "no")
        set("save-position-on-quit", "no")
        set("cache", "yes")
        set("demuxer-max-bytes", "${(if (s.cacheMb > 0) s.cacheMb else 64)}MiB")
        set("demuxer-max-back-bytes", "32MiB")
        set("volume-max", "300")
        set("sub-auto", "no")
        set("tls-verify", "yes")
        runCatching { set("tls-ca-file", caFile().absolutePath) }
        if (s.audioLanguage.isNotBlank()) set("alang", s.audioLanguage)
        if (s.subtitleLanguage.isNotBlank()) set("slang", s.subtitleLanguage)
        mpv.init()
        mpv.addObserver(this)
        runCatching {
            val filter = android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            context.registerReceiver(unplug, filter, Context.RECEIVER_NOT_EXPORTED)
        }
        mpv.observeProperty("eof-reached", MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("time-pos", MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("paused-for-cache", MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("seeking", MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("duration", MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("pause", MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("speed", MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("demuxer-cache-time", MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("video-params/w", MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("video-params/h", MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("sub-text", MpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("video-format", MpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("container-fps", MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("video-bitrate", MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("audio-codec-name", MpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("audio-params/channel-count", MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("frame-drop-count", MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("cache-speed", MpvFormat.MPV_FORMAT_INT64)
    }

    private fun set(name: String, value: String) { runCatching { mpv.setOptionString(name, value) } }
    private fun prop(name: String, value: String) { if (!released) runCatching { mpv.setPropertyString(name, value) } }
    private fun cmd(vararg args: String) { if (!released) runCatching { mpv.command(arrayOf(*args)) } }
    private fun str(name: String): String? = if (released) null else runCatching { mpv.getPropertyString(name) }.getOrNull()

    /** The system's trusted certificates in PEM form: mpv's TLS cannot read the Android store itself. */
    private fun caFile(): File {
        val f = File(context.cacheDir, "cacert.pem")
        if (f.exists() && f.length() > 0) return f
        val store = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        f.bufferedWriter().use { w ->
            store.aliases().toList().forEach { alias ->
                (store.getCertificate(alias) as? X509Certificate)?.let { c ->
                    w.write("-----BEGIN CERTIFICATE-----\n")
                    w.write(Base64.encodeToString(c.encoded, Base64.NO_WRAP).chunked(64).joinToString("\n"))
                    w.write("\n-----END CERTIFICATE-----\n")
                }
            }
        }
        return f
    }

    override fun load(media: MediaSpec) {
        dialogue = ""
        loaded = false
        timePos = media.startMs / 1000.0
        duration = 0.0
        pending = media
        pendingExternal.clear()
        // A comma separates entries of this list option; "%N%" quotes a value that contains one.
        prop("http-header-fields", "%${"Authorization: $authHeader".length}%Authorization: $authHeader")
        prop("start", if (media.startMs > 0) "%.3f".format(Locale.ROOT, media.startMs / 1000.0) else "0")
        play()
        cmd("loadfile", media.url, "replace")
    }

    override fun event(eventId: Int) {
        when (eventId) {
            MpvEvent.MPV_EVENT_FILE_LOADED -> {
                loaded = true
                prop("sid", selectedSid)
                val m = pending
                pending = null
                m?.subtitles?.forEach { t ->
                    cmd("sub-add", t.url, if (t.default || t.forced) "select" else "auto", t.label ?: "", t.language ?: "")
                }
                pendingExternal.forEach { (uri, name) -> cmd("sub-add", uri.toString(), "select", name ?: "File") }
                pendingExternal.clear()
                if (subDelayMs != 0L || subStretch != 1.0) setSubtitleTime(subDelayMs, subStretch)
                if (audioDelayMs != 0L) setAudioDelay(audioDelayMs)
            }
            MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> sentAt = 0
            MpvEvent.MPV_EVENT_SHUTDOWN -> Unit
        }
    }

    override fun eventEndFile(reason: Int, error: Int) {
        when (reason) {
            MpvEndFileReason.MPV_END_FILE_REASON_EOF -> main.post { if (!released) listener?.onEnded() }
            MpvEndFileReason.MPV_END_FILE_REASON_ERROR -> main.post { if (!released) listener?.onError("MPV_ERROR_$error") }
        }
    }

    override fun eventProperty(property: String) {
        if (property == "sub-text") dialogue = ""
    }

    override fun eventProperty(property: String, value: Long) {
        when (property) {
            "video-params/w" -> width = value.toInt()
            "video-params/h" -> { height = value.toInt(); applyCrop() }
            "audio-params/channel-count" -> channels = value.toInt()
            "frame-drop-count" -> dropped = value
            // With enough ahead nothing is asked for, and what was measured last stands.
            "cache-speed" -> if (value > 0) arriving = value
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos" -> timePos = value
            "duration" -> duration = value
            "speed" -> speed = value
            "demuxer-cache-time" -> cacheEnd = value
            "container-fps" -> fps = value
            "video-bitrate" -> videoBitrate = value
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "pause" -> paused = value
            "paused-for-cache" -> {
                // By itself mpv goes on with one second, and stops again at once.
                if (value && !starved && !seeking) cushion.dry(SystemClock.elapsedRealtime()).let { main.post { prop("cache-pause-wait", "${it / 1000}") } }
                starved = value
            }
            "seeking" -> seeking = value
        }
        if (property == "eof-reached" && value && loaded) main.post {
            if (!released) {
                audio.abandonAudioFocusRequest(focus)
                listener?.onEnded()
            }
        }
    }

    override fun eventProperty(property: String, value: String) {
        when (property) {
            "sub-text" -> dialogue = value
            "video-format" -> videoCodec = value
            "audio-codec-name" -> audioCodec = value
        }
    }

    override fun addSubtitle(uri: Uri, name: String?) {
        if (loaded) cmd("sub-add", uri.toString(), "select", name ?: "File") else pendingExternal += uri to name
    }

    override fun play() {
        if (released) return
        if (audio.requestAudioFocus(focus) != android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            pause()
            return
        }
        if (loaded && str("eof-reached") == "yes" && timePos >= duration - 0.1) seekTo(0)
        prop("pause", "no")
    }

    private fun interrupted() {
        if (paused) return
        pause()
        listener?.onInterrupted()
    }

    override fun pause() {
        prop("pause", "yes")
        audio.abandonAudioFocusRequest(focus)
    }
    override fun seekTo(positionMs: Long) {
        timePos = positionMs / 1000.0
        sentAt = SystemClock.elapsedRealtime()
        cmd("seek", "%.3f".format(Locale.ROOT, positionMs / 1000.0), "absolute")
    }
    override fun seekBack() = cmd("seek", "-$seekStepSec", "relative")
    override fun seekForward() = cmd("seek", "$seekStepSec", "relative")
    override fun setSpeed(speed: Float) = prop("speed", speed.toString())

    override fun snapshot(): EngineSnapshot {
        val pos = (timePos * 1000).toLong().coerceAtLeast(0)
        return EngineSnapshot(
            isPlaying = loaded && !paused,
            // A place mpv is at already brings no word that it has arrived.
            ready = loaded && !starved && !seeking && SystemClock.elapsedRealtime() - sentAt > ARRIVAL_MS,
            positionMs = pos,
            durationMs = (duration * 1000).toLong().coerceAtLeast(0),
            bufferedMs = ((cacheEnd * 1000).toLong() - pos).coerceAtLeast(0),
            speed = speed.toFloat(),
            videoWidth = width,
            videoHeight = height,
            videoCodec = videoCodec,
            frameRate = fps.toFloat().takeIf { it > 0 },
            bitrateKbps = (videoBitrate / 1000).toInt().takeIf { it > 0 },
            audioCodec = audioCodec,
            audioChannels = channels.takeIf { it > 0 },
            droppedFrames = dropped.toInt(),
            speedKbps = (arriving * 8 / 1000).toInt().takeIf { it > 0 },
        )
    }

    override fun tracks(): List<EngineTrack> {
        val count = str("track-list/count")?.toIntOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until count) {
                val type = when (str("track-list/$i/type")) {
                    "audio" -> TrackType.AUDIO
                    "sub" -> TrackType.SUBTITLE
                    else -> continue
                }
                val id = str("track-list/$i/id") ?: continue
                val lang = str("track-list/$i/lang")?.takeIf { it != "und" }
                val title = str("track-list/$i/title")
                val forced = str("track-list/$i/forced") == "yes"
                add(
                    EngineTrack(
                        id = id,
                        type = type,
                        title = title ?: lang?.let { Locale.forLanguageTag(it).displayLanguage.ifBlank { it } } ?: "#$id",
                        language = lang,
                        codec = str("track-list/$i/codec")?.uppercase(),
                        channels = str("track-list/$i/demux-channel-count")?.toIntOrNull(),
                        forced = forced,
                        sdh = title?.contains("SDH", true) == true,
                        signs = title?.let { it.contains("sign", true) || it.contains("song", true) } == true,
                        default = str("track-list/$i/default") == "yes",
                        external = str("track-list/$i/external") == "yes",
                        selected = str("track-list/$i/selected") == "yes",
                    ),
                )
            }
        }
    }

    override fun selectTrack(type: TrackType, id: String?) {
        if (type == TrackType.SUBTITLE) selectedSid = id ?: "no"
        prop(if (type == TrackType.AUDIO) "aid" else "sid", id ?: "no")
    }

    override fun setSubtitleTime(offsetMs: Long, stretch: Double) {
        subDelayMs = offsetMs
        subStretch = stretch
        prop("sub-delay", "%.3f".format(Locale.ROOT, offsetMs / 1000.0))
        prop("sub-speed", "%.6f".format(Locale.ROOT, stretch))
    }
    override fun setAudioDelay(ms: Long) { audioDelayMs = ms; prop("audio-delay", "%.3f".format(Locale.ROOT, ms / 1000.0)) }

    override fun setVideoAdjust(a: VideoAdjust) {
        prop("brightness", a.brightness.toString())
        prop("contrast", a.contrast.toString())
        prop("saturation", a.saturation.toString())
        prop("gamma", a.gamma.toString())
        prop("hue", a.hue.toString())
    }

    /** Presets built from mpv's own scalers; no extra shader files are bundled. */
    override fun setShader(shader: Shader) {
        when (shader) {
            Shader.NONE -> {
                prop("scale", "bilinear"); prop("cscale", "bilinear"); prop("dscale", "bilinear")
                prop("deband", "no"); prop("sigmoid-upscaling", "no"); prop("correct-downscaling", "no")
            }
            Shader.ANIME -> {
                prop("scale", "ewa_lanczossharp"); prop("cscale", "ewa_lanczossharp"); prop("dscale", "mitchell")
                prop("deband", "yes"); prop("sigmoid-upscaling", "yes"); prop("correct-downscaling", "yes")
            }
            Shader.SHARP -> {
                prop("scale", "ewa_lanczossharp"); prop("cscale", "spline36"); prop("dscale", "mitchell")
                prop("deband", "no"); prop("sigmoid-upscaling", "no"); prop("correct-downscaling", "yes")
            }
        }
    }

    override fun setAspect(ratio: String?) = prop("video-aspect-override", ratio ?: "-1")
    override fun setVolumeBoost(percent: Int) = prop("volume", percent.coerceIn(100, 300).toString())
    override fun setEqualizer(gains: List<Int>?) = prop("af", gains?.let { Eq.mpvFilter(it) }.orEmpty())

    private var crop: Crop? = null
    private var appliedCrop = ""

    override fun setCrop(crop: Crop?) { this.crop = crop?.takeUnless { it.isNone }; appliedCrop = "?"; applyCrop() }

    /** Needs the video's size, so it runs again once mpv reports it. */
    private fun applyCrop() {
        val c = crop
        val value = if (c == null) "" else if (width > 0 && height > 0) c.rect(width, height).let { "${it[2]}x${it[3]}+${it[0]}+${it[1]}" } else return
        if (value == appliedCrop) return
        appliedCrop = value
        prop("video-crop", value)
    }

    override fun setDeinterlace(on: Boolean) = prop("deinterlace", if (on) "yes" else "no")

    override fun setVideoEnabled(enabled: Boolean) = prop("vid", if (enabled) "auto" else "no")

    override fun frameStep(forward: Boolean) {
        pause()
        cmd(if (forward) "frame-step" else "frame-back-step")
    }

    override fun screenshot(dir: File): File? {
        dir.mkdirs()
        val file = File(dir, "Aurel_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date()) + ".jpg")
        cmd("screenshot-to-file", file.absolutePath, "subtitles")
        return file.takeIf { it.exists() && it.length() > 0 }
    }

    private companion object {
        const val ARRIVAL_MS = 1_500L
    }

    override fun release() {
        if (released) return
        released = true
        runCatching { context.unregisterReceiver(unplug) }
        audio.abandonAudioFocusRequest(focus)
        runCatching { mpv.removeObserver(this) }
        runCatching { mpv.detachSurface() }
        runCatching { mpv.destroy() }
    }

    @Composable
    override fun Surface(modifier: Modifier, resize: ResizeMode, settings: PlayerSettings) {
        AndroidView(
            factory = { c ->
                SurfaceView(c).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(h: SurfaceHolder) {
                            if (released) return
                            runCatching { mpv.attachSurface(h.surface) }
                            prop("force-window", "yes")
                            prop("vo", "gpu")
                        }

                        override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hgt: Int) {
                            prop("android-surface-size", "${w}x$hgt")
                        }

                        override fun surfaceDestroyed(h: SurfaceHolder) {
                            if (released) return
                            prop("vo", "null")
                            prop("force-window", "no")
                            runCatching { mpv.detachSurface() }
                        }
                    })
                }
            },
            update = {
                when (resize) {
                    ResizeMode.FIT -> { prop("keepaspect", "yes"); prop("panscan", "0") }
                    ResizeMode.FILL -> { prop("keepaspect", "yes"); prop("panscan", "1") }
                    ResizeMode.STRETCH -> { prop("keepaspect", "no"); prop("panscan", "0") }
                }
                applySubtitleStyle(settings)
            },
            modifier = modifier,
        )
    }

    private fun applySubtitleStyle(s: PlayerSettings) {
        prop("sub-scale", s.subtitleSize.toString())
        prop("sub-pos", (100 - s.subtitleBottomPercent).coerceIn(0, 100).toString())
        prop("sub-color", "#%06X".format(Locale.ROOT, s.subtitleColor.toInt() and 0xFFFFFF))
        prop("sub-bold", if (s.subtitleBold) "yes" else "no")
        prop("sub-border-style", if (s.subtitleBackground) "background-box" else "outline-and-shadow")
        prop("sub-back-color", "#%02X000000".format(Locale.ROOT, if (s.subtitleBackground) s.subtitleBoxPercent * 255 / 100 else 0xFF))
        prop("sub-border-size", if (!s.subtitleBackground && s.subtitleEdge == SubtitleEdge.OUTLINE) "2" else "0")
        prop("sub-shadow-offset", if (!s.subtitleBackground && s.subtitleEdge == SubtitleEdge.SHADOW) "2" else "0")
    }
}
