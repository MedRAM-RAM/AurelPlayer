package com.medram.aurelplayer.core.cast

import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.PlaybackMode
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.Segments
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.Source
import com.medram.aurelplayer.core.source
import com.medram.aurelplayer.core.forSource
import com.medram.aurelplayer.core.SubtitleFormats
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLEncoder
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.model.api.CodecProfile
import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.DirectPlayProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.EncodingContext
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.ProfileCondition
import org.jellyfin.sdk.model.api.ProfileConditionType
import org.jellyfin.sdk.model.api.ProfileConditionValue
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.jellyfin.sdk.model.api.SubtitleProfile
import org.jellyfin.sdk.model.api.TranscodeSeekInfo
import org.jellyfin.sdk.model.api.TranscodingProfile

private const val PLENTY = 120_000_000
/** Enough for a good picture in 1080p, and little enough for any screen's network. */
private const val CAREFUL = 12_000_000

/** Google says H.264 only for these; every other screen with Chromecast shows HEVC too. */
private val simple = Regex("(?i)^(chromecast|google nest hub.*|google home hub|nest hub.*)$")

/**
 * What the server is told of a screen. A [careful] one is for a screen that failed at the first try: it gets what every one of
 * them shows, made for it from the start. [burn] has the server draw the subtitle into the picture.
 */
internal fun profile(screen: Screen, careful: Boolean, burn: Boolean, limit: Int): DeviceProfile {
    val cast = screen.tongue == Tongue.CAST
    val plain = careful || cast && simple.matches(screen.model.trim())
    val bitrate = (if (limit > 0) limit else PLENTY).let { if (careful) minOf(it, CAREFUL) else it }
    fun must(what: ProfileConditionValue, how: ProfileConditionType, value: String) = ProfileCondition(condition = how, property = what, value = value, isRequired = false)
    val h264 = buildList {
        if (cast || careful) {
            add(must(ProfileConditionValue.VIDEO_LEVEL, ProfileConditionType.LESS_THAN_EQUAL, if (plain) "41" else "52"))
            add(must(ProfileConditionValue.VIDEO_BIT_DEPTH, ProfileConditionType.LESS_THAN_EQUAL, "8"))
        }
        if (plain) add(must(ProfileConditionValue.WIDTH, ProfileConditionType.LESS_THAN_EQUAL, "1920"))
        if (plain) add(must(ProfileConditionValue.HEIGHT, ProfileConditionType.LESS_THAN_EQUAL, "1080"))
    }
    return DeviceProfile(
        name = "Aurel Player, ${screen.tongue.title}",
        maxStreamingBitrate = bitrate,
        maxStaticBitrate = bitrate,
        directPlayProfiles = if (careful) emptyList() else if (cast) listOfNotNull(
            DirectPlayProfile(container = "mp4,m4v", videoCodec = if (plain) "h264" else "h264,hevc", audioCodec = "aac,mp3", type = DlnaProfileType.VIDEO),
            DirectPlayProfile(container = "webm", videoCodec = "vp8,vp9", audioCodec = "opus,vorbis", type = DlnaProfileType.VIDEO),
        ) else listOf(
            DirectPlayProfile(container = Dlna.containers(screen.renderer?.sinks.orEmpty()), videoCodec = "h264,hevc,mpeg4,mpeg2video,vp8,vp9", audioCodec = "aac,mp3,mp2,ac3,eac3,opus,vorbis", type = DlnaProfileType.VIDEO),
        ),
        transcodingProfiles = listOf(
            TranscodingProfile(
                container = if (cast && !plain) "mp4" else "ts", type = DlnaProfileType.VIDEO, videoCodec = if (plain) "h264" else "h264,hevc", audioCodec = if (cast) "aac,mp3" else "aac,ac3,mp3",
                protocol = if (cast) MediaStreamProtocol.HLS else MediaStreamProtocol.HTTP, estimateContentLength = false, transcodeSeekInfo = TranscodeSeekInfo.AUTO,
                copyTimestamps = false, context = EncodingContext.STREAMING, enableSubtitlesInManifest = false,
                maxAudioChannels = if (cast || careful) "2" else "6", minSegments = if (cast) 2 else 0, segmentLength = 0, breakOnNonKeyFrames = false,
                conditions = emptyList(), enableAudioVbrEncoding = true,
            ),
        ),
        containerProfiles = emptyList(),
        codecProfiles = listOfNotNull(
            CodecProfile(type = CodecType.VIDEO, codec = "h264", conditions = h264, applyConditions = emptyList()).takeIf { h264.isNotEmpty() },
            // Dolby Vision without a picture for other screens comes out green and violet on them.
            CodecProfile(
                type = CodecType.VIDEO, codec = "hevc", applyConditions = emptyList(),
                conditions = listOf(must(ProfileConditionValue.VIDEO_RANGE_TYPE, ProfileConditionType.NOT_EQUALS, "DOVI")),
            ),
            // Neither kind of screen can be told which sound of a file to play.
            CodecProfile(type = CodecType.VIDEO_AUDIO, conditions = listOf(must(ProfileConditionValue.IS_SECONDARY_AUDIO, ProfileConditionType.EQUALS, "false")), applyConditions = emptyList()),
        ),
        subtitleProfiles = listOf("srt", "subrip", "ass", "ssa", "vtt", "webvtt", "mov_text", "pgssub", "dvdsub", "dvbsub").map {
            SubtitleProfile(format = it, method = if (burn) SubtitleDeliveryMethod.ENCODE else SubtitleDeliveryMethod.EXTERNAL)
        },
    )
}

