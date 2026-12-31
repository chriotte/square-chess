package com.dataespresso.squarechess

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Finding the move boxes on a photo of a scoresheet. Pure arithmetic on a grey image (no Android),
 * so the website can run the same steps.
 *
 * 1. The page is scaled to [ScoresheetImage.WIDTH] pixels wide. Ink is what is darker than the paper
 *    around it; anything off the paper (a table, a hand) is left out.
 * 2. The page is turned level: the angle at which the rows of ink line up best.
 * 3. Ruled lines (dotted or solid) are long horizontal runs of ink. Lines with the same left and right
 *    ends, evenly spaced, form a column of rows; a sheet usually has two such columns.
 * 4. In each column, the line that divides White from Black is the vertical line that crosses nearly
 *    every row.
 * 5. A box is the space above a row's line. Its ink is kept by pieces: specks, dots of the ruled line
 *    and dashes of the dividing line are dropped.
 */

/** A grey image: [px] holds rows of [width] values. */
class GreyImage(val width: Int, val height: Int, val px: FloatArray) {
    operator fun get(x: Int, y: Int) = px[y * width + x]
    init { require(px.size == width * height) }
}

/**
 * One box on the sheet: [ink] in 0..1 (1 is ink), and where it is on the levelled page. [struck]: the
 * box had writing crossed out, which [ink] leaves out (what is left is the move written instead).
 */
class SheetBox(val ink: GreyImage, val x: Int, val y: Int, val column: Int, val row: Int, val black: Boolean, val struck: Boolean = false) {
    /** Total ink, in pixels' worth. */
    val amount: Float = ink.px.sum()
}

