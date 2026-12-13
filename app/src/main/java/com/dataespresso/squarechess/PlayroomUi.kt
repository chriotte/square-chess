package com.dataespresso.squarechess

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Square

/** The name the player gave their buddy (only they see it), or the buddy's own name. */
@Composable fun buddyShownName(settings: AppSettings): String = settings.buddyName.trim().ifEmpty { stringResource(settings.buddy.label) }

/** The buddy on Home: its hello, and the sticker count or a new sticker. Opens the buddy screen. */
@Composable fun HomeBuddyCard(settings: AppSettings, earned: Set<Sticker>, onOpen: () -> Unit) {
    val palette = LocalPalette.current
    val unseen = (earned - settings.seenStickers).minByOrNull { it.ordinal }
    val line = stringResource(buddyLine(settings.buddy, BuddyMoment.HOME))
    val detail = unseen?.let { stringResource(R.string.sticker_new, stringResource(it.label)) }
        ?: stringResource(R.string.sticker_count, earned.size, Sticker.entries.size)
    val name = buddyShownName(settings)
    val openLabel = stringResource(R.string.buddy_open)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette)
            .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onOpen)
            .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        BuddyFigure(settings.buddy, settings.outfit.allowed(settings.wearable(earned)), BuddyPose.WAVE, Modifier.size(64.dp, 84.dp), mono = palette.eink,
            description = name, trigger = detail)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(line, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(detail, fontSize = 12.sp, color = palette.muted, fontWeight = if (unseen != null) FontWeight.Bold else FontWeight.Normal)
        }
        Text("›", color = palette.accent, fontSize = 24.sp)
    }
}

/** Where a speech bubble's tail points: at a buddy to its left, or at one below it. */
enum class BubbleTail { LEFT, BOTTOM }

/**
 * The buddy's reaction to a puzzle move or a game. The buddy stands on the screen itself and
 * speaks in a bubble, so it belongs to the board screen instead of sitting in a box. [large]
 * puts a bigger buddy under its bubble, for the space beside a board on tablets. Read on request,
 * not as a live region: the header and the move announcements already speak.
 */
@Composable fun BuddyReaction(settings: AppSettings, earned: Set<Sticker>, moment: BuddyMoment, modifier: Modifier = Modifier,
                              extra: String? = null, large: Boolean = false, text: String? = null,
                              bubbleColor: Color = LocalPalette.current.card, maxHeight: Dp? = null) {
    val palette = LocalPalette.current
    val line = text ?: stringResource(buddyLine(settings.buddy, moment))
    val name = buddyShownName(settings)
    val outfit = settings.outfit.allowed(settings.wearable(earned))
    val pose = buddyPose(settings.buddy, moment)
    val semantics = Modifier.clearAndSetSemantics { contentDescription = listOfNotNull("$name: $line", extra).joinToString(". ") }
    if (large) Column(modifier.then(semantics), horizontalAlignment = Alignment.CenterHorizontally) {
        SpeechBubble(line, extra, BubbleTail.BOTTOM, bubbleColor, Modifier.fillMaxWidth(), large = true)
        // Width first, then the height left under the bubble, so the figure never runs off the screen.
        val figureHeight = maxHeight?.let { (it - 90.dp).coerceIn(80.dp, 221.dp) } ?: 221.dp
        WorldStage(Modifier.widthIn(max = 170.dp).fillMaxWidth().aspectRatio(100f / 130f).heightIn(max = figureHeight)) {
            BuddyFigure(settings.buddy, outfit, pose, it, mono = palette.eink, trigger = line, tapToReplay = true)
        }
    } else Row(modifier.then(semantics), verticalAlignment = Alignment.CenterVertically) {
        WorldStage(Modifier.size(84.dp, 108.dp)) { BuddyFigure(settings.buddy, outfit, pose, it, mono = palette.eink, trigger = line, tapToReplay = true) }
        SpeechBubble(line, extra, BubbleTail.LEFT, bubbleColor, Modifier.weight(1f, fill = false), large = false)
    }
}

/** The frame round a world's stage: wood, bamboo, a brass porthole, a steel porthole. */
private fun stageFrame(world: World): Color = when (world) {
    World.FOREST -> Color(0xFF7A5531)
    World.JUNGLE -> Color(0xFFA88B3E)
    World.OCEAN -> Color(0xFFB8893A)
    World.SPACE -> Color(0xFF9AA3C7)
    World.CLASSIC -> Color.Transparent
}