/** What a screen gets, and all this device knows about it. */
internal class Feed(val stream: StreamInfo, val reel: Reel, val audio: Int?, val subtitle: Int?, val burned: Boolean, /** What the screen's clock leaves out. */ val skippedMs: Long) {
    /** The screen can go to any place by itself. */
    val free: Boolean get() = reel.direct || reel.pieces != null
}

/** Makes a title ready for [screen]. [usual] chooses the sound and the subtitle where [picks] has none. */
internal suspend fun JellyfinClient.feed(
    id: UUID, screen: Screen, settings: PlayerSettings, picks: Picks, startMs: Long, careful: Boolean, burn: Boolean, usual: suspend (StreamInfo) -> Picks,
): Feed {
    val origin = session?.source
    val effective = settings.forSource(origin)
    val limit = effective.maxBitrateMbps * 1_000_000
    val convert = careful && origin != Source.AURELIO
    // The player's own ways do not count for another screen, and the account's sound does.
    val plain = effective.copy(playbackMode = PlaybackMode.AUTO, audioLanguage = "")
    suspend fun ask(audio: Int?, subtitle: Int, burn: Boolean) =
        serverStream(id, plain, convert, Picks(picks.version, audio, subtitle), JellyfinClient.Far(profile(screen, convert, burn, limit), startMs, convert))
    var s = ask(picks.audio, Picks.NO_SUBTITLE, burn = false)
    fun heard() = s.audioPick?.let(s.audio::getOrNull)
    val habit = if (picks.audio == null || picks.subtitle == null) usual(s) else picks
    val audio = picks.audio ?: habit.audio ?: heard()?.index
    val subtitle = (picks.subtitle ?: habit.subtitle)?.takeIf { it != Picks.NO_SUBTITLE }?.let { wanted -> s.subtitles.firstOrNull { it.index == wanted } }
    val burned = subtitle != null && (burn || !SubtitleFormats.isText(subtitle.codec))
    if (burned || audio != heard()?.index) s = ask(audio, if (burned) subtitle.index else Picks.NO_SUBTITLE, burned)
    val local = session?.isAurelLink == true && Addresses.isLoopback(Addresses.host(api.baseUrl!!))
    // Local Aurel URLs stay on this phone. Casting publishes only the resources of this reel.
    val base = if (local) api.baseUrl!!.trimEnd('/') else reach(screen.host)
    val key = session?.takeIf { !it.isAurelLink }?.token
    fun signed(url: String) = base + com.medram.aurelplayer.core.Yts.media(url).removePrefix(api.baseUrl!!.trimEnd('/')) + if (key == null) "" else (if ('?' in url) "&" else "?") + "ApiKey=" + URLEncoder.encode(key, "UTF-8")
    val direct = s.method == PlayMethod.DIRECT_PLAY
    val kind = s.container?.substringBefore(',')?.lowercase().orEmpty()
    // Some screens go by the ending of the name.
    var url = if (direct && kind.isNotEmpty()) s.url.replaceFirst("/stream?", "/stream.$kind?") else s.url
    val hls = url.substringBefore('?').endsWith(".m3u8")
    val skipped = if (direct || hls) 0 else startMs
    if (!direct) url = streamOrigin(url, skipped)
    val mime = if (hls) "application/x-mpegURL" else if (direct) Dlna.mimeOf(s.container) else "video/mpeg"
    val ending = if (screen.tongue == Tongue.CAST) "vtt" else "srt"
    val lines = if (burned) emptyList() else s.subtitles.filter { SubtitleFormats.isText(it.codec) }.map {
        // What is made from the middle on starts at nought, and so must its subtitle.
        Lines(it.index, it.title, it.language, signed("${api.baseUrl!!.trimEnd('/')}/Videos/$id/${s.mediaSourceId}/Subtitles/${it.index}/${Segments.msToTicks(if (local) 0L else skipped)}/Stream.$ending"),
            if (local) skipped else 0L, picks.timing?.takeIf { _ -> local && it.index == picks.subtitle })
    }
    val item = s.item
    val reel = Reel(
        item, signed(url), mime, if (!hls) null else if (url.contains("SegmentContainer=mp4", ignoreCase = true)) Pieces.MP4 else Pieces.TS, direct,
        title = item.seriesName ?: item.name, detail = if (item.kind == ItemKind.EPISODE) listOfNotNull(item.episodeLabel, item.name).joinToString(" ") else item.year?.toString(),
        picture = picture(item)?.let { base + it.removePrefix(api.baseUrl!!.trimEnd('/')) },
        durationMs = ((item.runtimeMs ?: 0) - skipped).coerceAtLeast(0), startMs = startMs - skipped, lines = lines, shown = subtitle?.index?.takeIf { !burned },
    )
    return Feed(s, reel, audio, subtitle?.index, burned, skipped)
}

