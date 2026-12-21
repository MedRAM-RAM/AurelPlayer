package com.medram.aurelplayer.player

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min

/** The part of the picture to cut off on each side, as fractions 0..1 of the video's width or height. */
data class Crop(val left: Float = 0f, val top: Float = 0f, val right: Float = 0f, val bottom: Float = 0f) {
    val isNone: Boolean get() = left <= 0f && top <= 0f && right <= 0f && bottom <= 0f

    /** The pixel rectangle (x, y, w, h) kept from a [vw] x [vh] video. */
    fun rect(vw: Int, vh: Int): IntArray {
        val x = (left * vw).toInt() and 1.inv()
        val y = (top * vh).toInt() and 1.inv()
        val w = ((vw - x - (right * vw).toInt()).coerceAtLeast(2)) and 1.inv()
        val h = ((vh - y - (bottom * vh).toInt()).coerceAtLeast(2)) and 1.inv()
        return intArrayOf(x, y, w, h)
    }

    /**
     * Scale and shift (in pixels) that make the kept part of a video shown "fit" in a [cw] x [ch] box fill the box.
     * Returns scale, translateX, translateY.
     */
    fun layout(vw: Int, vh: Int, cw: Float, ch: Float): FloatArray {
        if (isNone || vw <= 0 || vh <= 0 || cw <= 0f || ch <= 0f) return floatArrayOf(1f, 0f, 0f)
        val a = vw.toFloat() / vh
        val dw: Float
        val dh: Float
        if (a > cw / ch) { dw = cw; dh = cw / a } else { dh = ch; dw = ch * a }
        val kw = dw * maxOf(1 - left - right, 0.05f)
        val kh = dh * maxOf(1 - top - bottom, 0.05f)
        val rx = (cw - dw) / 2 + left * dw + kw / 2
        val ry = (ch - dh) / 2 + top * dh + kh / 2
        val s = min(cw / kw, ch / kh)
        return floatArrayOf(s, -s * (rx - cw / 2), -s * (ry - ch / 2))
    }

    companion object {
        /** Cuts a [vw] x [vh] video down to the content ratio [ratio] (width / height), centred. */
        fun forRatio(ratio: Float, vw: Int, vh: Int): Crop {
            if (ratio <= 0f || vw <= 0 || vh <= 0) return Crop()
            val a = vw.toFloat() / vh
            return when {
                abs(ratio - a) < 0.01f -> Crop()
                ratio > a -> Crop(top = (1 - a / ratio) / 2, bottom = (1 - a / ratio) / 2)
                else -> Crop(left = (1 - ratio / a) / 2, right = (1 - ratio / a) / 2)
            }
        }

        val presets: List<Pair<String, Float>> = listOf("2.76:1" to 2.76f, "2.39:1" to 2.39f, "2.35:1" to 2.35f, "2:1" to 2f, "1.85:1" to 1.85f, "16:9" to 16f / 9, "4:3" to 4f / 3)
    }
}

/** Finds the black bars of a picture from small preview frames (the server's trickplay thumbnails). */
object BarDetector {
    /**
     * One frame: [luma] holds [w] x [h] brightness values 0..255. Returns the bars as fractions, or null when the frame
     * has no usable picture (all black).
     */
    fun frame(luma: IntArray, w: Int, h: Int, threshold: Int = 28): Crop? {
        if (w < 8 || h < 8 || luma.size < w * h) return null
        val minPixelsRow = (w * 0.02f).toInt().coerceAtLeast(1)
        val minPixelsCol = (h * 0.02f).toInt().coerceAtLeast(1)
        val rows = IntArray(h)
        val cols = IntArray(w)
        for (y in 0 until h) for (x in 0 until w) if (luma[y * w + x] > threshold) { rows[y]++; cols[x]++ }
        val top = rows.indexOfFirst { it >= minPixelsRow }
        val bottom = rows.indexOfLast { it >= minPixelsRow }
        val left = cols.indexOfFirst { it >= minPixelsCol }
        val right = cols.indexOfLast { it >= minPixelsCol }
        if (top < 0 || left < 0 || bottom <= top || right <= left) return null
        return Crop(left.toFloat() / w, top.toFloat() / h, (w - 1 - right).toFloat() / w, (h - 1 - bottom).toFloat() / h)
    }

    /** The bars every frame agrees on (the smallest cut), nothing when under 2 %, never more than 40 % a side. */
    fun combine(frames: List<Crop>): Crop? {
        if (frames.size < 3) return null
        val c = Crop(frames.minOf { it.left }, frames.minOf { it.top }, frames.minOf { it.right }, frames.minOf { it.bottom })
        // One pixel of margin so a soft edge is not cut into.
        val m = 0.004f
        val out = Crop((c.left - m).coerceIn(0f, 0.4f), (c.top - m).coerceIn(0f, 0.4f), (c.right - m).coerceIn(0f, 0.4f), (c.bottom - m).coerceIn(0f, 0.4f))
        return if (out.left + out.right < 0.02f && out.top + out.bottom < 0.02f) null else out
    }
}

/** Five-band graphic equalizer shared by both engines. */
object Eq {
    val freqs = listOf(60, 230, 910, 3600, 14000)
    const val RANGE_DB = 12

    val presets: List<Pair<String, List<Int>>> = listOf(
        "flat" to listOf(0, 0, 0, 0, 0),
        "bass" to listOf(6, 4, 0, 0, 0),
        "treble" to listOf(0, 0, 0, 3, 6),
        "voice" to listOf(-3, -1, 4, 3, -1),
        "movie" to listOf(4, 2, 0, 2, 4),
        "night" to listOf(-4, 0, 3, 2, -2),
    )

    fun parse(s: String): List<Int>? = s.split(',').mapNotNull { it.trim().toIntOrNull() }.takeIf { it.size == freqs.size }?.map { it.coerceIn(-RANGE_DB, RANGE_DB) }

    fun serialize(g: List<Int>): String = g.joinToString(",")

    /** The gain in dB at [hz], interpolated between the five bands on a log scale. */
    fun levelAt(hz: Double, gains: List<Int>): Double {
        if (hz <= freqs.first()) return gains.first().toDouble()
        if (hz >= freqs.last()) return gains.last().toDouble()
        val i = freqs.indexOfLast { it <= hz }
        val t = (ln(hz) - ln(freqs[i].toDouble())) / (ln(freqs[i + 1].toDouble()) - ln(freqs[i].toDouble()))
        return gains[i] + (gains[i + 1] - gains[i]) * t
    }

    /** mpv's `af` value for [gains], or "" when flat. */
    fun mpvFilter(gains: List<Int>): String {
        val parts = freqs.zip(gains).filter { it.second != 0 }.map { (f, g) -> "equalizer=f=$f:t=o:w=2:g=$g" }
        return if (parts.isEmpty()) "" else "lavfi=[" + parts.joinToString(",") + "]"
    }
}