/**
 * In a world, the buddy stands in a small framed scene of that world; in Classic and on e-ink it
 * stands on the screen as before. [content] gets the modifier for the figure inside the frame.
 */
@Composable fun WorldStage(modifier: Modifier, content: @Composable (Modifier) -> Unit) {
    val world = LocalWorld.current
    if (world == World.CLASSIC || LocalPalette.current.eink) { content(modifier); return }
    val round = if (world == World.OCEAN || world == World.SPACE) 28.dp else 16.dp
    val shape = RoundedCornerShape(round)
    BoxWithConstraints(modifier.clip(shape).border(3.dp, stageFrame(world), shape)) {
        val unit = with(LocalDensity.current) { maxWidth.toPx() } / 120f
        WorldBackground(world, Modifier.fillMaxSize(), unit = unit)
        content(Modifier.fillMaxSize().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp))
    }
}

/**
 * Words in a bubble with a tail. It pops in a little when the words change, except on e-paper,
 * where every animation frame would be a screen refresh.
 */
@Composable fun SpeechBubble(text: String, extra: String?, tail: BubbleTail, color: Color, modifier: Modifier = Modifier, large: Boolean = false) {
    val palette = LocalPalette.current
    val eink = palette.eink
    val scale = remember { Animatable(1f) }
    val animate = !eink && animationsOn()
    LaunchedEffect(text) {
        if (animate) { scale.snapTo(0.82f); scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 380f)) }
    }
    val fill = if (eink) Color.White else color
    // Outlined like the buddy's frame, so bubble and buddy read as one: the world's frame colour,
    // the accent in Classic, black on e-ink.
    val world = LocalWorld.current
    val outline = when {
        eink -> Color.Black
        world == World.CLASSIC -> palette.accent
        else -> stageFrame(world)
    }
    val tailSize = 10.dp
    Column(
        modifier
            .graphicsLayer {
                scaleX = scale.value; scaleY = scale.value
                transformOrigin = if (tail == BubbleTail.LEFT) TransformOrigin(0f, 0.5f) else TransformOrigin(0.5f, 1f)
            }
            .drawBehind {
                val t = tailSize.toPx(); val r = 14.dp.toPx()
                val body = if (tail == BubbleTail.LEFT) Rect(t, 0f, size.width, size.height) else Rect(0f, 0f, size.width, size.height - t)
                val bubble = Path().apply { addRoundRect(RoundRect(body, CornerRadius(r, r))) }
                val point = Path().apply {
                    if (tail == BubbleTail.LEFT) { moveTo(t + 1f, size.height / 2 - t * 0.8f); lineTo(0f, size.height / 2); lineTo(t + 1f, size.height / 2 + t * 0.8f) }
                    else { moveTo(size.width / 2 - t, size.height - t - 1f); lineTo(size.width / 2, size.height); lineTo(size.width / 2 + t, size.height - t - 1f) }
                    close()
                }
                val shape = Path.combine(PathOperation.Union, bubble, point)
                drawPath(shape, fill)
                drawPath(shape, outline, style = Stroke(if (eink) 1.5.dp.toPx() else 2.5.dp.toPx(), join = StrokeJoin.Round))
            }
            .padding(
                start = if (tail == BubbleTail.LEFT) tailSize + 12.dp else 14.dp, end = 14.dp,
                top = 10.dp, bottom = if (tail == BubbleTail.BOTTOM) tailSize + 10.dp else 10.dp
            ),
        horizontalAlignment = if (large) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Text(text, fontSize = if (large) 17.sp else 15.sp, fontWeight = FontWeight.Medium, color = palette.text,
            textAlign = if (large) TextAlign.Center else TextAlign.Start)
        extra?.let { Text(it, fontSize = if (large) 13.sp else 12.sp, color = palette.muted, fontWeight = FontWeight.Bold,
            textAlign = if (large) TextAlign.Center else TextAlign.Start) }
    }
}

