package com.dataespresso.squarechess

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.bhlangonijr.chesslib.Piece

/** What Home can do; the activity fills these in. */
class HomeActions(
    val onContinue: () -> Unit, val onComputer: () -> Unit, val onPuzzles: () -> Unit, val onTwoPlayers: () -> Unit,
    val onRecord: () -> Unit, val onSetUp: () -> Unit, val onClock: () -> Unit,
    val onHistory: () -> Unit, val onSettings: () -> Unit, val onHelp: () -> Unit, val onClose: () -> Unit,
    val onBuddy: () -> Unit, val onOpenGame: (SavedGame) -> Unit, val onPlayers: () -> Unit = {},
    /** Games kept with Save for later, and a long press to delete one. */
    val saved: List<SavedGame> = emptyList(), val onDeleteSaved: (SavedGame) -> Unit = {},
    /** The player's club on the website (Play Store app, signed in): a tile beside Puzzles that opens its page. */
    val club: ClubLink? = null, val onClub: () -> Unit = {},
    /** Friends and online games (Play Store app): a tile under the first row, with how many games wait for you. */
    val online: Boolean = false, val onlineWaiting: Int = 0, val onOnline: () -> Unit = {},
    /** Switches straight to another player on this device, from the button at the top. */
    val onSwitchPlayer: (String) -> Unit = {},
    /** A newer version on squarechess.org, for an install from the website (WebsiteUpdate.kt). */
    val update: WebsiteRelease? = null
)

/**
 * Home on colour screens: the current game first, the four main ways to play as tiles, the two
 * occasional ones as small buttons, and recent games as a row of small boards. Wide screens
 * (tablets) get two columns. E-ink keeps the plain list of [EinkHome], which suits e-paper.
 * Every label is the same as in the list, so finding an option by its name works in both.
 */
@Composable fun TileHome(game: SavedGame?, settings: AppSettings, earned: Set<Sticker>, allRecent: List<SavedGame>, actions: HomeActions) {
    // The game on the Continue card is not repeated under Recent games.
    val recent = allRecent.filter { it.id != game?.id }
    val palette = LocalPalette.current
    val drawn = LocalWorld.current != World.CLASSIC
    val onCard = if (drawn) Modifier.clip(RoundedCornerShape(12.dp)).background(palette.card) else Modifier
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // Two columns only when the second has something in it: the buddy or recent games.
        val wide = maxWidth >= 900.dp && (settings.showPlayroom || recent.isNotEmpty())
        Column(Modifier.fillMaxHeight().widthIn(max = if (wide) 1100.dp else 640.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 20.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.then(onCard).then(if (drawn) Modifier.padding(6.dp) else Modifier), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ic_square_chess), contentDescription = null, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.app_name_title), color = palette.text, fontSize = 23.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    PlayerButton(actions.onSwitchPlayer, actions.onPlayers)
                    TextButton(onClick = actions.onClose) { Text(stringResource(R.string.close_app)) }
                }
                actions.update?.let { UpdateNotice(it) }
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(14.dp)) { PlayColumn(game, settings, actions) }
                    Column(Modifier.weight(0.85f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (settings.showPlayroom) HomeBuddyCard(settings, earned, actions.onBuddy)
                        RecentGamesList(actions.saved, settings, actions.onOpenGame, null, R.string.saved_for_later, actions.onDeleteSaved)
                        RecentGamesList(recent, settings, onOpen = actions.onOpenGame, onAll = actions.onHistory)
                    }
                } else {
                    if (settings.showPlayroom) HomeBuddyCard(settings, earned, actions.onBuddy)
                    PlayColumn(game, settings, actions)
                    RecentGamesList(actions.saved, settings, actions.onOpenGame, null, R.string.saved_for_later, actions.onDeleteSaved)
                    RecentGamesRow(recent, settings, actions.onOpenGame, actions.onHistory)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp).then(onCard), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = actions.onHistory) { Text(stringResource(R.string.game_history)) }
                TextButton(onClick = actions.onSettings) { Text(stringResource(R.string.settings_title)) }
                TextButton(onClick = actions.onHelp) { Text(stringResource(R.string.help_title)) }
            }
        }
    }
}

