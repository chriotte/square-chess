package com.dataespresso.squarechess

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.move.Move

/*
 * Checking a scanned scoresheet: the person's corrections. Pure logic (no Android), as the website
 * has it too.
 *
 * Every correction is kept in [SheetEdits] and the game is decoded again from the corrected move on,
 * with the moves before it kept as they are. So one fix also repairs the moves after it that were read
 * wrongly because of it (a move put in shifts every later box by one, for example). Each state is
 * kept, so the last change can be undone.
 */

/** A move typed by the person, read against the legal moves of a position. */
sealed interface TypedMove {
    data class Found(val uci: String, val san: String) : TypedMove
    /** More than one legal move fits what was typed. */
    data class Several(val options: List<MoveOption>) : TypedMove
    /** It reads as a move, but no legal move here fits it. */
    data object NotLegal : TypedMove
    /** It does not read as a move. */
    data object Unreadable : TypedMove
}

/** The legal moves on [fen] in UCI order, each with its SAN. */
fun legalWithSan(fen: String): List<Pair<String, String>> {
    val board = Board().apply { loadFromFen(fen) }
    val legal = board.legalMoves()
    return legal.map { it.toString() to sanFor(board, it, legal) }.sortedBy { it.first }
}

private val MOVE_NUMBER = Regex("^\\s*\\d+\\s*\\.+\\s*")
private val LOOKS_LIKE_A_MOVE = Regex("[a-hA-H][1-8]|^[0oO]-?[0oO]")

/**
 * Reads a typed move leniently: "Nf3", "nf3", "NF3", "exd5", "xd5" (a pawn capture without its file),
 * "ed5", "Nxe4" written "Ne4", a missing "+", "0-0", "e2e4", "e7e8q", a move number in front.
 */
fun readTypedMove(text: String, fen: String): TypedMove {
    val typed = text.replace(MOVE_NUMBER, "").trim().trimEnd('!', '?', ' ')
    if (typed.isEmpty()) return TypedMove.Unreadable
    val legal = legalWithSan(fen)
    // Exactly as written, apart from + # = and the like (case kept: "bc4" is a pawn, "Bc4" a bishop).
    fun strict(s: String) = s.replace('0', 'O').filterNot { it in "+#=!? " }
    val plain = strict(typed)
    val asUci = typed.lowercase().filterNot { it in "-x " }
    // Without an x typed, a capture fits too ("Ne4" for Nxe4, "ed5" for exd5).
    val noX = 'x' !in plain
    val exact = legal.filter { (uci, san) -> strict(san) == plain || (noX && strict(san).replace("x", "") == plain) || uci == asUci }
    if (exact.size == 1) return TypedMove.Found(exact[0].first, exact[0].second)
    // Leniently: in capitals, the ways players write moves (typed letters are what they are: b is B, not 6).
    val folded = foldScoresheetText(typed.uppercase())
    if (folded.isEmpty()) return TypedMove.Unreadable
    val costs = legal.mapNotNull { (uci, san) ->
        writtenForms(san, uci.substring(0, 2), uci.substring(2, 4)).filter { it.first == folded }.minOfOrNull { it.second }
            ?.takeIf { it < 2.5 }?.let { Triple(uci, san, it) }
    }
    val best = costs.minOfOrNull { it.third }
    val fitting = costs.filter { it.third == best }
    return when {
        fitting.size == 1 -> TypedMove.Found(fitting[0].first, fitting[0].second)
        fitting.size > 1 -> TypedMove.Several(fitting.map { MoveOption(it.second, it.first, 1.0 / fitting.size) }.sortedBy { it.san })
        exact.size > 1 -> TypedMove.Several(exact.map { MoveOption(it.second, it.first, 1.0 / exact.size) }.sortedBy { it.san })
        LOOKS_LIKE_A_MOVE.containsMatchIn(typed) -> TypedMove.NotLegal
        else -> TypedMove.Unreadable
    }
}

/** What the last correction was, for the undo button and the note on the screen. */
enum class CheckChange { CHANGED, INSERTED, DELETED, READ_BOX }

/**
 * One state of the check: the game as decoded with [edits]. [updated] holds the plies whose move the
 * decoder changed after the last correction (not the corrected one itself); [unfit] the boxes where
 * an earlier correction no longer fit and was dropped.
 */
data class CheckState(
    val game: DecodedGame,
    val edits: SheetEdits,
    val updated: Set<Int> = emptySet(),
    val unfit: List<Int> = emptyList(),
    val change: CheckChange? = null,
)

