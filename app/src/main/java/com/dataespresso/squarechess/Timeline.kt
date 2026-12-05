package com.dataespresso.squarechess

import com.github.bhlangonijr.chesslib.Side

/**
 * The game as a timeline. Moves taken back are kept ([SavedGame.undone], the next one first), so
 * nothing is lost: Redo or "Play from here" brings them back. Playing the same move as the next
 * kept one keeps the rest; playing a different move starts a new line and the kept moves go.
 */
fun movesOf(text: String): List<String> = text.split(' ').filter { it.isNotBlank() }

/** Every move of the game's line: those played, then those taken back. */
fun SavedGame.timeline(): List<String> = movesOf(moves) + movesOf(undone)

/** The kept moves after [uci] is played. */
fun undoneAfterMove(undone: List<String>, uci: String): List<String> =
    if (undone.firstOrNull() == uci) undone.drop(1) else emptyList()

/** Whether the side to move after [plies] moves from [initialFen] is White. */
fun whiteToMoveAfter(initialFen: String, plies: Int): Boolean {
    val whiteFirst = initialFen.split(" ").getOrNull(1) != "b"
    return (plies % 2 == 0) == whiteFirst
}

/**
 * Where "go to move [ply]" lands in a line of [total] moves. Against the computer the game never
 * stops on the computer's turn while its kept reply exists: that reply comes back too, or the
 * computer would play again at once and replace the rest of the line.
 */
fun timelineTarget(ply: Int, total: Int, computer: Boolean, humanWhite: Boolean, initialFen: String): Int {
    val p = ply.coerceIn(0, total)
    if (!computer || p >= total) return p
    val computerToMove = whiteToMoveAfter(initialFen, p) != humanWhite
    return if (computerToMove) p + 1 else p
}

/** How many moves one Undo takes back: against the computer, the reply and the player's move. */
fun undoCount(played: Int, computer: Boolean, humanToMove: Boolean): Int =
    if (computer && humanToMove && played >= 2) 2 else minOf(1, played)

/** The side to move as chesslib names it, for a line of [plies] moves from [initialFen]. */
fun sideAfter(initialFen: String, plies: Int): Side = if (whiteToMoveAfter(initialFen, plies)) Side.WHITE else Side.BLACK