/**
 * The current game, then four tiles (computer, puzzles, a friend, clubs or setting up a position),
 * then the occasional tools in one row of small buttons.
 */
@Composable private fun PlayColumn(game: SavedGame?, settings: AppSettings, actions: HomeActions) {
    var choosingFriend by remember { mutableStateOf(false) }
    if (game != null) ContinueCard(game, settings, actions.onContinue)
    // The four tiles share one height, the tallest one's: a title on two lines (a large font, a
    // long language) no longer makes one tile taller than its neighbours.
    val club = actions.club
    TileGrid(12.dp) {
        // One accent block at a time: the game to continue, or else the computer tile.
        HomeTile(stringResource(R.string.play_against_computer), stringResource(R.string.tile_computer_sub), primary = game == null,
            modifier = Modifier, onClick = actions.onComputer) { PieceIcon(Piece.BLACK_KNIGHT) }
        HomeTile(stringResource(R.string.puzzles), stringResource(R.string.puzzles_subtitle),
            modifier = Modifier, onClick = actions.onPuzzles) { PuzzleIcon() }
        // Play a friend covers both ways (this device or online) where there is online play; the open-source app shares one board.
        if (actions.online) HomeTile(stringResource(R.string.web_on_play_friend),
            if (actions.onlineWaiting > 0) stringResource(R.string.online_needs_you, actions.onlineWaiting) else stringResource(R.string.home_friend_sub),
            modifier = Modifier, primary = game != null && actions.onlineWaiting > 0, onClick = { choosingFriend = true }) {
            Row { PieceIcon(Piece.WHITE_PAWN, 30.dp); PieceIcon(Piece.BLACK_PAWN, 30.dp) }
        } else HomeTile(stringResource(R.string.over_the_board), stringResource(R.string.tile_two_players_sub),
            modifier = Modifier, onClick = actions.onTwoPlayers) {
            Row { PieceIcon(Piece.WHITE_PAWN, 30.dp); PieceIcon(Piece.BLACK_PAWN, 30.dp) }
        }
        // Clubs always have a place in the Play Store app: the player's club, or a way to join or run one.
        if (actions.online) HomeTile(
            when { club == null -> stringResource(R.string.web_clubs_title); club.count > 1 -> stringResource(R.string.club_tile_several); else -> club.name },
            if (club == null) stringResource(R.string.home_clubs_sub) else club.club ?: stringResource(R.string.club_tile_sub),
            modifier = Modifier, onClick = actions.onClub) {
            Row { PieceIcon(Piece.WHITE_PAWN, 26.dp); PieceIcon(Piece.WHITE_KING, 26.dp); PieceIcon(Piece.WHITE_PAWN, 26.dp) }
        } else HomeTile(stringResource(R.string.editor_title), stringResource(R.string.tile_setup_sub),
            modifier = Modifier, onClick = actions.onSetUp) { PieceIcon(Piece.WHITE_ROOK) }
    }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (actions.online) ToolTile(stringResource(R.string.editor_title), Modifier.weight(1f).fillMaxHeight(), actions.onSetUp) { PieceIcon(Piece.WHITE_ROOK, 26.dp) }
        ToolTile(stringResource(R.string.record_physical_game), Modifier.weight(1f).fillMaxHeight(), actions.onRecord) { PieceIcon(Piece.BLACK_BISHOP, 26.dp) }
        ToolTile(stringResource(R.string.chess_clock), Modifier.weight(1f).fillMaxHeight(), actions.onClock) { ClockIcon() }
    }
    if (choosingFriend) FriendChooser(actions.onlineWaiting, onDismiss = { choosingFriend = false },
        onHere = { choosingFriend = false; actions.onTwoPlayers() }, onOnline = { choosingFriend = false; actions.onOnline() })
}

