package com.medram.aurelplayer.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The colour a picture is about, read out of its BlurHash: the short summary the server keeps of every image. Nothing has
 * to be loaded for it, so a page stands on its title's colour from the first frame.
 */
object Ground {
    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#\$%*+,-.:;=?@[]^_{|}~"
    private const val WIDTH = 12
    private const val HEIGHT = 8
    private const val HUES = 24

    /** Every ground is equally dark whatever its hue: white on it always has a contrast of about 12:1. */
    private const val LUMINANCE = 0.034

    /** An opaque ARGB colour, or null when there is no readable summary. */
    fun of(hash: String?): Int? = of(hash, LUMINANCE, 0.28)

    /** The same hue as a solid field to print on: white on it still has a contrast of about 6:1. */
    fun strong(hash: String?): Int? = of(hash, 0.11, 0.45)

    private fun of(hash: String?, target: Double, floor: Double): Int? {
        val pixels = pixels(hash ?: return null) ?: return null
        val weight = DoubleArray(HUES)
        val east = DoubleArray(HUES)
        val north = DoubleArray(HUES)
        var colourful = 0.0
        for ((r, g, b) in pixels) {
            val high = maxOf(r, g, b)
            val low = minOf(r, g, b)
            val chroma = high - low
            if (chroma <= 0) continue
            val hue = when (high) {
                r -> ((g - b) / chroma).mod(6.0)
                g -> (b - r) / chroma + 2
                else -> (r - g) / chroma + 4
            } / 6
            colourful += chroma
            // Bright colours decide; the dark corners of a film still are mostly tinted black.
            val w = chroma * (0.25 + (high + low) / 2)
            val at = (hue * HUES).toInt() % HUES
            weight[at] += w
            east[at] += cos(hue * 2 * PI) * w
            north[at] += sin(hue * 2 * PI) * w
        }
        val mean = colourful / pixels.size
        fun around(of: DoubleArray, at: Int, side: Double) = of[at] + side * (of[(at + HUES - 1) % HUES] + of[(at + 1) % HUES])
        val main = weight.indices.maxBy { around(weight, it, 0.6) }
        val hue = (atan2(around(north, main, 1.0), around(east, main, 1.0)) / (2 * PI)).mod(1.0)
        // A black and white film stays neutral.
        val saturation = (floor + mean * 2.4).coerceAtMost(if (floor < 0.3) 0.76 else 0.82) * (mean / 0.03).coerceAtMost(1.0)
        var light = 0.05 to 0.65
        repeat(16) {
            val middle = (light.first + light.second) / 2
            light = if (luminance(rgb(hue, saturation, middle)) < target) middle to light.second else light.first to middle
        }
        val (r, g, b) = rgb(hue, saturation, light.first)
        fun byte(v: Double) = (v * 255 + 0.5).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }

    /**
     * Where a narrow slice of the picture shows the most, from -1 at its left edge to 1 at its right: the column that
     * differs most from the picture as a whole, with a leaning to the middle. 0 without a readable summary.
     */
    fun slice(hash: String?): Float {
        val pixels = pixels(hash ?: return 0f) ?: return 0f
        val mean = DoubleArray(3) { c -> pixels.sumOf { it[c] } / pixels.size }
        // Squared, so a small bright face counts for more than a wide dark corner.
        val apart = DoubleArray(WIDTH) { x -> (0 until HEIGHT).sumOf { y -> pixels[y * WIDTH + x].let { p -> (0..2).sumOf { abs(p[it] - mean[it]) }.pow(2) } } }
        val middle = (WIDTH - 1) / 2.0
        val best = (1 until WIDTH - 1).maxBy { x -> (apart[x - 1] / 2 + apart[x] + apart[x + 1] / 2) * (1 - 0.4 * abs(x - middle) / middle) }
        return ((best + 0.5) / WIDTH * 2 - 1).toFloat()
    }

    /** The picture drawn from its summary on a very small grid. */
    private fun pixels(hash: String): List<DoubleArray>? {
        if (hash.length < 6 || hash.any { it !in DIGITS }) return null
        fun number(from: Int, to: Int): Int { var v = 0; for (i in from until to) v = v * 83 + DIGITS.indexOf(hash[i]); return v }
        val size = number(0, 1)
        val across = size % 9 + 1
        val down = size / 9 + 1
        if (hash.length != 4 + 2 * across * down) return null
        val most = (number(1, 2) + 1) / 166.0
        val parts = List(across * down) { n ->
            if (n == 0) number(2, 6).let { doubleArrayOf(linear((it shr 16 and 255) / 255.0), linear((it shr 8 and 255) / 255.0), linear((it and 255) / 255.0)) }
            else number(4 + 2 * n, 6 + 2 * n).let { v -> doubleArrayOf(wave(v / 361, most), wave(v / 19 % 19, most), wave(v % 19, most)) }
        }
        val rows = Array(down) { j -> DoubleArray(HEIGHT) { cos(PI * j * (it + 0.5) / HEIGHT) } }
        val columns = Array(across) { i -> DoubleArray(WIDTH) { cos(PI * i * (it + 0.5) / WIDTH) } }
        return List(WIDTH * HEIGHT) { p ->
            val sum = DoubleArray(3)
            for (j in 0 until down) for (i in 0 until across) {
                val basis = rows[j][p / WIDTH] * columns[i][p % WIDTH]
                for (c in 0..2) sum[c] += parts[j * across + i][c] * basis
            }
            DoubleArray(3) { shown(sum[it]) }
        }
    }

    private fun wave(v: Int, most: Double): Double = ((v - 9) / 9.0).let { it * abs(it) } * most
    private fun linear(v: Double) = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    private fun shown(v: Double) = v.coerceIn(0.0, 1.0).let { if (it <= 0.0031308) it * 12.92 else 1.055 * it.pow(1 / 2.4) - 0.055 }
    private fun luminance(c: DoubleArray) = 0.2126 * linear(c[0]) + 0.7152 * linear(c[1]) + 0.0722 * linear(c[2])

    private fun rgb(hue: Double, saturation: Double, light: Double): DoubleArray {
        val reach = saturation * minOf(light, 1 - light)
        fun channel(n: Int): Double { val k = (n + hue * 12) % 12; return light - reach * maxOf(-1.0, minOf(k - 3, 9 - k, 1.0)) }
        return doubleArrayOf(channel(0), channel(8), channel(4))
    }
}