/** False when the phone's animations are turned off (Developer options or accessibility). */
@Composable fun animationsOn(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context) {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

/**
 * Recently played games under the Home menu, each with its position, result and date. Tapping
 * one opens it, as in Game history; the last row opens the whole history.
 */
@Composable fun RecentGamesList(games: List<SavedGame>, prefs: AppSettings, onOpen: (SavedGame) -> Unit, onAll: (() -> Unit)?,
                                @StringRes title: Int = R.string.recent_games, onDelete: ((SavedGame) -> Unit)? = null) {
    if (games.isEmpty()) return
    val palette = LocalPalette.current
    val drawn = LocalWorld.current != World.CLASSIC
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title).uppercase(), fontSize = 11.sp, letterSpacing = 1.sp,
            color = if (drawn) palette.text else palette.muted, fontWeight = FontWeight.Medium,
            modifier = Modifier.semantics { heading() }.then(
                if (drawn) Modifier.clip(RoundedCornerShape(6.dp)).background(palette.card).padding(horizontal = 8.dp, vertical = 3.dp)
                else Modifier.padding(start = 4.dp)))
        games.forEach { game -> RecentGameRow(game, prefs, onDelete?.let { { it(game) } }) { onOpen(game) } }
        if (onAll != null) TextButton(onClick = onAll, modifier = if (drawn) Modifier.clip(RoundedCornerShape(10.dp)).background(palette.card) else Modifier) {
            Text(stringResource(R.string.recent_all_games))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun RecentGameRow(game: SavedGame, prefs: AppSettings, onDelete: (() -> Unit)? = null, onOpen: () -> Unit) {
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
    val plies = game.moves.split(' ').count { it.isNotBlank() }
    val moves = pluralStringResource(R.plurals.history_moves, (plies + 1) / 2, (plies + 1) / 2)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette)
            .then(if (onDelete != null) Modifier.combinedClickable(role = Role.Button, onClick = onOpen, onLongClick = onDelete,
                onLongClickLabel = stringResource(R.string.delete_game_action)) else Modifier.clickable(role = Role.Button, onClick = onOpen))
            .padding(8.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        MiniBoard(game, prefs, Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val name = game.savedName
            if (name != null) {
                Text(name, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("$who · $moves", fontSize = 12.sp, color = palette.muted)
            } else {
                Text("$result · $who", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text("$moves · ${historyDate(game.updated)}", fontSize = 12.sp, color = palette.muted)
            }
        }
        Text("›", color = palette.accent, fontSize = 24.sp, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

/** The final position of [game], drawn without coordinates or input. */
@Composable fun MiniBoard(game: SavedGame, prefs: AppSettings, modifier: Modifier) {
    val pieces = remember(game.id, game.moves, game.initialFen) {
        runCatching {
            val board = ChessPosition(game.initialFen, game.moves.split(' ').filter(String::isNotBlank)).board
            Square.entries.filter { it != Square.NONE }.mapNotNull { sq -> board.getPiece(sq).takeIf { it != Piece.NONE }?.let { sq to it } }
        }.getOrDefault(emptyList())
    }
    val painters = Piece.entries.filter { it != Piece.NONE }.associateWith { piecePainter(it) }
    val palette = LocalPalette.current
    val eink = palette.eink
    val light = if (eink) Color.White else prefs.lightSquare
    val dark = if (eink) (if (prefs.einkGreySquares) EinkGreySquare else Color.White) else prefs.darkSquare
    val hatched = eink && !prefs.einkGreySquares
    val edge = if (eink) Modifier.border(1.dp, Color.Black) else Modifier
    // The final position belongs to the card's text; the board is decoration for screen readers.
    Canvas(modifier.then(edge).clearAndSetSemantics {}) {
        val cell = size.width / 8f
        val flip = game.mode == GameMode.COMPUTER.name && !game.humanWhite
        for (rank in 0..7) for (file in 0..7) {
            val col = if (flip) 7 - file else file
            val row = if (flip) rank else 7 - rank
            val isLight = (rank + file) % 2 == 1
            val topLeft = Offset(col * cell, row * cell)
            drawRect(if (isLight) light else dark, topLeft, Size(cell, cell))
            if (!isLight && hatched) clipRect(topLeft.x, topLeft.y, topLeft.x + cell, topLeft.y + cell) {
                var x = -cell
                while (x < cell) {
                    drawLine(Color.Black, Offset(topLeft.x + x, topLeft.y + cell), Offset(topLeft.x + x + cell, topLeft.y), cell * 0.06f)
                    x += cell / 3f
                }
            }
        }
        for ((sq, piece) in pieces) {
            val file = sq.file.ordinal; val rank = sq.rank.ordinal
            val col = if (flip) 7 - file else file
            val row = if (flip) rank else 7 - rank
            val painter = painters[piece] ?: continue
            translate(col * cell, row * cell) { with(painter) { draw(Size(cell, cell)) } }
        }
    }
}

/** A small preview of a world for Settings. */
@Composable fun WorldSwatch(world: World, selected: Boolean, onSelect: () -> Unit) {
    val name = stringResource(world.label)
    val description = stringResource(R.string.world_description, name) + if (selected) stringResource(R.string.selected_suffix) else ""
    Column(
        Modifier.clickable(role = Role.RadioButton, onClick = onSelect).semantics { contentDescription = description }.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(64.dp).background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(10.dp)).padding(3.dp)) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(worldPalette(world).background).clipToBounds()) {
                if (world == World.CLASSIC) Row(Modifier.fillMaxSize().padding(10.dp)) {
                    Column(Modifier.weight(1f)) { Box(Modifier.weight(1f).fillMaxWidth().background(world.light)); Box(Modifier.weight(1f).fillMaxWidth().background(world.dark)) }
                    Column(Modifier.weight(1f)) { Box(Modifier.weight(1f).fillMaxWidth().background(world.dark)); Box(Modifier.weight(1f).fillMaxWidth().background(world.light)) }
                } else WorldBackground(world, Modifier.fillMaxSize(), unit = with(LocalDensity.current) { 58.dp.toPx() } / 130f)
            }
        }
        Text(name, fontSize = 13.sp, maxLines = 2)
    }
}

/** The buddy screen's tabs: one kind of thing at a time, so the list stays short. */
private enum class BuddyTab(@StringRes val label: Int, val slots: List<Slot>) {
    BUDDY(R.string.buddy_tab_buddy, emptyList()), HATS(R.string.buddy_tab_hats, listOf(Slot.HEAD)),
    FACE(R.string.slot_face, listOf(Slot.FACE)), CLOTHES(R.string.buddy_tab_clothes, listOf(Slot.BODY, Slot.NECK, Slot.BACK)),
    HANDS(R.string.buddy_tab_hands, listOf(Slot.HAND)), PETS(R.string.buddy_tab_pets, listOf(Slot.PET)),
    COLOURS(R.string.buddy_tab_colours, emptyList())
}

/** Which part of the buddy a tile zooms in on, so a hat or a pet is big enough to see. */
private enum class TileCrop { WHOLE, HAT, FACE, PET }

/**
 * Choose the buddy and dress it. The buddy stays in sight the whole time: above the choices on a
 * phone, beside them on a wide screen. Every choice is a picture of the buddy wearing it, so it
 * can be chosen without reading. Locked items say which sticker opens them; nothing here can be
 * lost or bought. The sticker book is a page of its own.
 */
@Composable fun BuddyScreen(settings: AppSettings, earned: Set<Sticker>, onChange: (AppSettings) -> Unit, onExit: () -> Unit,
                            clubUnlockOff: Boolean = false) {
    val palette = LocalPalette.current
    val wearable = settings.wearable(earned)
    val outfit = settings.outfit.allowed(wearable)
    var tabName by rememberSaveable { mutableStateOf(BuddyTab.BUDDY.name) }
    var stickers by rememberSaveable { mutableStateOf(false) }
    // Colours mean nothing on e-ink, and only some buddies have them.
    val colours = !palette.eink && (settings.buddy.human || settings.buddy == Buddy.ROBOT)
    val tabs = BuddyTab.entries.filter { it != BuddyTab.COLOURS || colours }
    val tab = BuddyTab.valueOf(tabName).takeIf { it in tabs } ?: BuddyTab.BUDDY
    if (stickers) {
        androidx.activity.compose.BackHandler { stickers = false }
        StickerBookPage(earned) { stickers = false }
        return
    }
    val stickerButton: @Composable () -> Unit = {
        OutlinedButton(onClick = { stickers = true }, contentPadding = PaddingValues(horizontal = 14.dp)) {
            Text(stringResource(R.string.sticker_book) + " · " + "${earned.size}/${Sticker.entries.size}", fontSize = 14.sp, maxLines = 1)
        }
    }
    val choices: @Composable (Modifier, Int) -> Unit = { modifier, columns ->
        BuddyChoices(tab, settings, outfit, wearable, columns, clubUnlockOff, onChange, modifier)
    }
    val tabRow: @Composable (Boolean) -> Unit = { wrap -> BuddyTabs(tabs, tab, wrap) { tabName = it.name } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = maxWidth; val screenH = maxHeight
        val wide = screenW >= 720.dp && screenW > screenH
        if (wide) Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.width(screenW * 0.36f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onExit, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.home_back)) }
                    stickerButton()
                }
                BuddyStage(settings, outfit, Modifier.weight(1f).fillMaxWidth(), showIntro = true)
                QuickToggles(settings, outfit, wearable, onChange, Modifier.fillMaxWidth())
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.buddy_title), fontFamily = FontFamily.Serif, fontSize = 30.sp, modifier = Modifier.semantics { heading() })
                tabRow(true)
                choices(Modifier.weight(1f).fillMaxWidth(), if (screenW >= 1100.dp) 5 else 4)
            }
        } else Column(Modifier.fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 760.dp).fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onExit, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.home_back)) }
                Text(stringResource(R.string.buddy_title), fontFamily = FontFamily.Serif, fontSize = 22.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center)
                stickerButton()
            }
            Box(Modifier.fillMaxWidth().height((screenH * 0.36f).coerceIn(190.dp, 380.dp))) {
                BuddyStage(settings, outfit, Modifier.fillMaxSize(), showIntro = false)
                QuickToggles(settings, outfit, wearable, onChange, Modifier.align(Alignment.TopEnd).padding(10.dp), vertical = true)
            }
            tabRow(false)
            choices(Modifier.weight(1f).fillMaxWidth(), if (screenW >= 600.dp) 5 else 3)
        }
    }
}