/** Play a friend: on this device (one shared board) or online. */
@Composable private fun FriendChooser(waiting: Int, onDismiss: () -> Unit, onHere: () -> Unit, onOnline: () -> Unit) {
    val palette = LocalPalette.current
    AlertDialog(onDismissRequest = onDismiss, confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.web_on_play_friend)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FriendOption(stringResource(R.string.over_the_board), stringResource(R.string.tile_two_players_sub), onHere) {
                    Row { PieceIcon(Piece.WHITE_PAWN, 26.dp); PieceIcon(Piece.BLACK_PAWN, 26.dp) }
                }
                FriendOption(stringResource(R.string.home_online),
                    if (waiting > 0) stringResource(R.string.online_needs_you, waiting) else stringResource(R.string.home_online_sub), onOnline,
                    highlight = waiting > 0) {
                    Row { PieceIcon(Piece.WHITE_KNIGHT, 26.dp); PieceIcon(Piece.BLACK_KNIGHT, 26.dp) }
                }
            }
        }, containerColor = palette.background)
}

@Composable private fun FriendOption(title: String, subtitle: String, onClick: () -> Unit, highlight: Boolean = false, icon: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).card(palette)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically) {
        icon()
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = if (highlight) palette.accent else palette.muted, fontSize = 13.sp, lineHeight = 16.sp)
        }
    }
}

