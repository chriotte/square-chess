package com.dataespresso.squarechess

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.github.bhlangonijr.chesslib.Piece

/* Small pieces shared by the screens: headers, list options, cards, pieces. */

@Composable internal fun GameHeader(slim: Boolean = false, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val view = LocalView.current
    // Reading Compose's inset also triggers recomposition after inset/rotation changes.
    val topInset = WindowInsets.displayCutout.getTop(density)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val topCutouts = (if (Build.VERSION.SDK_INT >= 28) view.rootWindowInsets?.displayCutout?.boundingRects.orEmpty() else emptyList())
            .filter { it.top <= 0 && it.bottom > 0 }
        // A camera hole that reaches the middle band is central. Some phones report only part of
        // the hole: a CMF Phone 2 Pro reports Rect(454, 0 - 540, 126), ending exactly at the centre.
        val centreBand = widthPx * 0.1f
        val centralCutout = topCutouts.any { it.right >= widthPx / 2 - centreBand && it.left <= widthPx / 2 + centreBand }
        val unavailableBounds = topInset > 0 && topCutouts.isEmpty()
        val topPadding = if (centralCutout || unavailableBounds) with(density) { topInset.toDp() } else 0.dp
        val leftEdge = topCutouts.filter { it.right <= widthPx / 2 }.maxOfOrNull { it.right } ?: 0
        val rightEdge = topCutouts.filter { it.left >= widthPx / 2 }.minOfOrNull { it.left }
        val leftPadding = if (topPadding > 0.dp) 12.dp else with(density) { leftEdge.toDp() } + 12.dp
        val rightPadding = if (topPadding > 0.dp || rightEdge == null) 12.dp
            else with(density) { (widthPx - rightEdge).toDp() } + 12.dp
        val minHeight = if (slim) SLIM_GAME_HEADER_HEIGHT else GAME_HEADER_HEIGHT
        val rowHeight = if (topPadding > 0.dp) minHeight
            // A slim header (square screens) ends right below a corner camera (Titan 2: 65 dp), so the board gets every dp.
            else maxOf(minHeight, with(density) { topInset.toDp() } + if (slim) 0.dp else 4.dp)
        Row(
            Modifier.fillMaxWidth().padding(top = topPadding).heightIn(min=rowHeight)
                .padding(start = leftPadding, end = rightPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
        }
    }
}

@Composable internal fun LandingOption(title: String, subtitle: String? = null, onClick: () -> Unit) {
    val palette=LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette)
            .clickable(role=Role.Button,onClick=onClick)
            .heightIn(min=64.dp).padding(horizontal=20.dp,vertical=14.dp),
        verticalAlignment=Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title,fontSize=18.sp,fontWeight=FontWeight.Medium)
            subtitle?.let { Text(it,fontSize=13.sp,color=LocalPalette.current.muted) }
        }
        Spacer(Modifier.width(12.dp))
        Text("›",color=palette.accent,fontSize=24.sp)
    }
}

/** Pages of text and lists: full width on phones, at most 760 dp and centred on tablets, so lines stay readable. */
internal fun Modifier.pageWidth(): Modifier =
    fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max=760.dp).fillMaxWidth()

/** A card: filled in the standard colours, outlined on e-ink where fills disappear. */
internal fun Modifier.card(palette: Palette): Modifier =
    background(palette.card).then(if(palette.eink) Modifier.border(1.5.dp,palette.text,RoundedCornerShape(12.dp)) else Modifier)

@Composable internal fun MenuSection(title: String) {
    Text(title.uppercase(),fontSize=11.sp,letterSpacing=1.sp,color=LocalPalette.current.muted,
        modifier=Modifier.padding(start=12.dp,top=10.dp,bottom=2.dp).semantics { heading() })
}