/** The buddy, big, in its world: it stays put while the choices change it. */
@Composable private fun BuddyStage(settings: AppSettings, outfit: Outfit, modifier: Modifier, showIntro: Boolean) {
    val palette = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(20.dp)).card(palette).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        WorldStage(Modifier.weight(1f).fillMaxWidth()) { inner ->
            BuddyFigure(settings.buddy, outfit, BuddyPose.STAND, inner, mono = palette.eink,
                description = buddyShownName(settings), trigger = outfit, tapToReplay = true)
        }
        Text(buddyShownName(settings), fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        if (showIntro) Text(stringResource(settings.buddy.intro), fontSize = 14.sp, textAlign = TextAlign.Center, color = palette.muted)
    }
}

/** Ride and, for Magnus, his cape: pressed right by the buddy, so the change shows at once. */
@Composable private fun QuickToggles(settings: AppSettings, outfit: Outfit, wearable: Set<Sticker>, onChange: (AppSettings) -> Unit, modifier: Modifier, vertical: Boolean = false) {
    val ride = stringResource(settings.buddy.ride)
    val rideToggle: @Composable (Modifier) -> Unit = { m ->
        ToggleChip(ride, stringResource(R.string.buddy_ride, ride), outfit.ride, m) { onChange(settings.copy(outfit = outfit.copy(ride = it))) }
    }
    val capeToggle: @Composable (Modifier) -> Unit = { m ->
        ToggleChip(stringResource(R.string.buddy_cape), stringResource(R.string.buddy_cape), outfit.cape, m) { onChange(settings.copy(outfit = outfit.copy(cape = it))) }
    }
    // "Surprise me": random items from the ones that are unlocked.
    // Only when there is something unlocked to choose from.
    val canSurprise = Item.entries.any { it.unlocked(wearable) }
    val surprise: @Composable (Modifier) -> Unit = { m ->
        val label = stringResource(R.string.buddy_random)
        ToggleChip("🎲 " + label, label, false, m, role = Role.Button) { onChange(settings.copy(outfit = randomOutfit(outfit, wearable))) }
    }
    val magnus = settings.buddy == Buddy.MAGNUS
    if (vertical) Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (canSurprise) surprise(Modifier); rideToggle(Modifier); if (magnus) capeToggle(Modifier)
    } else Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (canSurprise) surprise(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            rideToggle(Modifier.weight(1f)); if (magnus) capeToggle(Modifier.weight(1f))
        }
    }
}