/** A part of the levelled page. */
class PageArea(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * What was found on one page: the boxes in reading order (row by row, White then Black, columns left to
 * right). [header] is the part above the move boxes, where the players' names usually are.
 */
class SheetPage(val boxes: List<SheetBox>, val page: GreyImage, val angle: Double, val rowHeight: Float, val header: PageArea? = null) {
    /** Rows found (each with a White and a Black box). */
    val rows: Int get() = boxes.size / 2
}

object ScoresheetImage {
    const val WIDTH = 1200
    /** Height and width of a box as the recogniser takes it. */
    const val BOX_H = 32
    const val BOX_W = 128
    private const val INK = 0.35f
    /** How far above the move boxes the header is looked for, in rows. */
    private const val HEADER_ROWS = 6

    /** The image turned a quarter clockwise. */
    fun rotateQuarter(img: GreyImage): GreyImage {
        val w = img.width; val h = img.height
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = img.px[y * w + x]
        return GreyImage(h, w, out)
    }

    /** For each output index: the first source index and the weight of each source index it covers. */
    private class AreaWeights(val first: IntArray, val weights: Array<FloatArray>)

    private fun areaWeights(src: Int, dst: Int): AreaWeights {
        val scale = src.toDouble() / dst
        val first = IntArray(dst)
        val weights = Array(dst) { o ->
            val a = o * scale; val b = (o + 1) * scale
            val i0 = floor(a).toInt(); val i1 = min(src, kotlin.math.ceil(b).toInt())
            first[o] = i0
            FloatArray(max(0, i1 - i0)) { k -> val i = i0 + k; ((min(b, i + 1.0) - max(a, i.toDouble())) / scale).toFloat() }
        }
        return AreaWeights(first, weights)
    }

    /** Area-averaging resize (exact for shrinking), rows then columns. */
    fun resize(src: GreyImage, w: Int, h: Int): GreyImage {
        val xw = areaWeights(src.width, w); val yw = areaWeights(src.height, h)
        val tmp = FloatArray(w * src.height)
        for (y in 0 until src.height) {
            val row = y * src.width; val out = y * w
            for (x in 0 until w) {
                val f = xw.first[x]; val ws = xw.weights[x]
                var acc = 0f
                for (k in ws.indices) acc += src.px[row + f + k] * ws[k]
                tmp[out + x] = acc
            }
        }
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val f = yw.first[y]; val ws = yw.weights[y]; val o = y * w
            for (k in ws.indices) {
                val wk = ws[k]; val r = (f + k) * w
                for (x in 0 until w) out[o + x] += tmp[r + x] * wk
            }
        }
        return GreyImage(w, h, out)
    }

    /** Mean over a (2r+1) square, clipped at the edges: running sums along rows, then down columns. */
    fun boxBlur(img: GreyImage, r: Int): FloatArray {
        val w = img.width; val h = img.height
        val rows = FloatArray(w * h)
        for (y in 0 until h) {
            val base = y * w
            var sum = 0.0
            for (x in 0 until min(w, r)) sum += img.px[base + x]
            for (x in 0 until w) {
                if (x + r < w) sum += img.px[base + x + r]
                if (x - r - 1 >= 0) sum -= img.px[base + x - r - 1]
                rows[base + x] = (sum / (min(w - 1, x + r) - max(0, x - r) + 1)).toFloat()
            }
        }
        val out = FloatArray(w * h)
        val col = DoubleArray(w)
        for (y in 0 until min(h, r)) for (x in 0 until w) col[x] += rows[y * w + x]
        for (y in 0 until h) {
            if (y + r < h) { val b = (y + r) * w; for (x in 0 until w) col[x] += rows[b + x] }
            if (y - r - 1 >= 0) { val b = (y - r - 1) * w; for (x in 0 until w) col[x] -= rows[b + x] }
            val n = min(h - 1, y + r) - max(0, y - r) + 1
            val o = y * w
            for (x in 0 until w) out[o + x] = (col[x] / n).toFloat()
        }
        return out
    }

    /** Ink darkness 0..1 relative to the paper around it; 0 off the paper. */
    fun inkMap(grey: GreyImage): GreyImage {
        val small = boxBlur(grey, max(8, grey.width / 60))
        val large = boxBlur(grey, max(8, grey.width / 25))
        // The paper's brightness: the 90th percentile, from a histogram of whole grey levels.
        val hist = IntArray(257)
        for (v in large) hist[v.toInt().coerceIn(0, 256)]++
        var paper = 0f; var seen = 0
        for (level in hist.indices) { seen += hist[level]; if (seen >= large.size * 0.9) { paper = level.toFloat(); break } }
        val out = FloatArray(grey.px.size)
        for (i in out.indices) {
            if (large[i] <= 0.62f * paper) continue
            val bg = max(small[i], large[i])
            out[i] = ((bg - grey.px[i]) / max(bg, 1f) / 0.3f).coerceIn(0f, 1f)
        }
        return GreyImage(grey.width, grey.height, out)
    }

    /** Pixels in horizontal runs of at least [minLen], bridging gaps up to [gap] (dotted lines). */
    fun runsH(b: BooleanArray, w: Int, h: Int, gap: Int, minLen: Int): BooleanArray {
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            var start = -1; var last = -1
            fun close() { if (start >= 0 && last - start + 1 >= minLen) for (x in start..last) out[y * w + x] = true }
            for (x in 0 until w) if (b[y * w + x]) {
                if (start < 0 || x - last > gap) { close(); start = x }
                last = x
            }
            close()
        }
        return out
    }

    fun runsV(b: BooleanArray, w: Int, h: Int, gap: Int, minLen: Int): BooleanArray {
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            var start = -1; var last = -1
            fun close() { if (start >= 0 && last - start + 1 >= minLen) for (y in start..last) out[y * w + x] = true }
            for (y in 0 until h) if (b[y * w + x]) {
                if (start < 0 || y - last > gap) { close(); start = y }
                last = y
            }
            close()
        }
        return out
    }

    /** The angle (degrees) that lines the marked pixels up in rows best. */
    fun skew(mask: BooleanArray, w: Int, h: Int): Double {
        val total = mask.count { it }
        if (total == 0) return 0.0
        val step = max(1, total / 40_000)
        val xs = ArrayList<Int>(); val ys = ArrayList<Int>()
        var n = 0
        for (i in mask.indices) if (mask[i]) { if (n++ % step == 0) { xs += i % w; ys += i / w } }
        var best = 0.0; var bestScore = -1.0
        var a = -12.0
        while (a <= 12.001) {
            val t = Math.toRadians(a); val c = cos(t); val s = sin(t)
            val off = w + h
            val hist = IntArray(2 * (w + h) + 2)
            for (k in xs.indices) hist[(ys[k] * c - xs[k] * s).toInt() + off]++
            var score = 0.0
            for (v in hist) score += v.toDouble() * v
            if (score > bestScore) { bestScore = score; best = a }
            a += 0.25
        }
        return best
    }

    /** Turns the image by [deg] about its centre (bilinear), as the levelling needs. */
    fun rotate(img: GreyImage, deg: Double): GreyImage {
        if (deg == 0.0) return img
        val w = img.width; val h = img.height
        val t = Math.toRadians(deg); val c = cos(t); val s = sin(t)
        val cx = w / 2.0; val cy = h / 2.0
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val dx = x - cx; val dy = y - cy
            val sx = c * dx - s * dy + cx
            val sy = s * dx + c * dy + cy
            val x0 = floor(sx).toInt(); val y0 = floor(sy).toInt()
            if (x0 < 0 || y0 < 0 || x0 + 1 >= w || y0 + 1 >= h) continue
            val fx = (sx - x0).toFloat(); val fy = (sy - y0).toFloat()
            val i = y0 * w + x0
            out[y * w + x] = (img.px[i] * (1 - fx) + img.px[i + 1] * fx) * (1 - fy) + (img.px[i + w] * (1 - fx) + img.px[i + w + 1] * fx) * fy
        }
        return GreyImage(w, h, out)
    }

    /** A horizontal line piece. */
    class Segment(var y: Double, var x0: Int, var x1: Int)

    /** Horizontal line pieces from the run mask: runs on neighbouring rows that overlap are one line. */
    fun segments(hm: BooleanArray, w: Int, h: Int): List<Segment> {
        class Open(var ySum: Double, var n: Int, var x0: Int, var x1: Int, var lastY: Int)
        val all = ArrayList<Open>()
        var open = ArrayList<Open>()
        for (y in 0 until h) {
            val runs = ArrayList<IntArray>()
            var x = 0
            while (x < w) {
                if (hm[y * w + x]) { val s = x; while (x < w && hm[y * w + x]) x++; runs += intArrayOf(s, x - 1) } else x++
            }
            val touched = ArrayList<Open>()
            for ((s, e) in runs) {
                var hit: Open? = null
                for (o in open) if (o.lastY >= y - 2 && min(e, o.x1) - max(s, o.x0) > 0.5 * min(e - s, o.x1 - o.x0)) { hit = o; break }
                if (hit != null) { hit.ySum += y; hit.n++; hit.x0 = min(hit.x0, s); hit.x1 = max(hit.x1, e); hit.lastY = y }
                else { hit = Open(y.toDouble(), 1, s, e, y); all += hit }
                touched += hit
            }
            open = ArrayList(open.filter { it.lastY >= y - 2 && it !in touched } + touched)
        }
        return all.map { Segment(it.ySum / it.n, it.x0, it.x1) }
    }

    private fun median(v: List<Double>): Double = v.sorted().let { s -> if (s.isEmpty()) 0.0 else if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2 }

    /** Columns of rows: line pieces with about the same ends, evenly spaced; at least four rows. */
    fun columns(segs: List<Segment>, w: Int): List<List<Segment>> {
        val tol = 0.04 * w
        val groups = ArrayList<ArrayList<Segment>>()
        for (s in segs.sortedBy { it.x0 }) {
            if (s.x1 - s.x0 < 0.12 * w) continue
            val g = groups.firstOrNull { g -> abs(median(g.map { it.x0.toDouble() }) - s.x0) < tol && abs(median(g.map { it.x1.toDouble() }) - s.x1) < tol }
            if (g != null) g += s else groups += arrayListOf(s)
        }
        val result = ArrayList<List<Segment>>()
        for (g in groups) {
            val merged = ArrayList<Segment>()
            for (s in g.sortedBy { it.y }) {
                val last = merged.lastOrNull()
                if (last != null && abs(last.y - s.y) < 6) { last.y = (last.y + s.y) / 2; last.x0 = min(last.x0, s.x0); last.x1 = max(last.x1, s.x1) }
                else merged += Segment(s.y, s.x0, s.x1)
            }
            if (merged.size < 4) continue
            val gaps = merged.zipWithNext { a, b -> b.y - a.y }
            val med = median(gaps)
            var best = listOf<Segment>(); var cur = arrayListOf(merged[0])
            for (k in gaps.indices) {
                if (gaps[k] > 0.6 * med && gaps[k] < 1.6 * med) cur += merged[k + 1]
                else { if (cur.size > best.size) best = cur; cur = arrayListOf(merged[k + 1]) }
            }
            if (cur.size > best.size) best = cur
            if (best.size >= 4) result += best
        }
        return result.sortedBy { g -> g[0].x0 }
    }

    /** The dividing line's x in a column: the vertical line that crosses most rows (between 25% and 80% across). */
    fun divider(vm: BooleanArray, w: Int, ys: List<Double>, x0: Int, x1: Int): Int {
        val cw = x1 - x0
        val cover = DoubleArray(cw)
        for (k in 0 until ys.size - 1) {
            val ya = ys[k].toInt() + 3; val yb = ys[k + 1].toInt() - 3
            if (yb <= ya) continue
            val cnt = IntArray(cw)
            for (x in 0 until cw) for (y in ya until yb) if (vm[y * w + x0 + x]) cnt[x]++
            for (x in 0 until cw) {
                var m = 0
                for (d in -2..2) { val xx = x + d; if (xx in 0 until cw) m = max(m, cnt[xx]) }
                if (m >= 0.75 * (yb - ya)) cover[x] += 1.0
            }
        }
        val lo = (0.25 * cw).toInt(); val hi = (0.8 * cw).toInt()
        var best = lo
        for (x in lo until hi) if (cover[x] > cover[best]) best = x
        return x0 + best
    }

    /** Finds the boxes on one page. [grey] is the photo in grey levels 0..255, any size. */
    fun findBoxes(grey: GreyImage): SheetPage {
        val scale = WIDTH.toDouble() / grey.width
        val g = resize(grey, WIDTH, (grey.height * scale).roundToInt().coerceAtLeast(1))
        val w = g.width; val h = g.height
        var d = inkMap(g)
        var b = BooleanArray(w * h) { d.px[it] > INK }
        val angle = skew(runsH(b, w, h, 6, 50), w, h)
        d = rotate(d, angle)
        b = BooleanArray(w * h) { d.px[it] > INK }
        val hm = runsH(b, w, h, 6, 60)
        val vm = runsV(b, w, h, 10, 20)
        val boxes = ArrayList<SheetBox>()
        var spacing = 0f
        var gridTop = Int.MAX_VALUE; var gridLeft = w; var gridRight = 0
        for ((ci, col0) in columns(segments(hm, w, h), w).withIndex()) {
            val x0 = median(col0.map { it.x0.toDouble() }).toInt(); val x1 = median(col0.map { it.x1.toDouble() }).toInt()
            // All lines of a column are drawn alike: a solid line among dotted ones is a diagram's edge.
            val fills = col0.map { s ->
                val yy = s.y.roundToInt()
                val prof = BooleanArray(x1 - x0) { x -> (max(0, yy - 2)..min(h - 1, yy + 2)).any { y -> b[y * w + x0 + x] } }
                val chunks = (0..prof.size - 20 step 20).map { st -> (st until st + 20).count { prof[it] } / 20.0 }.sorted()
                if (chunks.isEmpty()) 0.0 else chunks[(chunks.size * 0.25).toInt()]
            }
            val med = median(fills)
            val col = col0.filterIndexed { k, _ -> !(fills[k] >= 0.97 && med < 0.9) }
            if (col.size < 4) continue
            val ys = col.map { it.y }
            val sp = median(ys.zipWithNext { a, c -> c - a }).toFloat()
            spacing = max(spacing, sp)
            gridTop = min(gridTop, (ys[0] - sp).toInt()); gridLeft = min(gridLeft, x0); gridRight = max(gridRight, x1)
            val sx = divider(vm, w, ys, x0, x1)
            // Clear the ruled lines and the divider, so they do not join the writing.
            val clean = d.px.copyOf()
            for (y0 in ys) {
                val yy = y0.roundToInt()
                for (y in max(0, yy - 4)..min(h - 1, yy + 4)) for (x in 0 until w) if (hm[y * w + x]) clean[y * w + x] = 0f
            }
            for (y in 0 until h) for (x in max(0, sx - 4)..min(w - 1, sx + 4)) if (vm[y * w + x]) clean[y * w + x] = 0f
            for (r in ys.indices) {
                val yPrev = if (r == 0) ys[0] - sp else ys[r - 1]
                val yLine = ys[r]
                for (side in 0..1) {
                    val cx0 = if (side == 0) x0 + 2 else sx + 4
                    val cx1 = if (side == 0) sx - 3 else min(w, x1 + (0.05 * (x1 - x0)).toInt())
                    val cy0 = max(0, (yPrev - 0.2 * sp).toInt()); val cy1 = min(h, (yLine + 0.25 * sp).toInt())
                    if (cx1 - cx0 < 4 || cy1 - cy0 < 4) continue
                    val ink = boxInk(clean, w, cx0, cy0, cx1, cy1, yPrev, yLine, sp.toDouble(), side == 1)
                    val struck = strikeOut(ink, sp.toDouble(), listOf(yPrev - cy0, yLine - cy0))
                    boxes += SheetBox(struck.ink, cx0, cy0, ci, r, side == 1, struck.struck)
                }
            }
        }
        return SheetPage(boxes, d, angle, spacing, if (boxes.isEmpty()) null else header(d, gridTop, gridLeft, gridRight, spacing))
    }

    /**
     * The part of the page above the move boxes (at most [HEADER_ROWS] rows' height), trimmed to its
     * ink: the players' names are written there on most sheets. Null when there is no room or no ink.
     */
    fun header(d: GreyImage, gridTop: Int, gridLeft: Int, gridRight: Int, sp: Float): PageArea? {
        val bottom = gridTop - (0.15 * sp).toInt()
        val top = max(0, bottom - (HEADER_ROWS * sp).toInt())
        val margin = (0.5 * sp).toInt()
        val left = max(0, gridLeft - margin); val right = min(d.width, gridRight + margin)
        if (bottom - top < sp || right - left < 4 * sp) return null
        var minX = right; var maxX = -1; var minY = bottom; var maxY = -1
        for (y in top until bottom) for (x in left until right) if (d[x, y] > INK) {
            minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
        }
        if (maxX < 0) return null
        val pad = (0.2 * sp).toInt()
        val x0 = max(left, minX - pad); val y0 = max(top, minY - pad)
        return PageArea(x0, y0, min(right, maxX + pad + 1) - x0, min(bottom, maxY + pad + 1) - y0)
    }

    /** What is left of a box once crossed-out writing is taken away; [struck] when there was some. */
    class Struck(val ink: GreyImage, val struck: Boolean)

    /**
     * Crossed-out writing in a box: a player who wrote a wrong move strikes it through (or scribbles over
     * it) and writes the right one beside it or above it. The struck writing is taken away, so the box
     * reads as what was written instead; a box with nothing else in it becomes empty.
     *
     * A strike-through is a long level stroke through the middle of a piece of writing that crosses at
     * least three other strokes (the crossbar of an H or an E crosses fewer, and so does a dash or an
     * equals sign). A scribble is a wide piece of ink that fills two thirds of its outline or more (letters that touch, written with a thick pen, fill about half). One struck letter
     * is not found this way; the decoder copes with an extra letter.
     */
    fun strikeOut(ink: GreyImage, sp: Double, lines: List<Double> = emptyList()): Struck {
        val w = ink.width; val h = ink.height
        val b = BooleanArray(w * h) { ink.px[it] > INK }
        // Pieces of ink (8-connected), with their outlines.
        val label = IntArray(w * h)
        val stack = IntArray(w * h)
        val minXs = ArrayList<Int>(); val maxXs = ArrayList<Int>(); val minYs = ArrayList<Int>(); val maxYs = ArrayList<Int>(); val areas = ArrayList<Int>()
        for (start in b.indices) {
            if (!b[start] || label[start] != 0) continue
            val id = areas.size + 1
            var n = 0; stack[n++] = start; label[start] = id
            var x0 = w; var x1 = -1; var y0 = h; var y1 = -1; var area = 0
            while (n > 0) {
                val i = stack[--n]; area++
                val x = i % w; val y = i / w
                x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (b[j] && label[j] == 0) { label[j] = id; stack[n++] = j }
                }
            }
            minXs += x0; maxXs += x1; minYs += y0; maxYs += y1; areas += area
        }
        if (areas.isEmpty()) return Struck(ink, false)
        // The height of the writing: the median height of the pieces as tall as a letter.
        val heights = areas.indices.map { maxYs[it] - minYs[it] + 1 }.filter { it >= 0.25 * sp }.sorted()
        if (heights.isEmpty()) return Struck(ink, false)
        val textH = heights[heights.size / 2].toDouble()
        // A pen stroke is unbroken; a dotted ruled line is not.
        val gap = 1
        val struck = BooleanArray(areas.size)
        for (y in 0 until h) {
            var x = 0
            while (x < w) {
                if (!b[y * w + x]) { x++; continue }
                // A level run of ink, bridging small gaps.
                val start = x; var last = x
                while (x < w && (b[y * w + x] || x - last <= gap)) { if (b[y * w + x]) last = x; x++ }
                val len = last - start + 1
                if (len < 1.8 * textH) continue
                // Not what is left of a ruled line where the writing crosses it.
                if (lines.any { abs(y - it) < 0.15 * sp }) continue
                val id = label[y * w + start] - 1
                // In the middle of its piece of writing, not a line under or over it.
                val ph = maxYs[id] - minYs[id] + 1
                if (ph < 0.5 * textH || y < minYs[id] + 0.2 * ph || y > maxYs[id] - 0.2 * ph) continue
                // Strokes it crosses: columns with ink well above and well below the run.
                val near = (0.2 * textH).toInt(); val far = (0.5 * textH).toInt()
                var crossings = 0; var inCrossing = false; var lastCross = -10
                for (cx in start..last) {
                    fun inkIn(ya: Int, yb: Int): Boolean {
                        for (yy in max(0, ya)..min(h - 1, yb)) for (xx in max(0, cx - 1)..min(w - 1, cx + 1)) if (b[yy * w + xx]) return true
                        return false
                    }
                    val crossing = inkIn(y - far, y - near) && inkIn(y + near, y + far)
                    if (crossing) {
                        if (!inCrossing && cx - lastCross > gap + 1) crossings++
                        inCrossing = true; lastCross = cx
                    } else inCrossing = false
                }
                if (crossings < 3) continue
                // Struck: every piece the run touches, and pieces the run passes through.
                for (cx in start..last) { val l = label[y * w + cx]; if (l > 0) struck[l - 1] = true }
                for (k in areas.indices) {
                    val mid = (minXs[k] + maxXs[k]) / 2
                    if (mid in start..last && y in minYs[k]..maxYs[k]) struck[k] = true
                }
            }
        }
        // Scribbles: wide pieces that fill most of their outline.
        for (k in areas.indices) {
            val bw = maxXs[k] - minXs[k] + 1; val bh = maxYs[k] - minYs[k] + 1
            if (bw >= 1.0 * textH && bh >= 0.5 * textH && areas[k] >= 0.65 * bw * bh) struck[k] = true
        }
        if (struck.none { it }) return Struck(ink, false)
        val out = FloatArray(w * h)
        for (i in out.indices) {
            // Keep a kept piece's soft edge (the pixels around it below the ink level) too.
            val l = label[i]
            if (l > 0) { if (!struck[l - 1]) out[i] = ink.px[i]; continue }
            if (ink.px[i] <= 0f) continue
            val x = i % w; val y = i / w
            var keep = false; var touched = false
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx; val ny = y + dy
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val nl = label[ny * w + nx]
                if (nl > 0) { touched = true; if (!struck[nl - 1]) keep = true }
            }
            if (keep || !touched) out[i] = ink.px[i]
        }
        // What is left is too little to be a move: the box only held struck writing.
        val left = (0 until areas.size).filter { !struck[it] }.sumOf { areas[it] }
        if (left < 0.01 * sp * sp) return Struck(GreyImage(w, h, FloatArray(w * h)), true)
        return Struck(GreyImage(w, h, out), true)
    }

    /** The writing in one box: pieces of ink centred in the row, without specks, line dots or divider dashes. */
    private fun boxInk(px: FloatArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, yPrev: Double, yLine: Double, sp: Double, blackSide: Boolean): GreyImage {
        val cw = x1 - x0; val ch = y1 - y0
        val c = FloatArray(cw * ch) { i -> px[(y0 + i / cw) * w + x0 + i % cw] }
        val label = IntArray(cw * ch)
        val keep = BooleanArray(cw * ch)
        val stack = IntArray(cw * ch)
        val members = IntArray(cw * ch)
        var next = 0
        for (start in c.indices) {
            if (c[start] <= INK || label[start] != 0) continue
            next++
            var sp0 = 0; stack[sp0++] = start; label[start] = next
            var count = 0
            var minX = cw; var maxX = 0; var minY = ch; var maxY = 0; var sumY = 0.0
            while (sp0 > 0) {
                val i = stack[--sp0]; members[count++] = i
                val x = i % cw; val y = i / cw
                minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y); sumY += y
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= cw || ny >= ch) continue
                    val j = ny * cw + nx
                    if (label[j] == 0 && c[j] > INK) { label[j] = next; stack[sp0++] = j }
                }
            }
            val area = count
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            val cy = sumY / area + y0
            if (area < 0.004 * sp * sp) continue
            if (cy <= yPrev + 0.05 * sp || cy >= yLine + 0.12 * sp) continue
            if (bh < 0.12 * sp && cy > yLine - 0.15 * sp && bw < 0.3 * sp) continue
            val nearDivider = if (blackSide) minX < 0.1 * sp else maxX + 1 > cw - 0.1 * sp
            if (nearDivider && bw < 0.08 * sp) continue
            for (k in 0 until count) keep[members[k]] = true
        }
        // Keep a pixel's soft edge too (one pixel around the kept pieces).
        val out = FloatArray(cw * ch)
        for (y in 0 until ch) for (x in 0 until cw) {
            var k = false
            for (dy in -1..1) { for (dx in -1..1) { val nx = x + dx; val ny = y + dy; if (nx in 0 until cw && ny in 0 until ch && keep[ny * cw + nx]) { k = true; break } }; if (k) break }
            if (k) out[y * cw + x] = c[y * cw + x]
        }
        return GreyImage(cw, ch, out)
    }

    /**
     * A box as the recogniser takes it: contrast stretched, cropped to its ink, [BOX_H] rows high with
     * the writing 24 rows tall, left-aligned with a 2 pixel margin, at most 124 wide (squeezed if wider).
     * All zeros when the box is empty.
     */
    fun normalise(ink: GreyImage): FloatArray {
        val out = FloatArray(BOX_H * BOX_W)
        var minX = ink.width; var maxX = -1; var minY = ink.height; var maxY = -1
        val strong = ArrayList<Float>()
        for (y in 0 until ink.height) for (x in 0 until ink.width) {
            val v = ink[x, y]
            if (v > 0.25f) { minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y); strong += v }
        }
        if (maxX < 0) return out
        strong.sort()
        val top = max(strong[(strong.size * 0.9).toInt().coerceAtMost(strong.size - 1)], 0.3f)
        val cw = maxX - minX + 1; val ch = maxY - minY + 1
        val crop = GreyImage(cw, ch, FloatArray(cw * ch) { i -> (ink[minX + i % cw, minY + i / cw] / top).coerceIn(0f, 1f) })
        val nw = max(1, (cw * 24.0 / ch).roundToInt()).coerceAtMost(BOX_W - 4)
        val r = resize(crop, nw, 24)
        for (y in 0 until 24) for (x in 0 until nw) out[(y + 4) * BOX_W + 2 + x] = r.px[y * nw + x]
        return out
    }
}
