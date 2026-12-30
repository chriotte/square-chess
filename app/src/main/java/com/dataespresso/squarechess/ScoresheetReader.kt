package com.dataespresso.squarechess

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/**
 * The handwriting recogniser: a small convolutional network (about 200 000 weights, trained by us on
 * synthetic scoresheet boxes made from EMNIST letters and digits) that reads one box,
 * [ScoresheetImage.BOX_H] x [ScoresheetImage.BOX_W], into 32 columns of class log-probabilities for
 * CTC: class 0 is blank, class k is [SCORESHEET_ALPHABET]'s (k-1)th character.
 *
 * Plain Kotlin arithmetic, no libraries, all on the device. The weights file (assets/scoresheet/reader.bin)
 * is: "SSR1", the layer count, then per layer its sizes (out, in, kh, kw), one float scale per output,
 * the int8 weights and the float biases. Layers: four 3x3 convolutions with ReLU and max pooling (2x2,
 * 2x2, 2x1, 2x1), then the 2 remaining rows are stacked as features: two convolutions of width 3 along
 * the columns with ReLU and a final 1x1 to the classes.
 */
class ScoresheetReader(weights: ByteArray) {
    private class Layer(val out: Int, val inp: Int, val kh: Int, val kw: Int, val w: FloatArray, val b: FloatArray)
    private val layers: List<Layer>

    init {
        val buf = ByteBuffer.wrap(weights).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { buf.get(it) }
        require(String(magic, Charsets.US_ASCII) == "SSR1") { "not a scoresheet reader" }
        layers = List(buf.int) {
            val o = buf.int; val i = buf.int; val kh = buf.int; val kw = buf.int
            val scale = FloatArray(o) { buf.float }
            val n = i * kh * kw
            val w = FloatArray(o * n) { k -> buf.get() * scale[k / n] }
            Layer(o, i, kh, kw, w, FloatArray(o) { buf.float })
        }
        require(layers.size == 7 && layers.last().out == SCORESHEET_ALPHABET.length + 1) { "unexpected reader layout" }
    }

    /** Convolution with zero padding (same size), then ReLU when [relu]. Input and output are [c][h][w]. */
    private fun conv(x: FloatArray, h: Int, w: Int, l: Layer, relu: Boolean): FloatArray {
        val y = FloatArray(l.out * h * w)
        val ph = l.kh / 2; val pw = l.kw / 2
        for (o in 0 until l.out) {
            val yo = o * h * w
            java.util.Arrays.fill(y, yo, yo + h * w, l.b[o])
            for (i in 0 until l.inp) {
                val xi = i * h * w
                for (dy in 0 until l.kh) for (dx in 0 until l.kw) {
                    val k = l.w[((o * l.inp + i) * l.kh + dy) * l.kw + dx]
                    if (k == 0f) continue
                    val oy = dy - ph; val ox = dx - pw
                    val yStart = max(0, -oy); val yEnd = minOf(h, h - oy)
                    val xStart = max(0, -ox); val xEnd = minOf(w, w - ox)
                    for (yy in yStart until yEnd) {
                        val src = xi + (yy + oy) * w + ox
                        val dst = yo + yy * w
                        for (xx in xStart until xEnd) y[dst + xx] += k * x[src + xx]
                    }
                }
            }
        }
        if (relu) for (k in y.indices) if (y[k] < 0f) y[k] = 0f
        return y
    }

    private fun pool(x: FloatArray, c: Int, h: Int, w: Int, ph: Int, pw: Int): FloatArray {
        val nh = h / ph; val nw = w / pw
        val y = FloatArray(c * nh * nw)
        for (ch in 0 until c) for (yy in 0 until nh) for (xx in 0 until nw) {
            var m = Float.NEGATIVE_INFINITY
            for (dy in 0 until ph) for (dx in 0 until pw) m = max(m, x[(ch * h + yy * ph + dy) * w + xx * pw + dx])
            y[(ch * nh + yy) * nw + xx] = m
        }
        return y
    }

    /**
     * Reads one normalised box ([ScoresheetImage.normalise]): one frame of log-probabilities per 4
     * columns. The network is convolutional along the row, so only the written part and a margin are
     * computed (the rest is blank): up to 32 frames. [whole] computes all 128 columns, as in training.
     */
    fun read(box: FloatArray, whole: Boolean = false): Array<FloatArray> {
        val full = ScoresheetImage.BOX_W
        var last = 0
        for (y in 0 until ScoresheetImage.BOX_H) for (xx in 0 until full) if (box[y * full + xx] != 0f && xx > last) last = xx
        var h = ScoresheetImage.BOX_H; var c = 1
        var w = if (whole) full else ((last + 1 + 24 + 3) / 4 * 4).coerceIn(32, full)
        var x = if (w == full) box else FloatArray(h * w) { i -> box[(i / w) * full + i % w] }
        val pools = listOf(2 to 2, 2 to 2, 2 to 1, 2 to 1)
        for (k in 0 until 4) {
            x = conv(x, h, w, layers[k], relu = true); c = layers[k].out
            x = pool(x, c, h, w, pools[k].first, pools[k].second); h /= pools[k].first; w /= pools[k].second
        }
        // [c][h][w] -> [c*h][1][w]: feature index is channel * h + row, as in training.
        x = conv(x, 1, w, layers[4], relu = true)
        x = conv(x, 1, w, layers[5], relu = true)
        x = conv(x, 1, w, layers[6], relu = false)
        val classes = layers[6].out
        return Array(w) { t ->
            var m = Float.NEGATIVE_INFINITY
            for (k in 0 until classes) m = max(m, x[k * w + t])
            var s = 0.0
            for (k in 0 until classes) s += exp((x[k * w + t] - m).toDouble())
            val lse = m + ln(s).toFloat()
            FloatArray(classes) { k -> x[k * w + t] - lse }
        }
    }

    companion object {
        const val ASSET = "scoresheet/reader.bin"
    }
}
