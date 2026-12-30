package com.dataespresso.squarechess

import org.junit.Assert.*
import org.junit.Test

class PieceSetTest {
    @Test fun theExtraSetsFollowPlayfulExtras() {
        assertEquals(PieceSet.CHESSNUT, AppSettings().shownPieceSet)
        for (set in listOf(PieceSet.BUDDY, PieceSet.FOOD)) {
            // With Playful extras off the board shows Chessnut, and the choice is kept for when they come back on.
            val off = AppSettings(pieceSet = set, playful = false)
            assertEquals(PieceSet.CHESSNUT, off.shownPieceSet)
            assertEquals(set, off.pieceSet)
            // The open source build has no buddy art, so it never shows the extra sets.
            assertEquals(if (BUDDY_ART) set else PieceSet.CHESSNUT, AppSettings(pieceSet = set, playful = true).shownPieceSet)
        }
    }

    @Test fun everyPieceHasAPictureInEverySet() {
        val pieces = com.github.bhlangonijr.chesslib.Piece.entries.filter { it != com.github.bhlangonijr.chesslib.Piece.NONE }
        // The open source build has no Buddy pictures: the set falls back to Chessnut.
        if (!BUDDY_ART) { assertEquals(pieces.map(::pieceDrawable), pieces.map { pieceDrawable(it, PieceSet.BUDDY, false) }); return }
        for (set in listOf(PieceSet.BUDDY, PieceSet.FOOD)) for (eink in listOf(false, true)) {
            val pictures = pieces.map { pieceDrawable(it, set, eink) }
            assertEquals("Twelve different $set pictures (e-ink $eink)", 12, pictures.toSet().size)
            assertTrue(pictures.none { it in pieces.map(::pieceDrawable) })
        }
        assertEquals(pieces.map(::pieceDrawable), pieces.map { pieceDrawable(it, PieceSet.CHESSNUT, false) })
    }
}