// HLS and direct playback seek on the receiver. Progressive transcodes start at zero
// on the receiver, so only those have a non-zero origin on the server.
internal fun streamOrigin(url: String, skipped: Long): String {
    val match = Regex("(?i)([?&])StartTimeTicks=[^&]*")
    val value = "StartTimeTicks=${Segments.msToTicks(skipped)}"
    return when {
        match.containsMatchIn(url) -> match.replace(url) { it.groupValues[1] + value }
        skipped == 0L -> url
        else -> url + (if ('?' in url) "&" else "?") + value
    }
}

private fun picture(item: Item): String? = item.backdropUrl ?: item.thumbUrl ?: item.posterUrl

/** The library's address as a screen at [host] reaches it: "this device" and names only this network knows mean nothing there. */
internal suspend fun JellyfinClient.reach(host: String): String {
    val base = api.baseUrl!!.trimEnd('/')
    val at = Addresses.host(base)
    if (Addresses.isLoopback(host)) return base
    val other = when {
        Addresses.isLoopback(at) -> withContext(Dispatchers.IO) { networks.addressTo(host) }
        Addresses.v4(at) != null || !base.startsWith("http://") -> null
        else -> withContext(Dispatchers.IO) { runCatching { InetAddress.getAllByName(at).firstNotNullOfOrNull { (it as? Inet4Address)?.hostAddress } }.getOrNull() }?.takeIf(Addresses::isLocal)
    } ?: return base
    return base.replaceFirst(if (at == "::1") "[$at]" else at, other)
}
