package com.dataespresso.squarechess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class ScoresheetReaderTest {
    private val reader = ScoresheetReader(File("src/main/assets/${ScoresheetReader.ASSET}").readBytes())

    /** The Kotlin network gives what the training code's own (quantised) forward pass gave. */
    @Test fun matchesTheTrainingCode() {
        val (input, expected) = javaClass.classLoader!!.getResource("scoresheet_reader_reference.txt")!!.readText()
            .trim().lines().map { line -> line.split(" ").map { it.toFloat() }.toFloatArray() }
        val out = reader.read(input, whole = true)
        assertEquals(32, out.size)
        var worst = 0f
        for (t in out.indices) for (k in out[t].indices) worst = maxOf(worst, abs(out[t][k] - expected[t * out[t].size + k]))
        assertTrue("largest difference $worst", worst < 1e-2f)
        // The app computes only the written part and a margin (14 frames here).
        assertEquals(14, reader.read(input).size)
    }

    @Test fun emptyBoxReadsAsNothing() {
        val r = CtcReading(reader.read(FloatArray(ScoresheetImage.BOX_H * ScoresheetImage.BOX_W)))
        assertEquals("", r.text)
        assertTrue(r.empty)
    }

    @Test fun normaliseCropsAndScales() {
        val ink = GreyImage(100, 60, FloatArray(6000) { i -> if (i % 100 in 20..39 && i / 100 in 10..49) 1f else 0f })
        val box = ScoresheetImage.normalise(ink)
        // 20 x 40 pixels of ink become 12 x 24, from column 2 and row 4.
        assertEquals(1f, box[(4 + 12) * ScoresheetImage.BOX_W + 2 + 6], 1e-4f)
        assertEquals(0f, box[(4 + 12) * ScoresheetImage.BOX_W + 2 + 13], 1e-4f)
        assertEquals(0f, box[2 * ScoresheetImage.BOX_W + 5], 1e-4f)
    }

    /** A drawn grid of dotted rows with a dashed divider: the boxes are found in order. */
    @Test fun findsTheBoxesOfADrawnSheet() {
        val w = 1000; val h = 1300
        val px = FloatArray(w * h) { 230f }
        fun dot(x: Int, y: Int) { for (dy in 0..2) for (dx in 0..2) px[(y + dy) * w + x + dx] = 60f }
        val rows = 12
        for (col in 0..1) {
            val x0 = 80 + col * 450; val x1 = x0 + 380; val div = x0 + 190
            for (r in 0 until rows) {
                val y = 200 + r * 80
                var x = x0; while (x < x1) { dot(x, y); x += 5 }
                // A stroke of "writing" in each White box of the first column.
                if (col == 0) for (yy in y - 50 until y - 10) for (xx in x0 + 30 until x0 + 34) px[yy * w + xx] = 40f
            }
            var y = 150; while (y < 200 + rows * 80) { for (yy in y until y + 10) for (xx in div until div + 2) px[yy * w + xx] = 60f; y += 16 }
        }
        val page = ScoresheetImage.findBoxes(GreyImage(w, h, px))
        assertEquals(2 * rows * 2, page.boxes.size)
        val firstColumn = page.boxes.filter { it.column == 0 }
        assertEquals(rows * 2, firstColumn.size)
        assertTrue(firstColumn.filter { !it.black }.all { it.amount > 20f })
        assertTrue(firstColumn.filter { it.black }.all { it.amount < 1f })
    }
}