@Composable private fun ToggleChip(label: String, description: String, on: Boolean, modifier: Modifier, role: Role = Role.Switch, onToggle: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(22.dp)
    Box(modifier.heightIn(min = 44.dp).clip(shape)
        .background(if (on) palette.accent else palette.card)
        .border(1.5.dp, if (on) palette.accent else palette.muted.copy(alpha = 0.6f), shape)
        .toggleable(value = on, role = role, onValueChange = onToggle)
        .padding(horizontal = 14.dp, vertical = 10.dp)
        .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (on) palette.onAccent else palette.text)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun BuddyTabs(tabs: List<BuddyTab>, current: BuddyTab, wrap: Boolean, onPick: (BuddyTab) -> Unit) {
    val palette = LocalPalette.current
    val pill: @Composable (BuddyTab) -> Unit = { t ->
        val on = t == current
        val shape = RoundedCornerShape(22.dp)
        Box(Modifier.heightIn(min = 44.dp).clip(shape)
            .background(if (on) palette.accent else palette.card)
            .then(if (palette.eink || !on) Modifier.border(1.5.dp, if (on) palette.text else palette.muted.copy(alpha = 0.5f), shape) else Modifier)
            .selectable(selected = on, role = Role.Tab) { onPick(t) }
            .padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(t.label), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (on) palette.onAccent else palette.text)
        }
    }
    if (wrap) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { tabs.forEach { pill(it) } }
    else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { tabs.forEach { pill(it) } }
}

