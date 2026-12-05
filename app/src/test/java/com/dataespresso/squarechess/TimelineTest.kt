package com.dataespresso.squarechess

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side
import org.junit.Assert.*
import org.junit.Test

class TimelineTest {
    private val blackFirst = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"

    @Test fun movesTakenBackStayUntilADifferentMove() {
        val undone = listOf("e7e5", "g1f3", "b8c6")
        // The same move as the next kept one keeps the rest.
        assertEquals(listOf("g1f3", "b8c6"), undoneAfterMove(undone, "e7e5"))
        // A different move starts a new line.
        assertEquals(emptyList<String>(), undoneAfterMove(undone, "c7c5"))
        assertEquals(emptyList<String>(), undoneAfterMove(emptyList(), "e2e4"))
    }

    @Test fun theTimelineIsPlayedThenTakenBack() {
        val g = SavedGame(id = "g", mode = GameMode.LOCAL_TWO_PLAYER.name, moves = "e2e4 e7e5", undone = "g1f3 b8c6")
        assertEquals(listOf("e2e4", "e7e5", "g1f3", "b8c6"), g.timeline())
        assertEquals(emptyList<String>(), movesOf(""))
        assertEquals(listOf("e2e4"), movesOf(" e2e4  "))
    }

    @Test fun againstTheComputerTheGameNeverStopsOnItsTurn() {
        // The player has White: after 1 or 3 moves it is the computer's turn, so its kept reply comes back too.
        assertEquals(2, timelineTarget(1, 6, computer = true, humanWhite = true, initialFen = START_FEN))
        assertEquals(4, timelineTarget(3, 6, computer = true, humanWhite = true, initialFen = START_FEN))
        assertEquals(2, timelineTarget(2, 6, computer = true, humanWhite = true, initialFen = START_FEN))
        assertEquals(0, timelineTarget(0, 6, computer = true, humanWhite = true, initialFen = START_FEN))
        // At the end of the line there is no kept reply: the computer plays.
        assertEquals(5, timelineTarget(5, 5, computer = true, humanWhite = true, initialFen = START_FEN))
        // Playing Black, the computer moves on even counts.
        assertEquals(1, timelineTarget(0, 6, computer = true, humanWhite = false, initialFen = START_FEN))
        // Two players: any move.
        assertEquals(3, timelineTarget(3, 6, computer = false, humanWhite = true, initialFen = START_FEN))
        // Out of range is clamped.
        assertEquals(6, timelineTarget(9, 6, computer = false, humanWhite = true, initialFen = START_FEN))
        assertEquals(0, timelineTarget(-2, 6, computer = false, humanWhite = true, initialFen = START_FEN))
        // A position with Black to move first.
        assertTrue(whiteToMoveAfter(blackFirst, 1))
        assertEquals(Side.BLACK, sideAfter(blackFirst, 0))
    }

    @Test fun undoTakesBackTheReplyToo() {
        assertEquals(2, undoCount(played = 4, computer = true, humanToMove = true))
        assertEquals(1, undoCount(played = 1, computer = true, humanToMove = true))
        assertEquals(1, undoCount(played = 5, computer = true, humanToMove = false))
        assertEquals(1, undoCount(played = 4, computer = false, humanToMove = true))
        assertEquals(0, undoCount(played = 0, computer = false, humanToMove = true))
    }

    @Test fun movesCopyAsTheyAreWritten() {
        assertEquals("1. e4 e5 2. Nf3", movesAsText(listOf("e4", "e5", "Nf3"), 1, true))
        assertEquals("1… e5 2. Nf3 Nc6", movesAsText(listOf("e5", "Nf3", "Nc6"), 1, false))
        assertEquals("", movesAsText(emptyList(), 1, true))
        assertEquals(listOf(Triple(1, null, 0), Triple(2, 1, 2)), moveRows(3, 1, false))
        assertEquals(listOf(Triple(7, 0, 1)), moveRows(2, 7, true))
    }

    @Test fun piecesAreListedKingFirstPawnsLast() {
        val board = Board()
        assertEquals("Ke1, Qd1, Ra1, Rh1, Bc1, Bf1, Nb1, Ng1, a2, b2, c2, d2, e2, f2, g2, h2", piecesText(board, Side.WHITE))
        board.loadFromFen("8/8/8/4k3/8/8/3P4/4K2R w K - 0 1")
        assertEquals("Ke1, Rh1, d2", piecesText(board, Side.WHITE))
        assertEquals("Ke5", piecesText(board, Side.BLACK))
    }
}
