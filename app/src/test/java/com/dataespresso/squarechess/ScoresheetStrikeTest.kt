package com.dataespresso.squarechess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Crossed-out moves: synthetic boxes drawn in block capitals, as juniors write them. */
class ScoresheetStrikeTest {
    companion object {
        /** Strokes of block capitals in a box 0.6 wide and 1 high (y down). */
        val LETTERS: Map<Char, List<DoubleArray>> = mapOf(
            'N' to listOf(d(0.0, 1.0, 0.0, 0.0), d(0.0, 0.0, 0.6, 1.0), d(0.6, 1.0, 0.6, 0.0)),
            'F' to listOf(d(0.0, 0.0, 0.0, 1.0), d(0.0, 0.0, 0.6, 0.0), d(0.0, 0.5, 0.45, 0.5)),
            'E' to listOf(d(0.0, 0.0, 0.0, 1.0), d(0.0, 0.0, 0.6, 0.0), d(0.0, 0.5, 0.45, 0.5), d(0.0, 1.0, 0.6, 1.0)),
            'H' to listOf(d(0.0, 0.0, 0.0, 1.0), d(0.6, 0.0, 0.6, 1.0), d(0.0, 0.5, 0.6, 0.5)),
            'K' to listOf(d(0.0, 0.0, 0.0, 1.0), d(0.0, 0.55, 0.55, 0.0), d(0.15, 0.45, 0.6, 1.0)),
            'R' to listOf(d(0.0, 0.0, 0.0, 1.0), d(0.0, 0.0, 0.55, 0.0), d(0.55, 0.0, 0.55, 0.5), d(0.55, 0.5, 0.0, 0.5), d(0.1, 0.5, 0.6, 1.0)),
            'X' to listOf(d(0.0, 0.0, 0.6, 1.0), d(0.6, 0.0, 0.0, 1.0)),
            'Q' to listOf(d(0.0, 0.0, 0.6, 0.0), d(0.6, 0.0, 0.6, 1.0), d(0.6, 1.0, 0.0, 1.0), d(0.0, 1.0, 0.0, 0.0), d(0.35, 0.7, 0.7, 1.1)),
            'O' to listOf(d(0.0, 0.0, 0.6, 0.0), d(0.6, 0.0, 0.6, 1.0), d(0.6, 1.0, 0.0, 1.0), d(0.0, 1.0, 0.0, 0.0)),
            '1' to listOf(d(0.3, 0.0, 0.3, 1.0)),
            '2' to listOf(d(0.0, 0.0, 0.6, 0.0), d(0.6, 0.0, 0.6, 0.5), d(0.6, 0.5, 0.0, 1.0), d(0.0, 1.0, 0.6, 1.0)),
            '3' to listOf(d(0.0, 0.0, 0.6, 0.0), d(0.6, 0.0, 0.6, 1.0), d(0.15, 0.5, 0.6, 0.5), d(0.0, 1.0, 0.6, 1.0)),
            '4' to listOf(d(0.45, 0.0, 0.45, 1.0), d(0.45, 0.0, 0.0, 0.65), d(0.0, 0.65, 0.6, 0.65)),
            '5' to listOf(d(0.6, 0.0, 0.0, 0.0), d(0.0, 0.0, 0.0, 0.5), d(0.0, 0.5, 0.6, 0.5), d(0.6, 0.5, 0.6, 1.0), d(0.6, 1.0, 0.0, 1.0)),
            '6' to listOf(d(0.6, 0.0, 0.0, 0.0), d(0.0, 0.0, 0.0, 1.0), d(0.0, 1.0, 0.6, 1.0), d(0.6, 1.0, 0.6, 0.5), d(0.6, 0.5, 0.0, 0.5)),
            '-' to listOf(d(0.1, 0.5, 0.5, 0.5)),
            '=' to listOf(d(0.05, 0.4, 0.55, 0.4), d(0.05, 0.65, 0.55, 0.65)),
            '+' to listOf(d(0.0, 0.5, 0.6, 0.5), d(0.3, 0.2, 0.3, 0.8)),
            '#' to listOf(d(0.0, 0.4, 0.6, 0.4), d(0.0, 0.7, 0.6, 0.7), d(0.2, 0.2, 0.15, 0.9), d(0.45, 0.2, 0.4, 0.9)),
        )
        private fun d(vararg v: Double) = v

        /** Draws a thick line (ink 1) on [px], [w] wide. */
        fun line(px: FloatArray, w: Int, x0: Double, y0: Double, x1: Double, y1: Double, thick: Double) {
            val h = px.size / w
            val r = thick / 2
            for (y in max(0, (min(y0, y1) - r).toInt())..min(h - 1, (max(y0, y1) + r).toInt() + 1))
                for (x in max(0, (min(x0, x1) - r).toInt())..min(w - 1, (max(x0, x1) + r).toInt() + 1)) {
                    val dx = x1 - x0; val dy = y1 - y0
                    val t = (((x - x0) * dx + (y - y0) * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
                    if (hypot(x - (x0 + t * dx), y - (y0 + t * dy)) <= r) px[y * w + x] = 1f
                }
        }

        /** Writes [text] with letters [size] high, the top left at ([x], [y]); returns the x after it. */
        fun write(px: FloatArray, w: Int, text: String, x: Double, y: Double, size: Double, thick: Double = 4.0, advance: Double = 0.85): Double {
            var cx = x
            for (c in text) {
                for (s in LETTERS.getValue(c)) line(px, w, cx + s[0] * size, y + s[1] * size, cx + s[2] * size, y + s[3] * size, thick)
                cx += advance * size
            }
            return cx
        }

        /** A box as the grid finder cuts it: 1.45 rows high, the ruled lines at 0.2 and 1.2 rows. */
        const val SP = 64.0
        const val BW = 200
        val BH = (1.45 * SP).toInt()
        val LINES = listOf(0.2 * SP, 1.2 * SP)
        /** Where a move is written: letters half a row high, standing on the lower line. */
        val TOP = 1.2 * SP - 0.62 * SP
        const val SIZE = 0.5 * SP
    }

    private fun box(draw: (FloatArray) -> Unit) = GreyImage(BW, BH, FloatArray(BW * BH).also(draw))
    private fun inkRight(img: GreyImage, from: Int) = (0 until img.height).sumOf { y -> (from until img.width).sumOf { x -> img[x, y].toDouble() } }
    private fun inkAbove(img: GreyImage, y0: Int) = (0 until y0).sumOf { y -> (0 until img.width).sumOf { x -> img[x, y].toDouble() } }

    @Test fun aStruckMoveAloneLeavesAnEmptyBox() {
        val img = box { px ->
            val end = write(px, BW, "NF3", 10.0, TOP, SIZE)
            line(px, BW, 4.0, TOP + 0.5 * SIZE, end + 4, TOP + 0.45 * SIZE, 4.0)
        }
        val s = ScoresheetImage.strikeOut(img, SP, LINES)
        assertTrue(s.struck)
        assertEquals(0f, s.ink.px.sum(), 1e-6f)
    }

    @Test fun theMoveWrittenBesideAStruckOneIsKept() {
        var split = 0
        val alone = box { px -> write(px, BW, "NE4", 110.0, TOP, SIZE) }
        val img = box { px ->
            val end = write(px, BW, "NF3", 6.0, TOP, SIZE)
            line(px, BW, 2.0, TOP + 0.55 * SIZE, end, TOP + 0.5 * SIZE, 4.0)
            split = end.toInt() + 4
            write(px, BW, "NE4", 110.0, TOP, SIZE)
        }
        val s = ScoresheetImage.strikeOut(img, SP, LINES)
        assertTrue(s.struck)
        // Nothing is left of the struck move; the new one is whole.
        assertEquals(0.0, s.ink.px.sum() - inkRight(s.ink, split), 1e-6)
        assertEquals(alone.px.sum().toDouble(), inkRight(s.ink, split), 1.0)
    }

    @Test fun theMoveWrittenAboveAStruckOneIsKept() {
        val above = 0.62 * SP
        val img = box { px ->
            // A smaller replacement above the struck move, between the lines.
            write(px, BW, "KE6", 40.0, 0.24 * SP, 0.28 * SP, 3.0)
            val end = write(px, BW, "QKE6", 10.0, above, 0.5 * SP)
            line(px, BW, 4.0, above + 0.22 * SP, end + 6, above + 0.28 * SP, 4.0)
        }
        val s = ScoresheetImage.strikeOut(img, SP, LINES)
        assertTrue(s.struck)
        val kept = s.ink.px.sum().toDouble()
        assertTrue("kept $kept", kept > 0)
        assertEquals("kept $kept, above ${inkAbove(s.ink, (above - 2).toInt())}, rows ${(0 until BH).filter { y -> (0 until BW).any { s.ink[it, y] > 0f } }}", kept, inkAbove(s.ink, (above - 2).toInt()), 1e-6)
    }

    @Test fun aScribbledMoveIsTakenAway() {
        val img = box { px ->
            write(px, BW, "RE1", 8.0, TOP, SIZE)
            // Back and forth over it, close together.
            var x = 4.0
            while (x < 80) { line(px, BW, x, TOP - 2, x + 8, TOP + SIZE + 2, 4.0); line(px, BW, x + 8, TOP + SIZE + 2, x + 6, TOP - 2, 4.0); x += 5 }
            write(px, BW, "RE4", 110.0, TOP, SIZE)
        }
        val s = ScoresheetImage.strikeOut(img, SP, LINES)
        assertTrue(s.struck)
        assertEquals(0.0, s.ink.px.sum() - inkRight(s.ink, 100), 1e-6)
    }

    @Test fun movesThatAreNotStruckStayAsTheyAre() {
        // Crossbars, dashes, equals signs, checks and an underline are part of the move.
        for (text in listOf("O-O-O", "HE4", "F1=Q", "RXH5#", "QE1+", "KH6", "NXE4", "RE1", "BE6")) {
            val img = box { px ->
                val end = write(px, BW, text.replace('B', 'R'), 6.0, TOP, SIZE)
                if (text == "RE1") line(px, BW, 4.0, TOP + SIZE + 4, end + 10, TOP + SIZE + 3, 4.0)
            }
            val s = ScoresheetImage.strikeOut(img, SP, LINES)
            assertFalse(text, s.struck)
            assertTrue(text, s.ink.px.contentEquals(img.px))
        }
    }

    @Test fun touchingLettersInThickInkAreNotAScribble() {
        // (Three letters whose middle bars all touch make one long level stroke, and do read as struck.)
        for (text in listOf("QE3", "NE5", "KX4")) {
            val img = box { px -> write(px, BW, text, 6.0, TOP, SIZE, thick = 6.0, advance = 0.62) }
            assertFalse(text, ScoresheetImage.strikeOut(img, SP, LINES).struck)
        }
    }

    @Test fun aRuledLineCrossedByTheWritingIsNotAStrike() {
        val img = box { px ->
            // Tall letters reaching through the line above, which is left in the box.
            write(px, BW, "KF7".replace('7', '1'), 8.0, 0.05 * SP, 1.1 * SP)
            line(px, BW, 0.0, LINES[0], BW.toDouble(), LINES[0], 3.0)
        }
        assertFalse(ScoresheetImage.strikeOut(img, SP, LINES).struck)
    }

    /** On a drawn sheet: a crossed-out box is marked, its ink is what was written instead, and a box with only struck writing is empty. */
    @Test fun theGridFinderTakesStruckWritingAway() {
        val w = 1000; val h = 1300
        val px = FloatArray(w * h) { 230f }
        fun dot(x: Int, y: Int) { for (dy in 0..2) for (dx in 0..2) px[(y + dy) * w + x + dx] = 60f }
        val rows = 12
        val ink = FloatArray(w * h)
        val sp = 80.0
        for (col in 0..1) {
            val x0 = 80 + col * 450; val x1 = x0 + 380; val div = x0 + 190
            for (r in 0 until rows) {
                val y = 200 + r * 80
                var x = x0; while (x < x1) { dot(x, y); x += 5 }
                if (col == 0) {
                    val top = y - 0.62 * sp; val size = 0.5 * sp
                    when (r) {
                        2 -> { val end = write(ink, w, "NF3", x0 + 8.0, top, size, 5.0); line(ink, w, x0 + 4.0, top + 0.5 * size, end + 2, top + 0.45 * size, 5.0) }
                        3 -> { val end = write(ink, w, "NF3", x0 + 8.0, top, size * 0.8, 5.0); line(ink, w, x0 + 4.0, top + 0.45 * size, end, top + 0.4 * size, 5.0); write(ink, w, "NE4", end + 14, top, size * 0.8, 5.0) }
                        else -> write(ink, w, "NE4", x0 + 8.0, top, size, 5.0)
                    }
                }
            }
            var y = 150; while (y < 200 + rows * 80) { for (yy in y until y + 10) for (xx in div until div + 2) px[yy * w + xx] = 60f; y += 16 }
        }
        for (i in px.indices) if (ink[i] > 0f) px[i] = 40f
        val page = ScoresheetImage.findBoxes(GreyImage(w, h, px))
        val white = page.boxes.filter { it.column == 0 && !it.black }
        assertEquals(rows, white.size)
        assertEquals(listOf(2, 3), white.filter { it.struck }.map { it.row })
        assertEquals(0f, white[2].amount, 1e-6f)
        // What is left in row 3 is about as much ink as one move (NE4, smaller).
        val normal = white[0].amount
        assertTrue("${white[3].amount} vs $normal", white[3].amount in 0.4f * normal..0.9f * normal)
    }
}
