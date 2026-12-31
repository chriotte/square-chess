package com.dataespresso.squarechess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Corrections on the check screen: each one keeps the moves before it and decodes the rest again. */
class ScoresheetCheckTest {
    private val sheet = ScoresheetDecoderTest.SHEET
    private val played = ScoresheetDecoderTest.PLAYED
    private fun cells(texts: List<String>) = texts.map { TextReading(it) }
    private fun sans(s: CheckState) = s.game.moves.map { it.san }
    /** A decoder that cannot repair the sheet by itself (no box passed over, no move added). */
    private val strict = ScoresheetDecoder(maxRepairs = 0)

    @Test fun puttingInAMissingMoveRepairsTheMovesAfterIt() {
        // 20...c3 is not on the sheet, and the decoder may not add it: every later box is a move off.
        val check = ScoresheetCheck(cells(sheet.toMutableList().apply { removeAt(39) }), strict)
        val start = check.start()
        assertNotEquals(played, sans(start))
        assertEquals(played.take(39), sans(start).take(39))
        val fixed = check.insert(start, 39, "c3")
        assertEquals(played, sans(fixed))
        val put = fixed.game.moves[39]
        assertEquals(DecodedKind.CHOSEN, put.kind); assertEquals(null, put.cell); assertEquals(39, put.at)
        // The moves before it are the same, untouched.
        assertTrue(start.game.moves.take(39).zip(fixed.game.moves.take(39)).all { (a, b) -> a === b })
        // The moves after it that changed are marked as changed by the decoder, not by the person.
        assertTrue(fixed.updated.isNotEmpty())
        assertTrue(fixed.game.moves.drop(40).none { it.byHand })
        // The first state is still there to go back to.
        assertNotEquals(played, sans(start))
    }

    @Test fun takingOutAnExtraMoveRepairsTheMovesAfterIt() {
        // A move written twice (box 10 repeats box 9's Qxf2... as written "QXF2"), and the decoder may not pass over it.
        val extra = sheet.toMutableList().apply { add(17, "QXF2") }
        val check = ScoresheetCheck(cells(extra), strict)
        val start = check.start()
        assertNotEquals(played, sans(start))
        val ply = start.game.moves.indexOfFirst { it.cell == 17 }
        val fixed = check.delete(start, ply)
        assertEquals(played, sans(fixed))
        assertTrue(17 in fixed.game.skippedCells)
        assertEquals(NO_MOVE, fixed.edits.boxes[17])
    }

    @Test fun changingAMoveKeepsItAndDecodesTheRest() {
        val check = ScoresheetCheck(cells(sheet.take(32)))
        val start = check.start()
        assertEquals(played.take(29), sans(start).take(29))
        // 12...d6 instead of d5 (not what was played): the rest still decodes around it.
        val fixed = check.change(start, 23, "d6")
        assertEquals("d6", fixed.game.moves[23].san)
        assertEquals(DecodedKind.CHOSEN, fixed.game.moves[23].kind)
        assertEquals(played.take(23), sans(fixed).take(23))
        assertEquals(32, fixed.game.moves.size)
        assertEquals(mapOf(23 to "d6"), fixed.edits.boxes)
    }

    @Test fun aLaterCorrectionStaysWhenAnEarlierOneIsMade() {
        val check = ScoresheetCheck(cells(sheet))
        val start = check.start()
        // 39.KD1: the person says Kd4.
        val first = check.change(start, 76, "Kd4")
        assertEquals("Kd4", first.game.moves[76].san)
        // Then an earlier move is confirmed: Kd4 is still there, set by the person.
        val second = check.change(first, 40, played[40])
        assertEquals("Kd4", second.game.moves[76].san)
        assertTrue(second.game.moves[76].byHand)
        assertTrue(second.game.moves[40].byHand)
        assertTrue(second.unfit.isEmpty())
    }

    @Test fun aCorrectionThatNoLongerFitsIsDroppedAndReported() {
        val check = ScoresheetCheck(cells(sheet.take(10)))
        val pinned = check.change(check.start(), 2, "Qh5")
        // 1.d4 instead: the queen cannot reach h5 past the pawn on e2.
        val later = check.change(pinned, 0, "d4")
        assertEquals(listOf(2), later.unfit)
        assertFalse(2 in later.edits.boxes)
        assertFalse(later.game.moves[2].byHand)
        assertTrue(check.legalMoves(later) != null)
    }

