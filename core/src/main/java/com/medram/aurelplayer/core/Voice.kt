package com.medram.aurelplayer.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Tells talk from music, noise and laughter. It is the voice detector of Silero (MIT licence, `licenses/`), a small neural network,
 * worked out here without a library: `voice.bin` holds its numbers in two bytes each, written by `tools/voice/pack.py`.
 */
internal class Voice {
    private val spectrum = Spectrum(128)
    private val sound = FloatArray(AHEAD + PIECE + AHEAD)
    private val pitches = FloatArray(65)
    private val layers = arrayOf(FloatArray(4 * 65), FloatArray(4 * 128), FloatArray(2 * 64), FloatArray(64), FloatArray(128))
    private val gates = FloatArray(4 * 128)
    private val said = FloatArray(128)
    private val kept = FloatArray(128)

    /** How likely somebody speaks in the [PIECE] samples of [samples] from [from] on. The pieces of a sound have to come one after the other. */
    fun of(samples: FloatArray, from: Int): Float {
        // The end of the piece before stands in front, and what follows is this one's end mirrored.
        System.arraycopy(sound, PIECE, sound, 0, AHEAD)
        System.arraycopy(samples, from, sound, AHEAD, PIECE)
        for (i in 0 until AHEAD) sound[AHEAD + PIECE + i] = sound[AHEAD + PIECE - 2 - i]
        for (frame in 0 until 4) {
            spectrum.of(sound, frame * 64, pitches)
            for (k in pitches.indices) layers[0][frame * 65 + k] = sqrt(pitches[k])
        }
        for (i in 0 until 4) Numbers.layers[i].run(layers[i], layers[i + 1])
        remember(layers[4])
        var sum = Numbers.last
        for (i in 0 until 128) if (said[i] > 0f) sum += said[i] * Numbers.ends[i]
        return sigmoid(sum)
    }

    /** What was heard before weighs in: a memory of 128 numbers, of which each piece forgets some and learns some. */
    private fun remember(heard: FloatArray) {
        Numbers.memory.bias.copyInto(gates)
        Numbers.memory.add(heard, 0, 128, 0, gates, 0)
        Numbers.memory.add(said, 0, 128, 128, gates, 0)
        for (i in 0 until 128) {
            kept[i] = sigmoid(gates[128 + i]) * kept[i] + sigmoid(gates[i]) * tanh(gates[256 + i])
            said[i] = sigmoid(gates[384 + i]) * tanh(kept[i])
        }
    }

    private fun sigmoid(x: Float) = 1f / (1f + exp(-x))

    /** One layer: each of its [outs] numbers is a sum of the numbers of three neighbouring frames, each with a weight of its own. */
    private class Layer(from: ByteBuffer, private val ins: Int, val outs: Int, private val step: Int) {
        private val scales = FloatArray(outs) { from.float }
        val bias = FloatArray(outs) { from.float }
        private val weights = FloatArray(ins * outs * (if (step > 0) 3 else 1)) { from.short * scales[it % outs] }

        fun run(x: FloatArray, y: FloatArray) {
            val frames = x.size / ins
            for (at in 0 until y.size / outs) {
                bias.copyInto(y, at * outs)
                for (k in 0 until 3) {
                    val frame = at * step + k - 1
                    if (frame in 0 until frames) add(x, frame * ins, ins, k * ins, y, at * outs)
                }
            }
            for (i in y.indices) if (y[i] < 0f) y[i] = 0f
        }

        /** Adds [count] numbers of [x], times their weights from row [row] on, to [y]. Many are zero and cost nothing. */
        fun add(x: FloatArray, from: Int, count: Int, row: Int, y: FloatArray, to: Int) {
            for (i in 0 until count) {
                val v = x[from + i]
                if (v == 0f) continue
                val w = (row + i) * outs
                for (o in 0 until outs) y[to + o] += v * weights[w + o]
            }
        }
    }

    /** The numbers the network learned, read once. */
    private object Numbers {
        private val file: ByteBuffer = ByteBuffer.wrap(Voice::class.java.getResourceAsStream("/voice.bin")!!.use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
        val layers = arrayOf(Layer(file, 65, 128, 1), Layer(file, 128, 64, 2), Layer(file, 64, 64, 2), Layer(file, 64, 128, 1))
        val memory = Layer(file, 256, 512, 0)
        val ends = FloatArray(128) { file.float }
        val last = file.float
    }

    companion object {
        /** 32 ms of sound. */
        const val PIECE = 256
        private const val AHEAD = 32
    }
}