/** An occasional tool: its icon above its name, three to a row. */
@Composable private fun ToolTile(title: String, modifier: Modifier, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Column(
        modifier.heightIn(min = 84.dp).clip(RoundedCornerShape(14.dp)).card(palette).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) { icon() }
        Text(title, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** The game in progress (or the last one) with its position, so it is one tap away. */
@Composable private fun ContinueCard(game: SavedGame, settings: AppSettings, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val title = stringResource(if (game.result == "*") R.string.continue_game else R.string.view_last_game)
    val who = when (game.mode) {
        GameMode.COMPUTER.name -> levelLabel(game.level)
        GameMode.PHYSICAL_BOARD_RECORDING.name -> stringResource(R.string.mode_recorded)
        GameMode.ONLINE.name -> stringResource(R.string.web_mode_online)
        else -> stringResource(R.string.mode_over_board)
    }
    val plies = game.moves.split(' ').count { it.isNotBlank() }
    val moves = pluralStringResource(R.plurals.history_moves, (plies + 1) / 2, (plies + 1) / 2)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.accent)
            .clickable(role = Role.Button, onClick = onClick).padding(10.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        MiniBoard(game, settings, Modifier.size(64.dp).clip(RoundedCornerShape(6.dp)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = palette.onAccent, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Text("$who · $moves", color = palette.onAccent.copy(alpha = 0.8f), fontSize = 13.sp)
        }
        Text("›", color = palette.onAccent, fontSize = 26.sp, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

/** A main way to play: an icon, its name and one short line. */
@Composable private fun HomeTile(title: String, subtitle: String, modifier: Modifier, primary: Boolean = false,
                                 onClick: () -> Unit, icon: @Composable () -> Unit) {
    val palette = LocalPalette.current
    val text = if (primary) palette.onAccent else palette.text
    Column(
        modifier.heightIn(min = 124.dp).clip(RoundedCornerShape(16.dp))
            .then(if (primary) Modifier.background(palette.accent.copy(alpha = 0.92f)) else Modifier.card(palette))
            .clickable(role = Role.Button, onClick = onClick).padding(14.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.height(40.dp), contentAlignment = Alignment.CenterStart) { icon() }
        Text(title, color = text, fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = if (primary) text.copy(alpha = 0.8f) else palette.muted, fontSize = 12.sp, lineHeight = 15.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Tiles two to a row, all as tall as the tallest, with [spacing] between them. The height is
 * measured at the column's width, so it follows the font size and the language.
 */
@Composable private fun TileGrid(spacing: Dp, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val width = ((constraints.maxWidth - gap) / 2).coerceAtLeast(0)
        val height = measurables.maxOfOrNull { it.maxIntrinsicHeight(width) } ?: 0
        val placeables = measurables.map { it.measure(Constraints.fixed(width, height)) }
        val rows = (placeables.size + 1) / 2
        layout(constraints.maxWidth, (rows * height + (rows - 1) * gap).coerceAtLeast(0)) {
            placeables.forEachIndexed { i, p -> p.place((i % 2) * (width + gap), (i / 2) * (height + gap)) }
        }
    }
}

/** An occasional option: an icon and its name on one line. */
@Composable private fun SmallTile(title: String, modifier: Modifier, onClick: () -> Unit, subtitle: String? = null, icon: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).card(palette).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, fontSize = 11.sp, lineHeight = 13.sp, color = palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** A piece as an icon; black pieces turn white on dark cards so they stay visible. */
@Composable private fun PieceIcon(piece: Piece, size: androidx.compose.ui.unit.Dp = 38.dp) {
    val palette = LocalPalette.current
    val dark = palette.card.compositeOver(palette.background).luminance() < 0.3f
    val shown = if (dark && piece.pieceSide == com.github.bhlangonijr.chesslib.Side.BLACK && piece != Piece.BLACK_PAWN)
        Piece.make(com.github.bhlangonijr.chesslib.Side.WHITE, piece.pieceType) else piece
    Image(piecePainter(shown), contentDescription = null, modifier = Modifier.size(size))
}

/** A puzzle piece outline round a small knight: the tactics trainer. */
@Composable private fun PuzzleIcon() {
    val palette = LocalPalette.current
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(40.dp)) {
            val s = size.minDimension
            drawRoundRect(palette.accent.copy(alpha = 0.25f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.2f))
            drawCircle(palette.accent.copy(alpha = 0.25f), s * 0.14f, Offset(s * 0.5f, 0f))
            drawCircle(palette.accent.copy(alpha = 0.25f), s * 0.14f, Offset(s, s * 0.5f))
        }
        PieceIcon(Piece.BLACK_QUEEN, 28.dp)
    }
}

/** A round clock face with two hands. */
@Composable private fun ClockIcon() {
    val color = LocalPalette.current.text
    Canvas(Modifier.size(28.dp)) {
        val r = size.minDimension / 2f
        drawCircle(color, r - 2.dp.toPx(), style = Stroke(2.5.dp.toPx()))
        drawLine(color, center, Offset(center.x, center.y - r * 0.55f), 2.5.dp.toPx(), StrokeCap.Round)
        drawLine(color, center, Offset(center.x + r * 0.4f, center.y + r * 0.1f), 2.5.dp.toPx(), StrokeCap.Round)
    }
}

/** Recent games as a sideways row of small boards; the last card opens the whole history. */
@Composable private fun RecentGamesRow(games: List<SavedGame>, prefs: AppSettings, onOpen: (SavedGame) -> Unit, onAll: () -> Unit) {
    if (games.isEmpty()) return
    val palette = LocalPalette.current
    val drawn = LocalWorld.current != World.CLASSIC
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.recent_games).uppercase(), fontSize = 11.sp, letterSpacing = 1.sp,
            color = if (drawn) palette.text else palette.muted, fontWeight = FontWeight.Medium,
            modifier = Modifier.semantics { heading() }.then(
                if (drawn) Modifier.clip(RoundedCornerShape(6.dp)).background(palette.card).padding(horizontal = 8.dp, vertical = 3.dp)
                else Modifier.padding(start = 4.dp)))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            games.forEach { game -> RecentGameTile(game, prefs) { onOpen(game) } }
            Box(
                Modifier.size(width = 104.dp, height = 158.dp).clip(RoundedCornerShape(12.dp)).card(palette)
                    .clickable(role = Role.Button, onClick = onAll),
                contentAlignment = Alignment.Center
            ) { Text(stringResource(R.string.recent_all_games), color = palette.accent, fontWeight = FontWeight.Medium) }
        }
    }
}

@Composable private fun RecentGameTile(game: SavedGame, prefs: AppSettings, onOpen: () -> Unit) {
    val palette = LocalPalette.current
    val computer = game.mode == GameMode.COMPUTER.name
    val result = stringResource(when {
        game.result == "*" -> R.string.game_in_progress
        game.result == "1/2-1/2" -> R.string.draw
        computer && ((game.result == "1-0") == game.humanWhite) -> R.string.you_won
        computer -> R.string.you_lost
        game.result == "1-0" -> R.string.white_wins
        else -> R.string.black_wins
    })
    val who = when (game.mode) {
        GameMode.COMPUTER.name -> levelLabel(game.level)
        GameMode.PHYSICAL_BOARD_RECORDING.name -> stringResource(R.string.mode_recorded)
        GameMode.ONLINE.name -> stringResource(R.string.web_mode_online)
        else -> stringResource(R.string.mode_over_board)
    }
    Column(
        Modifier.width(118.dp).height(158.dp).clip(RoundedCornerShape(12.dp)).card(palette)
            .clickable(role = Role.Button, onClick = onOpen).padding(7.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        MiniBoard(game, prefs, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(4.dp)))
        Text("$result · $who", fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(historyDate(game.updated), fontSize = 10.sp, color = palette.muted, maxLines = 1)
    }
}


/**
 * Home on e-ink: a plain list, which suits e-paper. It does the same as [TileHome] with the same
 * [actions] and labels, so an option is found by the same name in both.
 */
@Composable fun EinkHome(game: SavedGame?, settings: AppSettings, earned: Set<Sticker>, recent: List<SavedGame>, actions: HomeActions) {
    val palette = LocalPalette.current
    val world = LocalWorld.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxHeight().widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 24.dp)) {
            // On a drawn world the header and footer sit on cards, so their text never lies on the picture.
            val onCard = if (world != World.CLASSIC) Modifier.clip(RoundedCornerShape(12.dp)).background(palette.card) else Modifier
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 24.dp, bottom = 12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.padding(bottom = 12.dp).then(onCard).then(if (world != World.CLASSIC) Modifier.padding(6.dp) else Modifier),
                        verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_square_chess), contentDescription = null,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.app_name_title), color = palette.text, fontSize = 24.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f))
                        // For e-ink devices with the navigation bar hidden; a game is already saved on Home.
                        PlayerButton(actions.onSwitchPlayer, actions.onPlayers)
                        TextButton(onClick = actions.onClose) { Text(stringResource(R.string.close_app)) }
                    }
                    actions.update?.let { UpdateNotice(it) }
                    if (settings.showPlayroom) HomeBuddyCard(settings, earned, actions.onBuddy)
                    if (game != null) Button(
                        onClick = actions.onContinue,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
                    ) { Text(stringResource(if (game.result == "*") R.string.continue_game else R.string.view_last_game), fontSize = 17.sp) }
                    LandingOption(stringResource(R.string.play_against_computer), onClick = actions.onComputer)
                    LandingOption(stringResource(R.string.puzzles), stringResource(R.string.puzzles_subtitle), actions.onPuzzles)
                    actions.club?.let { club ->
                        LandingOption(if (club.count > 1) stringResource(R.string.club_tile_several) else club.name,
                            club.club ?: stringResource(R.string.club_tile_sub), actions.onClub)
                    }
                    if (actions.online) LandingOption(stringResource(R.string.web_on_play_friend),
                        if (actions.onlineWaiting > 0) stringResource(R.string.online_needs_you, actions.onlineWaiting)
                        else stringResource(R.string.web_on_play_friend_sub), actions.onOnline)
                    LandingOption(stringResource(R.string.over_the_board), onClick = actions.onTwoPlayers)
                    LandingOption(stringResource(R.string.record_physical_game), onClick = actions.onRecord)
                    LandingOption(stringResource(R.string.editor_title), stringResource(R.string.editor_subtitle), actions.onSetUp)
                    LandingOption(stringResource(R.string.chess_clock), stringResource(R.string.chess_clock_subtitle), actions.onClock)
                }
                // Below the menu, so the first screen looks as before; scroll down to reach it.
                Spacer(Modifier.height(24.dp))
                RecentGamesList(actions.saved, settings, actions.onOpenGame, null, R.string.saved_for_later, actions.onDeleteSaved)
                Spacer(Modifier.height(12.dp))
                RecentGamesList(recent, settings, onOpen = actions.onOpenGame, onAll = actions.onHistory)
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp).then(onCard), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = actions.onHistory) { Text(stringResource(R.string.game_history)) }
                TextButton(onClick = actions.onSettings) { Text(stringResource(R.string.settings_title)) }
                TextButton(onClick = actions.onHelp) { Text(stringResource(R.string.help_title)) }
            }
        }
    }
}
