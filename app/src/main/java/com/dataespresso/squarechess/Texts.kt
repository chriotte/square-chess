package com.dataespresso.squarechess

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType

/*
 * Localized text for values that the app stores or computes in English or as data.
 * Saved games keep English names and reasons (they are also PGN tags); these functions
 * translate the known values on screen and show anything else unchanged.
 */

@Composable @ReadOnlyComposable
fun appResources(): Resources = LocalResources.current

@Composable @ReadOnlyComposable
fun levelLabel(level: Int): String = stringResource(R.string.level_label, level.coerceIn(1, ENGINE_LEVELS.size))

private val COMPUTER_NAME = Regex("""Computer \(Level (\d+)\)""")

/** "White", "Black" and "Computer (Level 3)" as saved by the app; other names are the players' own. */
fun displayName(res: Resources, name: String): String = when {
    name == "White" -> res.getString(R.string.white)
    name == "Black" -> res.getString(R.string.black)
    else -> COMPUTER_NAME.matchEntire(name)?.let { match ->
        res.getString(R.string.name_computer, res.getString(R.string.level_label, match.groupValues[1].toInt()))
    } ?: name
}

private val REASONS = mapOf(
    "Checkmate" to R.string.reason_checkmate,
    "Stalemate" to R.string.reason_stalemate,
    "Draw by insufficient material" to R.string.reason_insufficient,
    "Draw by fivefold repetition" to R.string.reason_fivefold,
    "Draw by the 75-move rule" to R.string.reason_75_moves,
    "You resigned" to R.string.reason_resigned,
    "Draw claimed" to R.string.reason_draw_claimed,
    "Result recorded by the players" to R.string.reason_players,
    "White ran out of time" to R.string.white_ran_out,
    "Black ran out of time" to R.string.black_ran_out,
    "Game finished" to R.string.reason_game_finished,
    "Imported result" to R.string.reason_imported,
    // Online games: the website's words.
    "White resigned" to R.string.reason_white_resigned,
    "Black resigned" to R.string.reason_black_resigned,
    "Draw agreed" to R.string.reason_draw_agreed,
    "Game called off" to R.string.web_on_aborted,
    "Game ended by a block" to R.string.reason_blocked,
    "The other player left Square Chess" to R.string.reason_left
)

fun reasonText(res: Resources, reason: String): String = REASONS[reason]?.let(res::getString) ?: reason

/** "You won", "Black wins" or "Draw": against the computer the headline is about the player. */
@StringRes fun resultHeadline(result: String, game: SavedGame?): Int = when {
    result == "1/2-1/2" -> R.string.draw
    game?.mode == GameMode.COMPUTER.name && ((result == "1-0") == game.humanWhite) -> R.string.you_won
    game?.mode == GameMode.COMPUTER.name -> R.string.you_lost
    result == "1-0" -> R.string.white_wins
    else -> R.string.black_wins
}

/** The finished game in one line for the header, for example "You won · Checkmate" or "Draw · Stalemate". */
fun resultLine(res: Resources, game: SavedGame): String {
    val headline = res.getString(resultHeadline(game.result, game))
    val reason = game.resultReason.takeIf { it.isNotBlank() }?.let { reasonText(res, it) }
    // "Draw by fivefold repetition" already says draw; the headline would only repeat it.
    return when {
        reason == null -> headline
        reason.startsWith(headline, ignoreCase = true) -> reason
        else -> "$headline · $reason"
    }
}

/** The score in chess notation, with the player's colour in games against the computer. */
fun resultScore(res: Resources, result: String, game: SavedGame?): String {
    val score = when (result) { "1-0" -> "1–0"; "0-1" -> "0–1"; else -> "½–½" }
    return when {
        game?.mode != GameMode.COMPUTER.name -> res.getString(R.string.result_score, score)
        game.humanWhite -> res.getString(R.string.result_played_white, score)
        else -> res.getString(R.string.result_played_black, score)
    }
}

@StringRes fun statusText(status: GameStatus): Int = when (status) {
    GameStatus.GAME_OVER -> R.string.status_game_over
    GameStatus.COMPUTER_THINKING -> R.string.status_thinking
    GameStatus.CLOCK_PAUSED -> R.string.clock_paused
    GameStatus.CLOCK_PAUSED_INTERRUPTED -> R.string.clock_paused_interrupted
    GameStatus.TIME_EXPIRED -> R.string.status_time_expired
    GameStatus.CHECK -> R.string.status_check
    GameStatus.COMPUTER_UNAVAILABLE -> R.string.status_unavailable
    GameStatus.YOUR_MOVE -> R.string.status_your_move
    GameStatus.COMPUTER_TO_MOVE -> R.string.status_computer_to_move
    GameStatus.WHITE_TO_MOVE -> R.string.status_white_to_move
    GameStatus.BLACK_TO_MOVE -> R.string.status_black_to_move
}

@StringRes fun clockPauseText(clock: ClockState): Int =
    if (clock.interrupted) R.string.clock_paused_interrupted else R.string.clock_paused

@StringRes fun pieceName(type: PieceType?): Int = when (type) {
    PieceType.KING -> R.string.piece_king
    PieceType.QUEEN -> R.string.piece_queen
    PieceType.ROOK -> R.string.piece_rook
    PieceType.BISHOP -> R.string.piece_bishop
    PieceType.KNIGHT -> R.string.piece_knight
    else -> R.string.piece_pawn
}

