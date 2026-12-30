package com.dataespresso.squarechess

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Accuracy on real photos, run only where the recogniser's output for them is at hand
 * (SCORESHEET_LOGPROBS: a file with one block of log-probabilities per box, in game order).
 * The photos themselves are not part of the repository.
 */
class ScoresheetSampleTest {
    @Test fun decodesRealSheet() {
        val path = System.getenv("SCORESHEET_LOGPROBS")
        assumeTrue(path != null && File(path).exists())
        val lines = File(path!!).readLines()
        val (n, t, c) = lines[0].split(" ").map { it.toInt() }
        val cells = (0 until n).map { k ->
            CtcReading(Array(t) { row -> lines[1 + k * t + row].split(" ").map { it.toFloat() }.toFloatArray().also { check(it.size == c) } })
        }
        val played = ScoresheetDecoderTest.PLAYED
        val raw = cells.take(played.size).map { it.text }
        val written = ScoresheetDecoderTest.SHEET.map { foldScoresheetText(it) }
        println("read exactly: ${raw.zip(written).count { (a, b) -> a == b }} of ${written.size} boxes")
        val start = System.nanoTime()
        val decoded = ScoresheetDecoder().decode(cells)
        println("decoded in ${(System.nanoTime() - start) / 1_000_000} ms")
        val got = decoded.moves.map { it.san }
        val right = got.zip(played).count { (a, b) -> a == b }
        println("right after decoding: $right of ${played.size} (decoded ${got.size} moves)")
        println("skipped boxes: ${decoded.skippedCells}")
        System.out.flush()
        for (m in decoded.moves) {
            val truth = played.getOrNull(m.ply)
            val mark = if (m.san == truth) "  " else "XX"
            println("$mark ply ${m.ply} box ${m.cell} read '${m.cell?.let { cells[it].text }}' -> ${m.san} (${truth}) ${m.kind} ${"%.2f".format(m.confidence)}${if (m.doubtful) " FLAG" else ""}")
        }
    }
}
