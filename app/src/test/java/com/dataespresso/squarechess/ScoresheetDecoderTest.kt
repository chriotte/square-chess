package com.dataespresso.squarechess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln

class ScoresheetDecoderTest {
    private val sheet = SHEET
    private val played = PLAYED

    companion object {
        /**
         * A junior club game as its scoresheet shows it (two pages, all capitals), typed box by box.
         * It has the usual slips: 12...E5 for d5, 15...BE2 for Bf2, 39.KD1 for Kd2, 43.QKE6 for Ke6
         * (a crossed-out letter), 24...RXD1 without its check, captures without the pawn's file.
         */
        val SHEET = """
            E4 E5 QH5 NC6 BC4 G6 QF3 NF6 QD1 BC5 NF3 NXE4 NH4 QXH4 QE2 QXF2 QXF2 NXF2 0-0 NH3
            KH1 NF4 G3 E5 XF4 XC4 NC3 BH3 RE1 BE2 RE4 0-0-0 NB5 BE6 XE5 BD5 NC3 BXE4 NXE4 C3
            NXF2 XD2 BXD2 RXD2 ND1 RD8 H4 RXD1 RXD1 RXD1+ KH2 NXE5 A4 A5 B3 NG4+ KG3 NE3 C3 RB1
            B4 XB4 XB4 RXB4 KF3 NC4 KE4 F5+ KD5 F4 KC5 RB1 KXC4 F3 KC3 F2 KD1 F1=Q KC3 QC1+
            KD4 RB2 KD5 RD2+ QKE6 QE1+ KF7 RF2+ KG7 QE7+ KH6 RF5 H5 RXH5#
        """.trim().split(Regex("\\s+"))

        /** The game that was played. */
        val PLAYED = """
            e4 e5 Qh5 Nc6 Bc4 g6 Qf3 Nf6 Qd1 Bc5 Nf3 Nxe4 Nh4 Qxh4 Qe2 Qxf2+ Qxf2 Nxf2 O-O Nh3+
            Kh1 Nf4 g3 d5 gxf4 dxc4 Nc3 Bh3 Re1 Bf2 Re4 O-O-O Nb5 Be6 fxe5 Bd5 Nc3 Bxe4+ Nxe4 c3
            Nxf2 cxd2 Bxd2 Rxd2 Nd1 Rhd8 h4 Rxd1+ Rxd1 Rxd1+ Kh2 Nxe5 a4 a5 b3 Ng4+ Kg3 Ne3 c3 Rb1
            b4 axb4 cxb4 Rxb4 Kf3 Nc4 Ke4 f5+ Kd5 f4 Kc5 Rb1 Kxc4 f3 Kc3 f2 Kd2 f1=Q Kc3 Qc1+
            Kd4 Rb2 Kd5 Rd2+ Ke6 Qe1+ Kf7 Rf2+ Kg7 Qe7+ Kh6 Rf5 h5 Rxh5#
        """.trim().split(Regex("\\s+"))
    }

    private fun cells(texts: List<String>) = texts.map { TextReading(it) }

    private fun assertPlayed(decoded: DecodedGame) {
        val got = decoded.moves.map { it.san }
        // 39.KD1 is Kd2 or Kd4 (both lead to 40.Kc3): the sheet cannot tell. Either is right if flagged.
        if (got.getOrNull(76) == "Kd4" && decoded.moves[76].doubtful) return assertPlayed(decoded.copy(moves = decoded.moves.toMutableList().also { it[76] = it[76].copy(san = "Kd2") }))
        val diff = (0 until maxOf(got.size, played.size)).filter { got.getOrNull(it) != played.getOrNull(it) }
            .joinToString { "ply $it: ${got.getOrNull(it)} for ${played.getOrNull(it)}" }
        assertEquals(diff, played, got)
    }

    @Test fun playedGameIsLegalAndEndsInMate() {
        val game = parsePgnLibrary(played.joinToString(" ")).games.single()
        assertEquals(94, game.moves.split(" ").size)
        assertEquals("0-1", ChessPosition(START_FEN, game.moves.split(" ")).automaticResult())
    }

    @Test fun sanMatchesPlayedGame() {
        val board = com.github.bhlangonijr.chesslib.Board()
        for (san in played) {
            val move = board.legalMoves().firstOrNull { sanFor(board, it) == san }
                ?: error("$san not among ${board.legalMoves().map { sanFor(board, it) }}")
            board.doMove(move)
        }
        assertTrue(board.isMated)
    }

    @Test fun theSheetAsWrittenDecodesToTheGamePlayed() {
        val decoded = ScoresheetDecoder().decode(cells(sheet))
        assertPlayed(decoded)
        assertEquals("0-1", decoded.result())
        // The slips are flagged for a look; clean boxes are not.
        val doubtful = decoded.moves.filter { it.doubtful }.map { it.ply }
        assertTrue("12...d5 should be flagged: $doubtful", 23 in doubtful)
        assertTrue("15...Bf2 should be flagged: $doubtful", 29 in doubtful)
        assertTrue("too many flagged: $doubtful", doubtful.size <= 10)
    }