/** "white pawn" and similar, as TalkBack reads a square. */
@StringRes fun squarePieceName(piece: Piece): Int = when (piece) {
    Piece.WHITE_KING -> R.string.square_white_king
    Piece.WHITE_QUEEN -> R.string.square_white_queen
    Piece.WHITE_ROOK -> R.string.square_white_rook
    Piece.WHITE_BISHOP -> R.string.square_white_bishop
    Piece.WHITE_KNIGHT -> R.string.square_white_knight
    Piece.WHITE_PAWN -> R.string.square_white_pawn
    Piece.BLACK_KING -> R.string.square_black_king
    Piece.BLACK_QUEEN -> R.string.square_black_queen
    Piece.BLACK_ROOK -> R.string.square_black_rook
    Piece.BLACK_BISHOP -> R.string.square_black_bishop
    Piece.BLACK_KNIGHT -> R.string.square_black_knight
    Piece.BLACK_PAWN -> R.string.square_black_pawn
    else -> R.string.square_empty
}

/** Header line, detail and TalkBack sentence for a hint. */
fun hintText(res: Resources, hint: HintMove): HintText {
    val detail = when {
        hint.castle == Castle.KINGSIDE -> res.getString(R.string.hint_castle_kingside, hint.from, hint.to)
        hint.castle == Castle.QUEENSIDE -> res.getString(R.string.hint_castle_queenside, hint.from, hint.to)
        hint.promotion != null -> res.getString(R.string.hint_promotion, hint.from, hint.to, res.getString(pieceName(hint.promotion)))
        else -> res.getString(R.string.hint_move, res.getString(pieceName(hint.piece)), hint.from, hint.to)
    }
    val spoken = when {
        hint.castle == Castle.KINGSIDE -> res.getString(R.string.hint_spoken_castle_kingside, hint.san)
        hint.castle == Castle.QUEENSIDE -> res.getString(R.string.hint_spoken_castle_queenside, hint.san)
        hint.promotion != null -> res.getString(R.string.hint_spoken_promotion, hint.from, hint.to, res.getString(pieceName(hint.promotion)), hint.san)
        else -> res.getString(R.string.hint_spoken_move, res.getString(pieceName(hint.piece)), hint.from, hint.to, hint.san)
    }
    return HintText(hint.san, detail, spoken)
}

/** The last move for screen readers: in words ("Knight from g1 to f3") or as [san] ("Nf3"). */
fun spokenMove(res: Resources, position: ChessPosition, san: String, words: Boolean): String {
    val uci = position.moves.lastOrNull() ?: return san
    if (!words) return san
    val move = hintMove(ChessPosition(position.initialFen, position.moves.dropLast(1)), uci) ?: return san
    return when {
        move.castle == Castle.KINGSIDE -> res.getString(R.string.move_words_castle_kingside)
        move.castle == Castle.QUEENSIDE -> res.getString(R.string.move_words_castle_queenside)
        move.promotion != null -> res.getString(R.string.move_words_promotion, move.from, move.to, res.getString(pieceName(move.promotion)))
        else -> res.getString(R.string.move_words, res.getString(pieceName(move.piece)), move.from, move.to)
    }
}

@StringRes fun qualityText(quality: MoveQuality): Int = when (quality) {
    MoveQuality.BEST -> R.string.quality_best
    MoveQuality.GOOD -> R.string.quality_good
    MoveQuality.INACCURACY -> R.string.quality_inaccuracy
    MoveQuality.MISTAKE -> R.string.quality_mistake
    MoveQuality.BLUNDER -> R.string.quality_blunder
}

/** "+1.8 · White better", "Black mates in 3" or "Checkmate". */
fun leadText(res: Resources, eval: Eval): String {
    val words = leadWords(res, eval)
    if (eval.mate == 0) return words
    val score = scoreText(eval)
    return if (score.isEmpty()) words else res.getString(R.string.lead_with_score, words, score)
}

/** Who is ahead in words ("Black winning", "Black mates in 2"), without the score in pawns. */
fun leadWords(res: Resources, eval: Eval): String {
    if (eval.mate == 0) return res.getString(R.string.lead_checkmate)
    val mate = eval.mate
    val words = when (lead(eval)) {
        Lead.EQUAL -> res.getString(R.string.lead_equal)
        Lead.WHITE_SLIGHTLY -> res.getString(R.string.lead_white_slightly)
        Lead.BLACK_SLIGHTLY -> res.getString(R.string.lead_black_slightly)
        Lead.WHITE_BETTER -> res.getString(R.string.lead_white_better)
        Lead.BLACK_BETTER -> res.getString(R.string.lead_black_better)
        Lead.WHITE_WINNING -> res.getString(R.string.lead_white_winning)
        Lead.BLACK_WINNING -> res.getString(R.string.lead_black_winning)
        Lead.WHITE_MATES -> res.getQuantityString(R.plurals.lead_white_mates, mate ?: 0, mate ?: 0)
        Lead.BLACK_MATES -> res.getQuantityString(R.plurals.lead_black_mates, mate ?: 0, mate ?: 0)
    }
    return words
}

/** Why a wrong puzzle move fails, in words: "After Rxa6, Black plays Rxh2. Black winning." */
fun refuteText(res: Resources, refute: Refutation): String = when {
    refute.endsReason != null -> res.getString(R.string.refute_ends, reasonText(res, refute.endsReason))
    refute.thinking -> res.getString(R.string.refute_thinking)
    refute.reply == null || refute.lead == null -> res.getString(R.string.refute_plain, refute.wrongSan)
    else -> res.getString(R.string.refute_line, refute.wrongSan,
        res.getString(if (refute.sideToReply) R.string.white else R.string.black), refute.replySan ?: refute.reply) +
        " " + leadWords(res, refute.lead) + "."
}