/** The choices for one tab, as a grid of pictures; the only part of the screen that scrolls. */
@Composable private fun BuddyChoices(tab: BuddyTab, settings: AppSettings, outfit: Outfit, wearable: Set<Sticker>, columns: Int,
                                     clubUnlockOff: Boolean, onChange: (AppSettings) -> Unit, modifier: Modifier) {
    val palette = LocalPalette.current
    val res = appResources()
    var explained by remember(tab) { mutableStateOf<Item?>(null) }
    val full = androidx.compose.foundation.lazy.grid.GridItemSpan(columns)
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(columns), modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        when (tab) {
            BuddyTab.BUDDY -> {
                item(span = { full }) {
                    // A name of the player's own for the buddy: kept with their account, never shown to anyone else.
                    var name by remember(settings.buddyName) { mutableStateOf(settings.buddyName) }
                    OutlinedTextField(name, { name = it.take(20); onChange(settings.copy(buddyName = name.trim())) }, singleLine = true,
                        label = { Text(stringResource(R.string.buddy_name_label)) }, placeholder = { Text(stringResource(settings.buddy.label)) },
                        supportingText = { Text(stringResource(R.string.buddy_name_help)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                items(Buddy.entries.size) { i ->
                    val buddy = Buddy.entries[i]
                    OutfitTile(stringResource(buddy.label), buddy == settings.buddy, false, TileCrop.WHOLE, buddy, outfit) {
                        onChange(settings.copy(buddy = buddy))
                    }
                }
                item(span = { full }) {
                    // A club can choose that its club accounts earn items with stickers; the switch is then theirs.
                    if (clubUnlockOff) Text(stringResource(R.string.web_unlock_club_off), fontSize = 13.sp, color = palette.muted)
                    else SettingSwitch(stringResource(R.string.unlock_all_title), stringResource(R.string.unlock_all_help), settings.unlockAll) {
                        onChange(settings.copy(unlockAll = it))
                    }
                }
            }
            BuddyTab.COLOURS -> item(span = { full }) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Little Robot's metal can be lighter or darker; it follows the same choice as skin.
                    if (settings.buddy == Buddy.ROBOT) {
                        MenuSection(stringResource(R.string.buddy_metal))
                        ColourChips(SkinTone.entries, outfit.skin, { it.label }, { it.metal }) { onChange(settings.copy(outfit = outfit.copy(skin = it))) }
                    } else {
                        // Not locked: everyone can make the buddy look like them.
                        MenuSection(stringResource(R.string.buddy_skin))
                        ColourChips(SkinTone.entries, outfit.skin, { it.label }, { it.color }) { onChange(settings.copy(outfit = outfit.copy(skin = it))) }
                        // The Evil Miner's hair is under his hard hat, and his beard is always white.
                        if (settings.buddy != Buddy.MINER) {
                            MenuSection(stringResource(R.string.buddy_hair))
                            ColourChips(HairColour.entries, outfit.hair, { it.label }, { it.color }) { onChange(settings.copy(outfit = outfit.copy(hair = it))) }
                        }
                    }
                }
            }
            else -> {
                val locked = explained?.takeIf { !it.unlocked(wearable) }
                val sticker = locked?.sticker
                // Tapping a locked item says, above the pictures, which sticker opens it and how to earn it.
                if (locked != null && sticker != null) item(span = { full }) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(12.dp)
                        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.item_locked_title, stringResource(locked.label)), fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.item_locked_need, stringResource(sticker.label), stringResource(sticker.how)), fontSize = 14.sp)
                    }
                }
                tab.slots.forEach { slot ->
                    if (tab.slots.size > 1) item(span = { full }) { MenuSection(stringResource(slot.label)) }
                    // Item pictures leave the vehicle out, so the buddy stands and the item is easy to see.
                    val crop = when (slot) { Slot.HEAD -> TileCrop.HAT; Slot.FACE -> TileCrop.FACE; Slot.PET -> TileCrop.PET; else -> TileCrop.WHOLE }
                    // The buddy's own item there (the Evil Miner's hard hat) counts as chosen until Nothing is picked.
                    val own = settings.buddy.ownItems[slot]
                    item {
                        OutfitTile(stringResource(R.string.item_none), outfit[slot] == null && (own == null || outfit.isBare(slot)), false, crop, settings.buddy, outfit.with(slot, null).copy(ride = false)) {
                            explained = null; onChange(settings.copy(outfit = outfit.with(slot, null)))
                        }
                    }
                    val list = Item.entries.filter { it.slot == slot }
                    items(list.size) { i ->
                        val item = list[i]
                        // A buddy's own item is always theirs to wear.
                        val unlocked = item.unlocked(wearable) || item == own
                        val name = stringResource(item.label)
                        val stickerName = item.sticker?.let { res.getString(it.label) }
                        val description = if (unlocked || stickerName == null) name else stringResource(R.string.item_locked_description, name, stickerName)
                        OutfitTile(name, outfit.worn(settings.buddy, slot) == item || explained == item, !unlocked, crop, settings.buddy, outfit.with(slot, item).copy(ride = false), description) {
                            if (unlocked) { explained = null; onChange(settings.copy(outfit = outfit.with(slot, item))) }
                            else explained = if (explained == item) null else item
                        }
                    }
                    // A chess-piece pet can be a white piece or a black one.
                    if (slot == Slot.PET && outfit[Slot.PET]?.piecePet == true) item(span = { full }) {
                        Column {
                            MenuSection(stringResource(R.string.buddy_pet_colour))
                            ColourChips(PetColour.entries, outfit.pet, { it.label }, { it.color }) { onChange(settings.copy(outfit = outfit.copy(pet = it))) }
                        }
                    }
                }
            }
        }
    }
}