    /** The confusions seen on real sheets: K/R, H/4, 1/l/I, 6/b, C/G, D/0, Z/2, 5/S. */
    @Test fun misreadLettersAreCorrected() {
        val swaps = mapOf('K' to 'R', 'H' to '4', '1' to 'l', '6' to 'b', 'C' to 'G', 'D' to '0', '2' to 'Z', '5' to 'S')
        val corrupted = sheet.mapIndexed { i, t ->
            // Corrupt every third box, one letter each.
            if (i % 3 != 1) t else {
                val at = t.indexOfFirst { it in swaps }
                if (at < 0) t else t.substring(0, at) + swaps.getValue(t[at]) + t.substring(at + 1)
            }
        }
        assertTrue(corrupted.count { it !in sheet } > 15)
        assertPlayed(ScoresheetDecoder().decode(cells(corrupted)))
    }

    @Test fun missingCapturesAndChecksAreFine() {
        val bare = sheet.map { it.replace("X", "").replace("+", "").replace("#", "") }
        // Without "x" a pawn capture loses its square's meaning ("XF4" -> "F4"), and a few moves become
        // ambiguous; nearly all the game must still come out right.
        val decoded = ScoresheetDecoder().decode(cells(bare)).moves.map { it.san }
        val right = decoded.zip(played).count { (a, b) -> a == b }
        assertTrue("$right of ${played.size}: $decoded", right >= played.size - 5)
    }

    @Test fun aMoveLeftOffTheSheetIsAdded() {
        // The player forgot to write 20...c3; every later box shifts by one.
        val missing = sheet.toMutableList().apply { removeAt(39) }
        val decoded = ScoresheetDecoder().decode(cells(missing))
        assertPlayed(decoded)
        val added = decoded.moves.single { it.kind == DecodedKind.ADDED }
        assertEquals(39, added.ply)
    }

    @Test fun aScribbledBoxIsSkipped() {
        val extra = sheet.toMutableList().apply { add(10, "ZZQQ7") }
        val decoded = ScoresheetDecoder().decode(cells(extra))
        assertPlayed(decoded)
        assertEquals(listOf(10), decoded.skippedCells)
    }

    @Test fun aWrongMoveBecomesTheBestLegalGuessAndIsFlagged() {
        // 11.Kh1 written as "KG2", which is not legal (the king is in check, g2 holds a pawn).
        val wrong = sheet.toMutableList().apply { this[20] = "KG2" }
        val decoded = ScoresheetDecoder().decode(cells(wrong))
        assertPlayed(decoded)
        assertEquals(DecodedKind.GUESSED, decoded.moves[20].kind)
    }

    @Test fun aBoxFixedByThePersonIsKept() {
        // Force 12...e6 (not what was played): the rest still decodes, around it.
        val decoded = ScoresheetDecoder().decode(cells(sheet.take(30)), edits = SheetEdits(boxes = mapOf(23 to "d7d6")))
        assertEquals("d6", decoded.moves[23].san)
        assertEquals(DecodedKind.CHOSEN, decoded.moves[23].kind)
    }

    @Test fun emptyBoxesAtTheEndAreIgnored() {
        val decoded = ScoresheetDecoder().decode(cells(sheet.take(6)) + List(4) { TextReading(emptyList()) })
        assertEquals(played.take(6), decoded.moves.map { it.san })
    }

    @Test fun writtenFormsCoverCommonHabits() {
        val forms = writtenForms("exd5", "e4", "d5").map { it.first }
        assertTrue("XD5" in forms); assertTrue("EXD5" in forms); assertTrue("E4XD5" in forms)
        val castle = writtenForms("O-O+", "e1", "g1").map { it.first }
        assertTrue("O-O+" in castle); assertTrue("O-O" in castle); assertTrue("OO" in castle)
        val promotion = writtenForms("f1=Q", "f2", "f1").map { it.first }
        assertTrue("F1=Q" in promotion); assertTrue("F1Q" in promotion)
        val knight = writtenForms("Nbd2", "b1", "d2").map { it.first }
        assertTrue("NBD2" in knight); assertTrue("ND2" in knight)
    }

    @Test fun foldingMapsLookalikes() {
        assertEquals("O-O-O", foldScoresheetText("0-0-0"))
        assertEquals("NF6", foldScoresheetText("nfb"))
        assertEquals("R1", foldScoresheetText("Rl"))
        assertEquals("Q5", foldScoresheetText("qS"))
    }

    @Test fun ctcReadingScoresAStringAboveItsConfusions() {
        // Frames that clearly spell "NF3" (blank between letters).
        val classes = SCORESHEET_ALPHABET.length + 1
        fun frame(c: Char?) = FloatArray(classes) { k ->
            val target = if (c == null) 0 else SCORESHEET_ALPHABET.indexOf(c) + 1
            ln(if (k == target) 0.97f else 0.03f / (classes - 1))
        }
        val frames = arrayOf(frame(null), frame('N'), frame(null), frame('F'), frame(null), frame('3'), frame(null), frame(null))
        val r = CtcReading(frames)
        assertEquals("NF3", r.text)
        assertTrue(r.fit("NF3") > -0.5)
        assertTrue(r.fit("NF3") > r.fit("NE3"))
        assertTrue(r.fit("NE3") > r.fit("NA3"))   // E is confusable with F, A is not
        assertTrue(r.fit("NF3") > r.fit("NF3+"))
    }
}