class ScoresheetCheck(
    val cells: List<CellReading>,
    val decoder: ScoresheetDecoder = ScoresheetDecoder(),
    val initialFen: String = START_FEN,
) {
    fun start(): CheckState = CheckState(decoder.decode(cells, initialFen), SheetEdits())

    /** The position before move [ply] of [state]'s game. */
    fun fenBefore(state: CheckState, ply: Int): String {
        val board = Board().apply { loadFromFen(initialFen) }
        for (m in state.game.moves.take(ply)) board.doMove(Move(m.uci, board.sideToMove))
        return board.fen
    }

    /** The number of moves played before box [cell]: where a box read as no move would come in. */
    fun plyAtBox(state: CheckState, cell: Int): Int = state.game.moves.count { m -> if (m.cell != null) m.cell < cell else m.at <= cell }

    /** The moves the box [cell] could hold at [ply], best fit first. */
    fun optionsForBox(state: CheckState, cell: Int): List<MoveOption> =
        decoder.optionsFor(cells[cell], fenBefore(state, plyAtBox(state, cell)))

    /** The person's moves without a box before [at], among the moves before [ply]. */
    private fun handAddedBefore(game: DecodedGame, ply: Int, at: Int) =
        game.moves.take(ply).count { it.cell == null && it.byHand && it.at == at }

    private fun addedWith(edits: SheetEdits, at: Int, index: Int, move: String?, replace: Boolean): SheetEdits {
        val list = edits.added[at].orEmpty().toMutableList()
        if (replace && index < list.size) list.removeAt(index)
        if (move != null) list.add(index.coerceAtMost(list.size), move)
        return edits.copy(added = if (list.isEmpty()) edits.added - at else edits.added + (at to list))
    }

    /** Sets move [ply] to [move] (SAN or UCI). */
    fun change(state: CheckState, ply: Int, move: String): CheckState {
        val m = state.game.moves[ply]
        val edits = if (m.cell != null) state.edits.copy(boxes = state.edits.boxes + (m.cell to move))
            else addedWith(state.edits, m.at, handAddedBefore(state.game, ply, m.at), move, replace = m.byHand)
        return redo(state, edits, ply, m.cell ?: m.at, CheckChange.CHANGED, ply)
    }

    /** Puts in [move] before move [ply] ([ply] = the number of moves: after the last one); it has no box. */
    fun insert(state: CheckState, ply: Int, move: String): CheckState {
        val moves = state.game.moves
        val at = if (ply < moves.size) moves[ply].at
            else moves.lastOrNull()?.let { (it.cell ?: (it.at - 1)) + 1 } ?: 0
        val edits = addedWith(state.edits, at, handAddedBefore(state.game, ply, at), move, replace = false)
        return redo(state, edits, ply, at, CheckChange.INSERTED, ply)
    }

    /** Takes move [ply] out: its box holds no move, or a move without a box goes. */
    fun delete(state: CheckState, ply: Int): CheckState {
        val m = state.game.moves[ply]
        val edits = when {
            m.cell != null -> state.edits.copy(boxes = state.edits.boxes + (m.cell to NO_MOVE))
            m.byHand -> addedWith(state.edits, m.at, handAddedBefore(state.game, ply, m.at), null, replace = true)
            else -> state.edits.copy(noAdd = state.edits.noAdd + m.at)
        }
        return redo(state, edits, ply, m.cell ?: m.at, CheckChange.DELETED, null)
    }

    /** Reads box [cell], which was read as no move, as [move]. */
    fun readBox(state: CheckState, cell: Int, move: String): CheckState {
        val edits = state.edits.copy(boxes = state.edits.boxes + (cell to move))
        return redo(state, edits, plyAtBox(state, cell), cell, CheckChange.READ_BOX, plyAtBox(state, cell))
    }

    /** Decodes again from box [from], keeping the moves before [ply]. [fixedPly] is the move the person set. */
    private fun redo(state: CheckState, edits: SheetEdits, ply: Int, from: Int, change: CheckChange, fixedPly: Int?): CheckState {
        val old = state.game
        val game = decoder.decode(cells, initialFen, edits, old.moves.take(ply), old.skippedCells.filter { it < from }, from)
        // An earlier correction that no longer fits is dropped, so what is kept matches what is shown.
        val kept = edits.copy(boxes = edits.boxes - game.unfit.toSet(), added = edits.added - game.unfitAdded.toSet())
        val before = old.moves.filter { it.cell != null }.associateBy { it.cell }
        val updated = game.moves.filter { m ->
            m.ply != fixedPly && !m.byHand && m.cell != null && before[m.cell]?.san != m.san
        }.map { it.ply }.toSet()
        return CheckState(game, kept, updated, (game.unfit + game.unfitAdded).distinct().sorted(), change)
    }

    /** The moves of [state] as a legal game, or null if they are not (never saved). */
    fun legalMoves(state: CheckState): List<String>? =
        runCatching { ChessPosition(initialFen, state.game.uci); state.game.uci }.getOrNull()
}
