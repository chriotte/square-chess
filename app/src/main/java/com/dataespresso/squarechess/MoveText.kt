package com.dataespresso.squarechess

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/**
 * The moves as one line of text, as they are written down: "1. e4 e5 2. Nf3". A game that starts
 * with Black to move begins "12… Nc6". Used to copy the moves.
 */
fun movesAsText(san: List<String>, firstMoveNumber: Int, whiteFirst: Boolean): String =
    san.mapIndexed { ply, move ->
        val whiteMove = (ply % 2 == 0) == whiteFirst
        val number = firstMoveNumber + (ply + if (whiteFirst) 0 else 1) / 2
        when {
            whiteMove -> "$number. $move"
            ply == 0 -> "$number… $move"
            else -> move
        }
    }.joinToString(" ")

/** Rows of one full move each ("12.", white, black); null where a side has no move. */
fun moveRows(count: Int, firstMoveNumber: Int, whiteFirst: Boolean): List<Triple<Int, Int?, Int?>> {
    val cells = (if (whiteFirst) emptyList() else listOf<Int?>(null)) + (0 until count).toList()
    return cells.chunked(2).mapIndexed { r, pair -> Triple(firstMoveNumber + r, pair.getOrNull(0), pair.getOrNull(1)) }
}

/**
 * The move list as text that can be selected and copied (press and hold). Moves taken back
 * ([undone]) follow in grey italics: they are still part of the game's timeline.
 */
@Composable fun SelectableMoveList(played: List<String>, undone: List<String>, firstMoveNumber: Int, whiteFirst: Boolean,
                                   current: Int? = null, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val all = played + undone
    val text = buildAnnotatedString {
        moveRows(all.size, firstMoveNumber, whiteFirst).forEachIndexed { r, (number, white, black) ->
            if (r > 0) append('\n')
            append("$number.".padEnd(5))
            listOf(white, black).forEachIndexed { i, ply ->
                val move = ply?.let { all[it] } ?: if (i == 0) "…" else ""
                val style = when {
                    ply == null -> SpanStyle()
                    ply >= played.size -> SpanStyle(color = palette.muted, fontStyle = FontStyle.Italic)
                    ply + 1 == (current ?: played.size) -> SpanStyle(fontWeight = FontWeight.Bold)
                    else -> SpanStyle()
                }
                withStyle(style) { append(if (i == 0) move.padEnd(9) else move) }
            }
        }
    }
    SelectionContainer(modifier) { Text(text, fontFamily = FontFamily.Monospace, fontSize = 15.sp, lineHeight = 24.sp) }
}
