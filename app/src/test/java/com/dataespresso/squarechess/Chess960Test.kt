package com.dataespresso.squarechess

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.move.Move
import org.junit.Assert.*
import org.junit.Test

class Chess960Test {
    @Test fun theNumberingIsTheUsualOne() {
        assertEquals("RNBQKBNR", chess960BackRank(CHESS960_STANDARD))
        assertEquals("BBQNNRKR", chess960BackRank(0))
        assertEquals("RKRNNQBB", chess960BackRank(959))
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w HAha - 0 1", chess960Fen(CHESS960_STANDARD))
    }

    @Test fun all960PositionsAreDifferentAndFollowTheRules() {
        val ranks=(0 until CHESS960_POSITIONS).map(::chess960BackRank)
        assertEquals(960,ranks.toSet().size)
        for(rank in ranks) {
            assertEquals(rank,"KQRRBBNN".toList().sorted(),rank.toList().sorted())
            val bishops=rank.indices.filter { rank[it]=='B' }
            assertNotEquals("bishops on opposite colours: $rank",bishops[0]%2,bishops[1]%2)
            val rooks=rank.indices.filter { rank[it]=='R' }; val king=rank.indexOf('K')
            assertTrue("king between the rooks: $rank",king in rooks[0]..rooks[1])
        }
    }

    @Test fun aPositionIsKnownByItsCastlingRightsAndNumber() {
        for(n in listOf(0,123,518,959)) {
            val fen=chess960Fen(n)
            assertTrue(isChess960Fen(fen)); assertEquals(n,chess960Number(fen))
            assertEquals("20 opening moves in every position ($n)",20,ChessPosition(fen).legal.size)
        }
        assertFalse(isChess960Fen(START_FEN)); assertNull(chess960Number(START_FEN))
    }

    @Test fun castlingIsTheKingOntoItsRookAndAKingMoveStaysAKingMove() {
        // King on b1, rooks on a1 and h1: b1c1 is a king move, b1a1 castles long and b1h1 short.
        val p=ChessPosition("rk5r/pppppppp/8/8/8/8/PPPPPPPP/RK5R w HAha - 0 1")
        assertEquals(setOf("b1c1","b1h1","b1a1"),p.legal.filter { it.from.name=="B1" }.map { it.toString() }.toSet())
        assertEquals(listOf("Kc1"),ChessPosition(p.initialFen,listOf("b1c1")).san)
        val long=ChessPosition(p.initialFen,listOf("b1a1"))
        assertEquals(listOf("O-O-O"),long.san)
        assertTrue(long.board.fen.startsWith("rk5r/pppppppp/8/8/8/8/PPPPPPPP/2KR3R b"))
        val short=ChessPosition(p.initialFen,listOf("b1h1"))
        assertEquals(listOf("O-O"),short.san)
        assertTrue(short.board.fen.startsWith("rk5r/pppppppp/8/8/8/8/PPPPPPPP/R4RK1 b"))
        assertEquals("O-O read from notation",Move("b1h1",com.github.bhlangonijr.chesslib.Side.WHITE).toString(),p.resolve("O-O").toString())
    }

    @Test fun undoingACastleGivesBackThePosition() {
        val board=Board().apply { loadFromFen("rk5r/pppppppp/8/8/8/8/PPPPPPPP/RK5R w HAha - 0 1") }
        val before=board.fen
        assertTrue(board.doMove(Move("b1h1",com.github.bhlangonijr.chesslib.Side.WHITE)))
        board.undoMove()
        assertEquals(before,board.fen)
    }

    @Test fun ordinaryChessIsUnchanged() {
        val p=ChessPosition("r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1")
        assertEquals(setOf("e1d1","e1f1","e1g1","e1c1"),p.legal.filter { it.from.name=="E1" }.map { it.toString() }.toSet())
        assertEquals(listOf("O-O"),ChessPosition(p.initialFen,listOf("e1g1")).san)
    }

    @Test fun pgnSaysChess960AndReadsItBack() {
        val fen="rk5r/pppppppp/8/8/8/8/PPPPPPPP/RK5R w HAha - 0 1"
        val game=SavedGame(id="x",mode=GameMode.LOCAL_TWO_PLAYER.name,initialFen=fen,moves="b1h1 b8a8")
        val pgn=game.toPgn()
        assertTrue(pgn.contains("[Variant \"Chess960\"]")); assertTrue(pgn.contains("[FEN \"$fen\"]")); assertTrue(pgn.contains("O-O O-O-O"))
        val back=parsePgnLibrary(pgn).games.single()
        assertEquals(fen,back.initialFen); assertEquals(game.moves,back.moves)
        // KQkq with the Variant tag, as some sites write it, is read as the same Chess960 game.
        val other=parsePgnLibrary(pgn.replace("w HAha","w KQkq")).games.single()
        assertTrue(isChess960Fen(other.initialFen)); assertEquals(game.moves,other.moves)
    }
}
