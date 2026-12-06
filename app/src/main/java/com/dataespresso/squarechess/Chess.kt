package com.dataespresso.squarechess

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.move.Move
import com.github.bhlangonijr.chesslib.move.MoveList

const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
/** [ONLINE]: a finished game with a friend on squarechess.org, kept for the history (Play Store app). */
enum class GameMode { COMPUTER, LOCAL_TWO_PLAYER, PHYSICAL_BOARD_RECORDING, POST_GAME_REVIEW, ONLINE }

class ChessPosition(val initialFen: String = START_FEN, val moves: List<String> = emptyList()) {
    val board = Board().apply {
        loadFromFen(initialFen)
        for (text in moves) {
            val move = legalMoves().firstOrNull { it.toString() == text }
            require(move != null && doMove(move, true)) { "Invalid saved move: $text" }
        }
    }
    val legal: List<Move> get() = board.legalMoves()
    val san: List<String> get() = MoveList(initialFen).apply { moves.forEach { add(Move(it, boardSideForIndex(size))) } }.toSanArray().toList()
    private fun boardSideForIndex(index: Int): Side {
        val first = if (initialFen.split(" ")[1] == "w") Side.WHITE else Side.BLACK
        return if(index % 2 == 0) first else first.flip()
    }
    fun resolve(text: String): Move? {
        legal.firstOrNull { it.toString().equals(text.trim(), true) }?.let { return it }
        return runCatching {
            // Chesslib reuses a thread-local board. Replay this list's initial
            // FEN, otherwise a fresh SAN entry can be parsed at a stale position.
            val list = MoveList(board.fen)
            list.addSanMove(text.trim().replace('0', 'O'), true, true)
            val m=list.first()
            legal.firstOrNull { it == m }
        }.getOrNull()
    }
    /**
     * The castling move when the king is moved onto its own rook, as many chess apps allow; the
     * rule's own move is the king's two-square step. Null when that castling is not legal now.
     */
    fun castlingOntoRook(from: Square, to: Square): Move? {
        val king=board.getPiece(from); val rook=board.getPiece(to)
        if(king.pieceType!=PieceType.KING || rook.pieceType!=PieceType.ROOK || king.pieceSide!=rook.pieceSide || from.rank!=to.rank) return null
        val step=if(to.file.ordinal>from.file.ordinal) 2 else -2
        return legal.firstOrNull { it.from==from && it.to.rank==from.rank && it.to.file.ordinal-from.file.ordinal==step }
    }
    fun append(move: Move) = ChessPosition(initialFen, moves + move.toString())
    fun automaticResult(): String? = when {
        board.isMated -> if(board.sideToMove == Side.WHITE) "0-1" else "1-0"
        board.isStaleMate -> "1/2-1/2"
        provenDeadMaterial() -> "1/2-1/2"
        board.isRepetition(5) || board.halfMoveCounter >= 150 -> "1/2-1/2"
        else -> null
    }
    fun automaticResultReason(): String? = when {
        board.isMated -> "Checkmate"
        board.isStaleMate -> "Stalemate"
        provenDeadMaterial() -> "Draw by insufficient material"
        board.isRepetition(5) -> "Draw by fivefold repetition"
        board.halfMoveCounter >= 150 -> "Draw by the 75-move rule"
        else -> null
    }
    fun canClaimDraw() = board.isRepetition(3) || board.halfMoveCounter >= 100
    // Do not use Chesslib's heuristic: it incorrectly draws some minor-piece endings.
    // Blocked dead positions require broader analysis and remain a release gate.
    fun provenDeadMaterial(): Boolean {
        val pieces = com.github.bhlangonijr.chesslib.Square.entries.filter { it.name != "NONE" }
            .map { it to board.getPiece(it) }.filter { it.second != Piece.NONE && it.second.pieceType.name != "KING" }
        if(pieces.isEmpty()) return true
        if(pieces.size == 1) return pieces[0].second.pieceType.name in listOf("BISHOP","KNIGHT")
        return pieces.all { it.second.pieceType.name == "BISHOP" } && pieces.map { (sq,_) -> (sq.ordinal / 8 + sq.ordinal % 8) % 2 }.distinct().size == 1
    }
    /** Conservative proof for timeout adjudication; blocked dead positions still need analysis. */
    fun provenUnableToMate(side: Side): Boolean = provenDeadMaterial() ||
        com.github.bhlangonijr.chesslib.Square.entries.filter { it.name!="NONE" }
            .map { board.getPiece(it) }
            .none { it!=Piece.NONE && it.pieceSide==side && it.pieceType.name!="KING" }
    fun perft(depth: Int): Long {
        fun count(b: Board, d: Int): Long {
            if(d == 0) return 1
            var n=0L
            for(m in b.legalMoves()) { b.doMove(m); n+=count(b,d-1); b.undoMove() }
            return n
        }
        return count(board,depth)
    }
}
