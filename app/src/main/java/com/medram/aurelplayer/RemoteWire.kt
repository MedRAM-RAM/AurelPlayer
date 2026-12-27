package com.medram.aurelplayer

import com.medram.aurelplayer.core.*
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Stable action names survive shrinking. No URLs, credentials or local files are accepted. */
internal object RemoteWire {
    private val simple = mapOf("pause" to Order.Pause, "resume" to Order.Resume, "stop" to Order.Stop,
        "toggle" to Order.Toggle, "next" to Order.Next, "previous" to Order.Previous, "rewind" to Order.Rewind,
        "forward" to Order.Forward, "home" to Order.Home, "settings" to Order.Settings, "search" to Order.Search)

    fun encode(order: Order): JSONObject {
        val data = JSONObject()
        val action = when (order) {
            is Order.Play -> {
                data.put("items", JSONArray(order.items.drop(order.first).take(100).map { it.toString() }))
                    .putOpt("position", order.positionMs).putOpt("source", order.picks.version)
                    .putOpt("audio", order.picks.audio).putOpt("subtitle", order.picks.subtitle)
                order.picks.timing?.let { data.put("offset", it.offsetMs).put("rate", it.stretch) }
                "play"
            }
            is Order.Queue -> { data.put("items", JSONArray(order.items.take(100).map { it.toString() })).put("end", order.end); "queue" }
            is Order.Key -> { data.put("button", order.key.name); "key" }
            is Order.Seek -> { data.put("position", order.positionMs); "seek" }
            is Order.Volume -> { data.put("value", order.percent); "volume" }
            is Order.VolumeStep -> { data.put("up", order.up); "step" }
            is Order.Mute -> { data.putOpt("on", order.on); "mute" }
            is Order.Audio -> { data.put("index", order.index); "audio" }
            is Order.Subtitle -> { data.put("index", order.index).put("shift", order.shiftMs); "subtitle" }
            is Order.Text -> { data.put("text", order.text.take(4000)); "text" }
            else -> simple.entries.first { it.value == order }.key
        }
        return data.put("action", action)
    }

    fun decode(data: JSONObject): Order? = with(data) {
        fun items() = getJSONArray("items").let { ids ->
            require(ids.length() in 1..100)
            List(ids.length()) { UUID.fromString(ids.getString(it)) }
        }
        when (val name = getString("action")) {
            "play" -> Order.Play(items(), positionMs = optLong("position", -1).takeIf { it >= 0 },
                picks = Picks(optString("source").ifEmpty { null }, optInt("audio", -1).takeIf { it >= 0 },
                    optInt("subtitle", -2).takeIf { it >= -1 }, CaptionClock.checked(optLong("offset", Long.MIN_VALUE), optDouble("rate"))))
            "queue" -> Order.Queue(items(), getBoolean("end"))
            "key" -> Order.Key(RemoteKey.valueOf(getString("button")))
            "seek" -> Order.Seek(getLong("position").coerceAtLeast(0))
            "volume" -> Order.Volume(getInt("value").coerceIn(0, 100))
            "step" -> Order.VolumeStep(getBoolean("up"))
            "mute" -> Order.Mute(if (has("on")) getBoolean("on") else null)
            "audio" -> Order.Audio(getInt("index"))
            "subtitle" -> Order.Subtitle(getInt("index"), shiftMs = optLong("shift").coerceIn(-5000, 5000))
            "text" -> Order.Text(getString("text").take(4000))
            else -> simple[name]
        }
    }
}
