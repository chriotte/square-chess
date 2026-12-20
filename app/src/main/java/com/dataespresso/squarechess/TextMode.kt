package com.dataespresso.squarechess

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square

private val PIECE_ORDER = listOf(PieceType.KING, PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT, PieceType.PAWN)
private val PIECE_LETTER = mapOf(PieceType.KING to "K", PieceType.QUEEN to "Q", PieceType.ROOK to "R",
    PieceType.BISHOP to "B", PieceType.KNIGHT to "N", PieceType.PAWN to "")

/** One side's pieces in notation, king first and pawns last: "Ke1, Qd1, Ra1, …, a2, b2". */
fun piecesText(board: Board, side: Side): String =
    Square.entries.filter { it != Square.NONE }
        .mapNotNull { sq -> board.getPiece(sq).takeIf { it.pieceSide == side && it.pieceType != null && it.pieceType != PieceType.NONE }?.let { sq to it.pieceType } }
        .sortedWith(compareBy({ PIECE_ORDER.indexOf(it.second) }, { it.first.file.ordinal }, { it.first.rank.ordinal }))
        .joinToString(", ") { (sq, type) -> PIECE_LETTER[type] + sq.value().lowercase() }

/**
 * Text mode: the game without the board, for players who like to play blind or prefer words.
 * The moves are written out (and can be copied); the player types a move in notation.
 */
@Composable fun TextModePanel(
    s: GameUi, played: List<String>, undone: List<String>, firstMoveNumber: Int, whiteFirst: Boolean,
    reviewPly: Int?, canPlay: Boolean, onPlay: (String, (EntryError?) -> Unit) -> Unit, errorText: (EntryError) -> String,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    var showPieces by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable(s.game?.id) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    LaunchedEffect(played.size, undone.size) { scroll.scrollTo(scroll.maxValue) }
    LaunchedEffect(canPlay) { if (canPlay) runCatching { focus.requestFocus() } }
    fun send() {
        val move = typed.trim()
        if (move.isEmpty() || !canPlay || sending) return
        sending = true; error = null
        onPlay(move) { result ->
            sending = false
            if (result == null) typed = "" else error = errorText(result)
        }
    }
    // On a short screen with the on-screen keyboard open there is little room above the keyboard:
    // the move list shrinks and Show the pieces waits for the keyboard to close, so the move field stays in view.
    BoxWithConstraints(modifier) {
    val roomy = maxHeight >= TEXT_MODE_ROOMY
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(if (roomy) 10.dp else 4.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette)
            .verticalScroll(scroll).padding(12.dp)) {
            Text(stringResource(R.string.moves_title), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.muted)
            if (played.isEmpty() && undone.isEmpty()) Text(stringResource(R.string.no_moves), fontSize = 15.sp, color = palette.muted)
            else SelectableMoveList(played, undone, firstMoveNumber, whiteFirst, current = reviewPly, modifier = Modifier.testTag("textModeMoves"))
            if (showPieces) {
                Spacer(Modifier.height(10.dp))
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.pieces_white, piecesText(s.position.board, Side.WHITE)), fontSize = 15.sp)
                        Text(stringResource(R.string.pieces_black, piecesText(s.position.board, Side.BLACK)), fontSize = 15.sp)
                    }
                }
            }
        }
        if (roomy) TextButton(onClick = { showPieces = !showPieces }) {
            Text(stringResource(if (showPieces) R.string.hide_pieces else R.string.show_pieces))
        }
        if (reviewPly == null && s.game?.result == "*") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(typed, { typed = it.filter { c -> c.isLetterOrDigit() || c in "-+#=x" }.take(10); error = null },
                    label = { Text(stringResource(R.string.your_move_label)) },
                    placeholder = { Text(stringResource(R.string.text_move_placeholder)) },
                    supportingText = { Text(error ?: if (!canPlay) stringResource(R.string.text_waiting) else "") },
                    isError = error != null, singleLine = true, enabled = canPlay,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.weight(1f).focusRequester(focus).testTag("textModeInput"))
                Button(onClick = { send() }, enabled = canPlay && typed.isNotBlank() && !sending,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.text_play)) }
            }
        }
    }
    }
}

/** Below this height the panel drops Show the pieces, so the move field stays in view. */
private val TEXT_MODE_ROOMY = 220.dp
