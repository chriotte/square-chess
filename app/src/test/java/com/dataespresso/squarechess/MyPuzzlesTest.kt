package com.dataespresso.squarechess

import org.junit.Assert.*
import org.junit.Test

/** Puzzles players make: no setup move, the solver moves first, any mate counts; codes, links and saving a run. */
class MyPuzzlesTest {
    // Mate in 2 with two rooks: 1. Ra7 Kf8 2. Rb8#.
    private val rooks = MyPuzzle("ABCD2345", "6k1/8/8/8/8/8/R7/1R4K1 w - - 0 1", listOf("a2a7", "g8f8", "b1b8"), "mate", "fork", "pam", 1L)

    @Test fun theSolverMovesFirstAndTheReplyPlays() {
        val p = rooks.toPuzzle()
        assertEquals("u-ABCD2345", p.id); assertTrue(isCustomPuzzleId(p.id)); assertEquals(0, p.start); assertEquals(2, p.solverMoves)
        var s = requireNotNull(PuzzleSession.start(p))
        assertEquals(0, s.ply); assertEquals(PuzzleState.SOLVING, s.state); assertTrue(s.solverWhite); assertNull(s.lastMove)
        assertEquals("a2a7", s.expectedMove)
        val (v1, n1) = s.judge("Ra7"); assertEquals(MoveVerdict.CORRECT, v1); s = n1
        assertEquals(PuzzleState.OPPONENT_TO_MOVE, s.state); s = s.reply(); assertEquals("g8f8", s.lastMove)
        val (v2, n2) = s.judge("b1b8"); assertEquals(MoveVerdict.SOLVED, v2); assertTrue(n2.firstTry)
    }

    @Test fun blackToPlayAndRestoringKeepTheStart() {
        val b = MyPuzzle("BBBB2345", "1r4k1/r7/8/8/8/8/8/6K1 b - - 0 1", listOf("a7a2", "g1f1", "b8b1"), "mate", null, null, 1L).toPuzzle()
        val s = requireNotNull(PuzzleSession.start(b))
        assertFalse(s.solverWhite); assertEquals(PuzzleState.SOLVING, s.state)
        assertEquals(0, PuzzleSession.restore(b, -3, 0, false)!!.ply)
        // The pack keeps its setup move.
        val pack = Puzzle("x", "6k1/8/8/8/8/8/R7/1R4K1 b - - 0 1", listOf("g8h8", "a2a7", "h8g8", "b1b8"), 1000, 90, emptySet())
        val sp = requireNotNull(PuzzleSession.start(pack))
        assertEquals(1, sp.ply); assertTrue(sp.solverWhite); assertEquals(PuzzleState.SOLVING, sp.state)
    }

    @Test fun codesAndLinks() {
        assertEquals("ABCD2345", puzzleCodeOf("abcd-2345"))
        assertEquals("ABCD2345", puzzleCodeOf("https://squarechess.org/play/#/puzzles/p/ABCD2345"))
        assertEquals("ABCD-2345", puzzleCodeText("ABCD2345"))
        assertEquals("https://squarechess.org/p/ABCD2345", puzzleShareLink("ABCD2345"))
        assertEquals("ABCD2345", puzzleCodeOf(puzzleShareLink("ABCD2345")))
        assertEquals("ABCD2345", puzzleCodeFromLink("https", "squarechess.org", "/p/abcd-2345"))
        assertNull(puzzleCodeFromLink("http", "squarechess.org", "/p/ABCD2345"))
        assertNull(puzzleCodeFromLink("https", "example.org", "/p/ABCD2345"))
        assertNull(puzzleCodeFromLink("https", "squarechess.org", "/play/"))
        assertFalse("mateIn1" in MY_PUZZLE_HINTS); assertTrue("fork" in MY_PUZZLE_HINTS); assertEquals(26, MY_PUZZLE_HINTS.size)
    }

    @Test fun aRunSurvivesBeingSaved() {
        val run = CustomRun("SETS2345", true, "fork", 2, "pam", listOf(rooks))
        val back = customRunFromJson(customRunJson(run))
        assertEquals(run, back)
        val single = CustomRun("ABCD2345", false, null, 1, null, listOf(rooks.copy(hint = null, author = null)))
        assertEquals(single, customRunFromJson(customRunJson(single)))
    }
}