/** One choice: a picture of the buddy wearing it, zoomed in on the part that changes, with its name. */
@Composable private fun OutfitTile(name: String, selected: Boolean, locked: Boolean, crop: TileCrop, buddy: Buddy, outfit: Outfit,
                                   description: String = name, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.clip(shape)
            .background(if (selected && !palette.eink) palette.accent.copy(alpha = 0.28f) else palette.card)
            .border(if (selected) 2.5.dp else if (palette.eink) 1.dp else 0.dp, if (selected) (if (palette.eink) palette.text else palette.accent) else palette.muted.copy(alpha = 0.4f), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(6.dp).semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(12.dp))
            .background(if (palette.eink) Color.White else palette.background.copy(alpha = 0.35f)).clipToBounds()) {
            // Sized from the picture's height, so a wide tile on a tablet zooms in no further than a phone's.
            val figure = when (crop) {
                TileCrop.HAT, TileCrop.FACE -> Modifier.align(Alignment.TopCenter).wrapContentSize(unbounded = true, align = Alignment.TopCenter)
                    .requiredSize(160.dp, 208.dp).offset(y = if (crop == TileCrop.HAT) (-5).dp else (-16).dp)
                TileCrop.PET -> Modifier.align(Alignment.BottomEnd).wrapContentSize(unbounded = true, align = Alignment.BottomEnd)
                    .requiredSize(220.dp, 286.dp).offset(x = 4.dp, y = 8.dp)
                TileCrop.WHOLE -> Modifier.align(Alignment.Center).size(64.dp, 83.dp)
            }
            BuddyFigure(buddy, outfit, BuddyPose.STAND, figure, mono = palette.eink, animate = false)
            if (locked) Box(Modifier.matchParentSize().background((if (palette.eink) Color.White else palette.card).copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                LockIcon(palette.text, Modifier.size(24.dp))
            }
        }
        Text(name, fontSize = 13.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 15.sp,
            color = if (locked) palette.muted else palette.text, overflow = TextOverflow.Ellipsis)
    }
}

