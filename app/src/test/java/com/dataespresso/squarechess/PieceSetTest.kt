package com.dataespresso.squarechess

import org.junit.Assert.*
import org.junit.Test

class PieceSetTest {
    @Test fun aReleaseBuildAlwaysShowsClassicPieces() {
        // Unit tests build without -Pdev=true, like a release: a Buddy choice saved by the dev app is ignored.
        assertFalse(BuildConfig.DEV_BUILD)
        assertEquals(PieceSet.CHESSNUT, AppSettings(pieceSet = PieceSet.BUDDY).shownPieceSet)
        assertEquals(PieceSet.CHESSNUT, AppSettings().shownPieceSet)
    }

    @Test fun everyPieceHasAPictureInEverySet() {
        val pieces = com.github.bhlangonijr.chesslib.Piece.entries.filter { it != com.github.bhlangonijr.chesslib.Piece.NONE }
        // The open source build has no Buddy pictures: the set falls back to Chessnut.
        if (!BUDDY_ART) { assertEquals(pieces.map(::pieceDrawable), pieces.map { pieceDrawable(it, PieceSet.BUDDY, false) }); return }
        for (eink in listOf(false, true)) {
            val buddy = pieces.map { pieceDrawable(it, PieceSet.BUDDY, eink) }
            assertEquals("Twelve different Buddy pictures (e-ink $eink)", 12, buddy.toSet().size)
            assertTrue(buddy.none { it in pieces.map(::pieceDrawable) })
        }
        assertEquals(pieces.map(::pieceDrawable), pieces.map { pieceDrawable(it, PieceSet.CHESSNUT, false) })
    }
}
