package com.dataespresso.squarechess

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The whole scan on real photos, run only where they are at hand: SCORESHEET_PHOTOS lists the
 * pages as binary greymap files (.pgm, separated by ':') and SCORESHEET_MOVES the game played (SAN, spaces between). The photos
 * are not part of the repository.
 */
class ScoresheetPhotoTest {
    @Test fun scanRealSheet() {
        val photos = System.getenv("SCORESHEET_PHOTOS")?.split(':')?.map(::File)
        assumeTrue(photos != null && photos.all { it.exists() })
        val played = System.getenv("SCORESHEET_MOVES")?.trim()?.split(Regex("\\s+")) ?: ScoresheetDecoderTest.PLAYED
        val reader = ScoresheetReader(File("src/dev/assets/${ScoresheetReader.ASSET}").readBytes())
        val t0 = System.nanoTime()
        val greys = photos!!.map { readPgm(it.readBytes()) }
        val scan = ScoresheetScan.read(greys, reader)
        val t1 = System.nanoTime()
        println("pages: ${scan.pages.map { "${it.rows} rows, level ${it.angle}, header ${it.header?.let { a -> "${a.x},${a.y} ${a.width}x${a.height}" }}" }}; boxes ${scan.boxes.size}; ${(t1 - t0) / 1_000_000} ms")
        println("crossed out: ${scan.boxes.withIndex().filter { it.value.box.struck }.map { it.index }}")
        val decoded = ScoresheetDecoder().decode(scan.readings)
        println("decoded in ${(System.nanoTime() - t1) / 1_000_000} ms")
        val texts = scan.readings.map { it.text }
        val written = ScoresheetDecoderTest.SHEET.map { foldScoresheetText(it) }
        if (System.getenv("SCORESHEET_MOVES") == null)
            println("boxes read exactly: ${texts.zip(written).count { (a, b) -> a == b }} of ${written.size}")
        val got = decoded.moves.map { it.san }
        println("moves right: ${got.zip(played).count { (a, b) -> a == b }} of ${played.size} (decoded ${got.size}); flagged ${decoded.moves.count { it.doubtful }}")
        for (m in decoded.moves) {
            val ok = m.san == played.getOrNull(m.ply)
            if (!ok || m.doubtful) println("${if (ok) "  " else "XX"} ply ${m.ply} box ${m.cell} '${m.cell?.let { texts[it] }}' -> ${m.san} (played ${played.getOrNull(m.ply)}) ${m.kind} ${"%.2f".format(m.confidence)} options ${m.options.take(3).map { it.san + " " + "%.2f".format(it.probability) }}")
        }
        println("skipped boxes ${decoded.skippedCells}")
        System.out.flush()
    }
}

/** A binary greymap (P5, 8 bit). */
fun readPgm(bytes: ByteArray): GreyImage {
    var pos = 0
    fun token(): String {
        while (bytes[pos].toInt().toChar().isWhitespace() || bytes[pos] == '#'.code.toByte()) {
            if (bytes[pos] == '#'.code.toByte()) while (bytes[pos] != '\n'.code.toByte()) pos++
            pos++
        }
        val start = pos
        while (!bytes[pos].toInt().toChar().isWhitespace()) pos++
        return String(bytes, start, pos - start)
    }
    require(token() == "P5")
    val w = token().toInt(); val h = token().toInt(); token()
    pos++
    return GreyImage(w, h, FloatArray(w * h) { (bytes[pos + it].toInt() and 255).toFloat() })
}