    @Test fun aMoveCanBePutInAfterTheLastOne() {
        // The sheet stops before the mate: the last move was not written.
        val check = ScoresheetCheck(cells(sheet.dropLast(1)))
        val start = check.start()
        assertEquals(93, start.game.moves.size)
        val fixed = check.insert(start, 93, "Rxh5#")
        // 39.KD1 is Kd2 or Kd4: the sheet cannot tell.
        assertEquals(played.take(76) + played.drop(77), sans(fixed).take(76) + sans(fixed).drop(77))
        assertEquals("0-1", fixed.game.result())
    }

    @Test fun aBoxReadAsNoMoveCanBeReadAsAMove() {
        val check = ScoresheetCheck(cells(sheet.take(12)))
        val skipped = check.delete(check.start(), 5)
        assertTrue(5 in skipped.game.skippedCells)
        assertEquals(5, check.plyAtBox(skipped, 5))
        // The box's own move is the best fit there again.
        assertEquals("g6", check.optionsForBox(skipped, 5).first().san)
        val back = check.readBox(skipped, 5, "g6")
        assertEquals(played.take(12), sans(back))
        assertTrue(back.game.moves[5].byHand)
    }

    @Test fun anAddedMoveCanBeTakenOut() {
        val missing = sheet.toMutableList().apply { removeAt(39) }
        val check = ScoresheetCheck(cells(missing))
        val start = check.start()
        val added = start.game.moves.single { it.kind == DecodedKind.ADDED }
        val without = check.delete(start, added.ply)
        assertTrue(without.game.moves.none { it.kind == DecodedKind.ADDED && it.at == added.at })
        assertTrue(added.at in without.edits.noAdd)
    }

    @Test fun typedMovesAreReadLeniently() {
        val start = START_FEN
        fun found(text: String, fen: String = start) = (readTypedMove(text, fen) as? TypedMove.Found)?.san
        assertEquals("Nf3", found("Nf3")); assertEquals("Nf3", found("nf3")); assertEquals("Nf3", found("NF3"))
        assertEquals("Nf3", found("1. Nf3")); assertEquals("e4", found("E4")); assertEquals("e4", found("e2e4")); assertEquals("e4", found("e2-e4"))
        assertTrue(readTypedMove("Ke2", start) is TypedMove.NotLegal)
        assertTrue(readTypedMove("hello", start) is TypedMove.Unreadable)
        assertTrue(readTypedMove("", start) is TypedMove.Unreadable)
        // After 1.e4 d5 2.c4 e5: "xd5" is a pawn capture without its file (cxd5 or exd5).
        val fen = ChessPosition(START_FEN, listOf("e2e4", "d7d5", "c2c4", "e7e5")).board.fen
        val several = readTypedMove("xd5", fen) as TypedMove.Several
        assertEquals(listOf("cxd5", "exd5"), several.options.map { it.san })
        assertEquals("exd5", found("exd5", fen)); assertEquals("exd5", found("ed5", fen)); assertEquals("exd5", found("EXD5", fen))
        // A missing x, a missing +, castling with zeros.
        val game = ChessPosition(START_FEN, listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "f3g5", "d7d5")).board.fen
        assertEquals("Nxf7", found("Nf7", game)); assertEquals("Bxd5", found("Bxd5", game))
        assertEquals("Bxd5", found("BD5", game)); assertEquals("O-O", found("0-0", game)); assertEquals("exd5", found("xd5", game))
        // Two knights can reach d2: say which.
        val knights = ChessPosition(START_FEN, listOf("d2d4", "d7d5", "g1f3", "g8f6", "b1c3", "b8c6", "c3b1", "c6b8")).board.fen
        assertEquals(listOf("Nbd2", "Nfd2"), (readTypedMove("Nd2", knights) as TypedMove.Several).options.map { it.san })
        assertEquals("Nbd2", found("Nbd2", knights))
        // Case tells a pawn from a bishop; in capitals both fit.
        val pawnOrBishop = ChessPosition(START_FEN, listOf("b2b3", "b8c6", "e2e3", "c6e5", "a2a3", "e5c4")).board.fen
        assertEquals("bxc4", found("bc4", pawnOrBishop)); assertEquals("Bxc4", found("Bc4", pawnOrBishop))
        assertEquals(listOf("Bxc4", "bxc4"), (readTypedMove("BC4", pawnOrBishop) as TypedMove.Several).options.map { it.san })
    }
}