/** A small padlock, drawn, so the app needs no icon set. */
@Composable private fun LockIcon(color: Color, modifier: Modifier) {
    Canvas(modifier.clearAndSetSemantics {}) {
        val s = size.minDimension; val stroke = s * 0.1f
        drawArc(color, 180f, 180f, false, topLeft = Offset(s * 0.28f, s * 0.12f), size = Size(s * 0.44f, s * 0.5f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        drawRoundRect(color, topLeft = Offset(s * 0.18f, s * 0.42f), size = Size(s * 0.64f, s * 0.48f), cornerRadius = CornerRadius(s * 0.1f))
    }
}

/** The sticker book, on its own page so the buddy screen stays short. */
@Composable private fun StickerBookPage(earned: Set<Sticker>, onBack: () -> Unit) {
    val palette = LocalPalette.current
    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.buddy_back)) }
        Text(stringResource(R.string.sticker_book), fontFamily = FontFamily.Serif, fontSize = 30.sp, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.sticker_count, earned.size, Sticker.entries.size), fontSize = 14.sp, color = palette.muted)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette)) {
            Sticker.entries.forEachIndexed { i, sticker ->
                if (i > 0) HorizontalDivider(color = palette.muted.copy(alpha = 0.25f))
                StickerRow(sticker, sticker in earned)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Colour choices as chips with a swatch; the first chip keeps the buddy's own colour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun <T> ColourChips(options: List<T>, chosen: T?, label: (T) -> Int, color: (T) -> Color, onPick: (T?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = chosen == null, onClick = { onPick(null) }, label = { Text(stringResource(R.string.buddy_own_colour)) })
        options.forEach { option ->
            FilterChip(selected = chosen == option, onClick = { onPick(option) }, label = { Text(stringResource(label(option))) },
                leadingIcon = {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(color(option))
                        .border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape))
                })
        }
    }
}

@Composable private fun StickerRow(sticker: Sticker, earned: Boolean) {
    val palette = LocalPalette.current
    val unlocks = Item.entries.filter { it.sticker == sticker }
    val res = appResources()
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically) {
        StickerBadge(earned)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(sticker.label), fontWeight = if (earned) FontWeight.Bold else FontWeight.Medium)
            Text(stringResource(sticker.how), fontSize = 13.sp, color = palette.muted)
            if (unlocks.isNotEmpty()) Text(stringResource(R.string.sticker_unlocks, unlocks.joinToString(", ") { res.getString(it.label) }),
                fontSize = 12.sp, color = palette.muted)
        }
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (earned) R.string.sticker_earned else R.string.sticker_not_yet), fontSize = 12.sp,
            color = if (earned) palette.accent else palette.muted, fontWeight = if (earned) FontWeight.Bold else FontWeight.Normal)
    }
}

/** A round sticker: filled when earned, an empty outline when not. */
@Composable private fun StickerBadge(earned: Boolean) {
    val palette = LocalPalette.current
    Canvas(Modifier.size(28.dp).clearAndSetSemantics {}) {
        val r = size.minDimension / 2f
        if (earned) {
            drawCircle(palette.accent, r)
            // A five-pointed star in the sticker.
            val path = androidx.compose.ui.graphics.Path()
            for (i in 0 until 10) {
                val a = -Math.PI / 2 + i * Math.PI / 5; val rr = if (i % 2 == 1) r * 0.32f else r * 0.72f
                val x = (center.x + kotlin.math.cos(a) * rr).toFloat(); val y = (center.y + kotlin.math.sin(a) * rr).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, palette.onAccent)
        } else drawCircle(palette.muted, r - 2f, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}