/** A check box with a title and a short explanation, as used in the new-game dialog. */
@Composable internal fun OptionCheckbox(checked: Boolean, onChange: (Boolean)->Unit, title: String, help: String) {
    Row(Modifier.fillMaxWidth().padding(top=8.dp).clip(RoundedCornerShape(8.dp))
        .toggleable(value=checked,role=Role.Checkbox,onValueChange=onChange)
        .padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
        Checkbox(checked=checked,onCheckedChange=null)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title)
            Text(help,fontSize=12.sp,color=LocalPalette.current.muted)
        }
    }
}

/** Above the move list: the opening, and each side's mistakes when the game was evaluated. */
@Composable internal fun MoveListSummary(s: GameUi) {
    val table=Openings.table
    val opening=remember(table,s.position) { table?.let { openingAt(it,s.position.initialFen,s.position.moves) } }
    opening?.let { Text(stringResource(R.string.opening_line,it.eco,it.name),fontWeight=FontWeight.Medium,modifier=Modifier.padding(4.dp)) }
    if(s.evaluationOn() && s.position.moves.isNotEmpty()) {
        val (white,black)=remember(s.evals,s.position) { qualitySummary(s.evals,s.position.initialFen,s.position.moves) }
        Text(stringResource(R.string.mistakes_white,white.inaccuracies,white.mistakes,white.blunders),fontSize=13.sp,modifier=Modifier.padding(horizontal=4.dp))
        Text(stringResource(R.string.mistakes_black,black.inaccuracies,black.mistakes,black.blunders),fontSize=13.sp,modifier=Modifier.padding(horizontal=4.dp))
    }
    if(opening!=null || s.evaluationOn()) HorizontalDivider(Modifier.padding(vertical=4.dp))
}

@androidx.annotation.StringRes internal fun entryErrorText(error: EntryError): Int = when(error) {
    EntryError.POSITION_CHANGED -> R.string.entry_position_changed
    EntryError.ILLEGAL -> R.string.entry_illegal
    EntryError.CLOCK_PAUSED -> R.string.entry_clock_paused
    EntryError.TIME_EXPIRED -> R.string.entry_time_expired
}

/** Clock preset labels are data ("3+2"); only "Untimed" is a word. */
@Composable internal fun presetText(label: String): String =
    if(label=="Untimed") stringResource(R.string.untimed) else label

/** The piece set the board and other game screens use, provided from the settings near the theme. */
val LocalPieceSet = androidx.compose.runtime.staticCompositionLocalOf { PieceSet.CHESSNUT }

/** A game piece in the chosen set (the e-ink version on e-ink). The buddies' own pets stay Chessnut. */
@Composable fun piecePainter(piece: Piece): androidx.compose.ui.graphics.painter.Painter =
    painterResource(pieceDrawable(piece, LocalPieceSet.current, LocalPalette.current.eink))

fun pieceDrawable(piece: Piece, set: PieceSet, eink: Boolean): Int = when (set) {
    PieceSet.CHESSNUT -> pieceDrawable(piece)
    PieceSet.BUDDY -> buddyDrawable(piece, eink)
    PieceSet.FOOD -> foodDrawable(piece, eink)
}


/** The Chessnut picture of [piece]; also used inside the buddy art (pets, the thinking knight). */
internal fun pieceDrawable(piece: Piece): Int = when (piece) {
    Piece.WHITE_KING -> R.drawable.piece_wk
    Piece.WHITE_QUEEN -> R.drawable.piece_wq
    Piece.WHITE_ROOK -> R.drawable.piece_wr
    Piece.WHITE_BISHOP -> R.drawable.piece_wb
    Piece.WHITE_KNIGHT -> R.drawable.piece_wn
    Piece.WHITE_PAWN -> R.drawable.piece_wp
    Piece.BLACK_KING -> R.drawable.piece_bk
    Piece.BLACK_QUEEN -> R.drawable.piece_bq
    Piece.BLACK_ROOK -> R.drawable.piece_br
    Piece.BLACK_BISHOP -> R.drawable.piece_bb
    Piece.BLACK_KNIGHT -> R.drawable.piece_bn
    Piece.BLACK_PAWN -> R.drawable.piece_bp
    else -> R.drawable.piece_wp
}
