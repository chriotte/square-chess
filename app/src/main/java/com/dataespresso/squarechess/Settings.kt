package com.dataespresso.squarechess

import androidx.compose.ui.draw.clip
import com.github.bhlangonijr.chesslib.Piece
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectable
import androidx.annotation.StringRes

/** The chess piece pictures. Buddies is shown only in the dev app while it is being tried out. */
/** FOOD: bananas (White) against chocolate pancakes (Black). */
enum class PieceSet(@StringRes val label: Int) { CHESSNUT(R.string.pieces_classic), BUDDY(R.string.pieces_buddies), FOOD(R.string.pieces_food) }

enum class BoardTheme(@StringRes val label: Int, val light: Color, val dark: Color) {
    GREEN(R.string.theme_green, Color(0xFFF2E7CF), Color(0xFF526D62)),
    WALNUT(R.string.theme_walnut, Color(0xFFF0D9B5), Color(0xFFB58863)),
    SLATE(R.string.theme_slate, Color(0xFFDEE3E6), Color(0xFF788A94)),
    GREY(R.string.theme_grey, Color(0xFFF4F4F4), Color(0xFFBDBDBD))
}

/** Dark squares in e-ink mode when [AppSettings.einkGreySquares] is on: a light grey that e-paper shows as one flat tone. */
val EinkGreySquare = Color(0xFFC4C4C4)

data class AppSettings(
    val sound: Boolean = true,
    val haptics: Boolean = true,
    val coordinates: Boolean = true,
    val legalMoves: Boolean = true,
    val boardTheme: BoardTheme = BoardTheme.GREEN,
    /** A device choice like the board colours: not synced. */
    val pieceSet: PieceSet = PieceSet.CHESSNUT,
    val eink: Boolean = false,
    /** E-ink dark squares: grey instead of lines. Lines stay sharp in 1-bit fast refresh modes. */
    val einkGreySquares: Boolean = false,
    /** Two-player games: the pieces at the top of the board are drawn upside down. On by default. */
    val faceToFace: Boolean = true,
    /** Screen readers say each new move in words ("Knight from g1 to f3") instead of notation ("Nf3"). */
    val spokenMovesInWords: Boolean = true,
    /** Games without the board: the moves written out and typed (TextMode.kt). A device choice: not synced. */
    val textMode: Boolean = false,
    /** Games show only the board: no header or buttons (handhelds with square screens). Back shows them. A device choice: not synced. */
    val boardOnly: Boolean = false,
    /** Games against the computer: its moves take a second or few, like a person thinking ([thinkingDelayMs]). Off by default. */
    val thinkingDelay: Boolean = false,
    /** A drawn world behind Home and the menus, with its own board colours. Classic is the app as before. */
    val world: World = World.CLASSIC,
    /** The buddy and stickers. On for new installs; Settings turns them off (the open-source app has no buddies' artwork, so none show). */
    val playful: Boolean = true,
    val buddy: Buddy = Buddy.ROBOT,
    val outfit: Outfit = Outfit(),
    /** Stickers the player has already been told about. */
    val seenStickers: Set<Sticker> = emptySet(),
    /** Every item can be worn without its sticker. Stickers are still earned and counted as usual. */
    val unlockAll: Boolean = false
)

/** The stickers that decide which items can be worn: all of them with Unlock all items on. */
fun AppSettings.wearable(earned: Set<Sticker>): Set<Sticker> = if (unlockAll) Sticker.entries.toSet() else earned

/** The board's square colours: the world's own, or the chosen board colours in Classic. */
/** The Playroom (buddy, stickers) is shown: chosen, and the buddies' artwork is in this build. The saved
 *  choice itself is kept as it is, so a synced account keeps it for the Play Store app. */
val AppSettings.showPlayroom: Boolean get() = playful && BUDDY_ART
/** The set the board uses: the extra sets only with Playful extras on;
 *  otherwise Chessnut, while the saved choice is kept for when Playful extras are turned back on. */
val AppSettings.shownPieceSet: PieceSet get() = if (showPlayroom) pieceSet else PieceSet.CHESSNUT
val AppSettings.lightSquare: Color get() = if (world == World.CLASSIC) boardTheme.light else world.light
val AppSettings.darkSquare: Color get() = if (world == World.CLASSIC) boardTheme.dark else world.dark

/** Small per-device preferences; saved games stay in Room. */
class SettingsStore(context: Context, name: String = Players.prefsName(context, Players.SETTINGS)) {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    fun load() = AppSettings(
        sound = prefs.getBoolean("sound", true),
        haptics = prefs.getBoolean("haptics", true),
        coordinates = prefs.getBoolean("coordinates", true),
        legalMoves = prefs.getBoolean("legalMoves", true),
        boardTheme = BoardTheme.entries.firstOrNull { it.name == prefs.getString("boardTheme", null) } ?: BoardTheme.GREEN,
        pieceSet = PieceSet.entries.firstOrNull { it.name == prefs.getString("pieceSet", null) } ?: PieceSet.CHESSNUT,
        eink = prefs.getBoolean("eink", isKnownEinkDevice()),
        einkGreySquares = prefs.getBoolean("einkGreySquares", false),
        faceToFace = prefs.getBoolean("faceToFace", true),
        spokenMovesInWords = prefs.getBoolean("spokenMovesInWords", true),
        textMode = prefs.getBoolean("textMode", false),
        boardOnly = prefs.getBoolean("boardOnly", false),
        thinkingDelay = prefs.getBoolean("thinkingDelay", false),
        world = World.entries.firstOrNull { it.name == prefs.getString("world", null) } ?: World.CLASSIC,
        playful = prefs.getBoolean("playful", true),
        buddy = Buddy.entries.firstOrNull { it.name == prefs.getString("buddy", null) } ?: Buddy.ROBOT,
        outfit = Outfit.decode(prefs.getString("outfit", null)),
        seenStickers = decodeStickers(prefs.getString("seenStickers", null)),
        unlockAll = prefs.getBoolean("unlockAll", false)
    )
    /** When the buddy, clothes or world last changed here, for sync; 0 when not known. */
    val playroomUpdated: Long get() = prefs.getLong(PLAYROOM_UPDATED, 0)
    fun setPlayroomUpdated(updated: Long) { prefs.edit().putLong(PLAYROOM_UPDATED, updated).apply() }
    /**
     * Saves [settings]. A change to the synced Playroom choices records its time, so the newest
     * choice wins across devices; sync passes the server's time in [playroomUpdated] instead.
     */
    fun save(settings: AppSettings, playroomUpdated: Long? = null) {
        val stamp = playroomUpdated ?: if (load().playroom != settings.playroom) System.currentTimeMillis() else null
        prefs.edit()
            .apply { if (stamp != null) putLong(PLAYROOM_UPDATED, stamp) }
            .putBoolean("sound", settings.sound)
            .putBoolean("haptics", settings.haptics)
            .putBoolean("coordinates", settings.coordinates)
            .putBoolean("legalMoves", settings.legalMoves)
            .putString("boardTheme", settings.boardTheme.name)
            .putString("pieceSet", settings.pieceSet.name)
            .putBoolean("eink", settings.eink)
            .putBoolean("einkGreySquares", settings.einkGreySquares)
            .putBoolean("faceToFace", settings.faceToFace)
            .putBoolean("spokenMovesInWords", settings.spokenMovesInWords)
            .putBoolean("textMode", settings.textMode)
            .putBoolean("boardOnly", settings.boardOnly)
            .putBoolean("thinkingDelay", settings.thinkingDelay)
            .putString("world", settings.world.name)
            .putBoolean("playful", settings.playful)
            .putString("buddy", settings.buddy.name)
            .putString("outfit", settings.outfit.encode())
            .putString("seenStickers", encodeStickers(settings.seenStickers))
            .putBoolean("unlockAll", settings.unlockAll)
            .apply()
    }
    private companion object { const val PLAYROOM_UPDATED = "playroom.updated" }
}

@Composable fun SettingsScreen(settings: AppSettings, onChange: (AppSettings) -> Unit, onExit: () -> Unit,
                               language: AppLanguage? = null, onLanguage: (String) -> Unit = {},
                               account: AccountUi? = null, onAccount: () -> Unit = {}, onPlayers: (() -> Unit)? = null) {
    var languageDialog by remember { mutableStateOf(false) }
    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        TextButton(onClick = onExit) { Text(stringResource(R.string.home_back)) }
        Text(stringResource(R.string.settings_title), fontFamily = FontFamily.Serif, fontSize = 30.sp)
        Spacer(Modifier.height(12.dp))
        SettingSwitch(stringResource(R.string.move_sounds), stringResource(R.string.move_sounds_help), settings.sound) { onChange(settings.copy(sound = it)) }
        SettingSwitch(stringResource(R.string.vibration), stringResource(R.string.vibration_help), settings.haptics) { onChange(settings.copy(haptics = it)) }
        SettingSwitch(stringResource(R.string.legal_moves), stringResource(R.string.legal_moves_help), settings.legalMoves) { onChange(settings.copy(legalMoves = it)) }
        SettingSwitch(stringResource(R.string.coordinates), stringResource(R.string.coordinates_help), settings.coordinates) { onChange(settings.copy(coordinates = it)) }
        SettingSwitch(stringResource(R.string.eink_mode), stringResource(R.string.eink_mode_help), settings.eink) { onChange(settings.copy(eink = it)) }
        // Language names are written in their own language, so a player can always find theirs.
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { languageDialog = true }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.language), fontSize = 16.sp)
                Text(language?.name ?: stringResource(R.string.language_system), fontSize = 12.sp, color = LocalPalette.current.muted)
            }
            Text("›", fontSize = 24.sp)
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.world_title), fontSize = 16.sp)
        Text(stringResource(if (settings.eink) R.string.world_eink_note else R.string.world_help),
            fontSize = 12.sp, color = LocalPalette.current.muted)
        if (!settings.eink) Row(Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            World.entries.forEach { world ->
                WorldSwatch(world, settings.world == world) { onChange(settings.copy(world = world)) }
            }
        }
        if (BUDDY_ART) SettingSwitch(stringResource(R.string.playful_title), stringResource(R.string.playful_help), settings.playful) { onChange(settings.copy(playful = it)) }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.board_colours), fontSize = 16.sp)
        if (settings.eink) {
            Text(stringResource(R.string.eink_board_note),
                fontSize = 12.sp, color = LocalPalette.current.muted, modifier = Modifier.padding(vertical = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BoardSwatch(stringResource(R.string.eink_squares_lines), !settings.einkGreySquares, Color.White, null) {
                    onChange(settings.copy(einkGreySquares = false))
                }
                BoardSwatch(stringResource(R.string.eink_squares_grey), settings.einkGreySquares, Color.White, EinkGreySquare) {
                    onChange(settings.copy(einkGreySquares = true))
                }
            }
        }
        else if (settings.world != World.CLASSIC) Text(stringResource(R.string.world_board_note),
            fontSize = 12.sp, color = LocalPalette.current.muted, modifier = Modifier.padding(vertical = 8.dp))
        // Four swatches need about 300 dp; on narrower screens the row scrolls.
        else Row(Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BoardTheme.entries.forEach { theme ->
                BoardSwatch(stringResource(theme.label), settings.boardTheme == theme, theme.light, theme.dark) {
                    onChange(settings.copy(boardTheme = theme))
                }
            }
        }
        // The Buddy and the bananas vs pancakes pieces are Playful extras.
        if (settings.showPlayroom) {
            Text(stringResource(R.string.pieces_title), fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PieceSet.entries.forEach { set ->
                    PieceSetSwatch(set, settings.pieceSet == set) { onChange(settings.copy(pieceSet = set)) }
                }
            }
        }
        SettingSwitch(stringResource(R.string.face_to_face), stringResource(R.string.face_to_face_help), settings.faceToFace) { onChange(settings.copy(faceToFace = it)) }
        SettingSwitch(stringResource(R.string.spoken_moves_words), stringResource(R.string.spoken_moves_words_help), settings.spokenMovesInWords) { onChange(settings.copy(spokenMovesInWords = it)) }
        SettingSwitch(stringResource(R.string.text_mode), stringResource(R.string.text_mode_help), settings.textMode) { onChange(settings.copy(textMode = it)) }
        SettingSwitch(stringResource(R.string.board_only), stringResource(R.string.board_only_help), settings.boardOnly) { onChange(settings.copy(boardOnly = it)) }
        SettingSwitch(stringResource(R.string.thinking_delay), stringResource(R.string.thinking_delay_help), settings.thinkingDelay) { onChange(settings.copy(thinkingDelay = it)) }
        // Who plays on this device: each player has their own games, buddy and account.
        if (onPlayers != null) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            val context = androidx.compose.ui.platform.LocalContext.current
            val player = remember { Players.active(context) }
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onPlayers).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.players_title), fontSize = 16.sp)
                    Text(stringResource(R.string.players_settings_sub, playerName(player)), fontSize = 12.sp, color = LocalPalette.current.muted)
                }
                Text("›", fontSize = 24.sp)
            }
        }
        // Optional account and backups. Here in Settings, away from the Playroom screens children use.
        if (account != null) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            AccountSettingsRow(account, onAccount)
        }
    }
    if (languageDialog) AppAlertDialog(onDismissRequest = { languageDialog = false },
        title = { Text(stringResource(R.string.language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val options = listOf(null to stringResource(R.string.language_system)) + APP_LANGUAGES.map { it to it.name }
                options.forEach { (option, name) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = option == language, role = Role.RadioButton) {
                                languageDialog = false
                                if (option != language) onLanguage(option?.tag.orEmpty())
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = option == language, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { languageDialog = false }) { Text(stringResource(R.string.cancel)) } })
}
/** A 2 × 2 board sample; [dark] null shows the e-ink line pattern. */
/** A piece set: its white knight and black king, with its name. */
@Composable private fun PieceSetSwatch(set: PieceSet, selected: Boolean, onSelect: () -> Unit) {
    val label = stringResource(set.label)
    val description = label + if (selected) stringResource(R.string.selected_suffix) else ""
    Column(Modifier.clickable(role = Role.RadioButton, onClick = onSelect).semantics { contentDescription = description }.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp))
            .padding(4.dp).clip(RoundedCornerShape(6.dp))
            // A light square behind both sets, so dark pieces show on any theme.
            .background(if (LocalPalette.current.eink) Color.White else BoardTheme.GREEN.light)) {
            val eink = LocalPalette.current.eink
            listOf(Piece.WHITE_KNIGHT, Piece.BLACK_KING).forEach {
                Image(painterResource(pieceDrawable(it, set, eink)), null, Modifier.size(44.dp).padding(2.dp))
            }
        }
        Text(label, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable private fun BoardSwatch(label: String, selected: Boolean, light: Color, dark: Color?, onSelect: () -> Unit) {
    val description = stringResource(R.string.board_theme_description, label) +
        if (selected) stringResource(R.string.selected_suffix) else ""
    Column(
        Modifier.clickable(role = Role.RadioButton, onClick = onSelect)
            .semantics { contentDescription = description }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // On e-ink a black edge keeps the white squares apart from the white page.
        val edge = if (LocalPalette.current.eink) Modifier.border(1.dp, Color.Black) else Modifier
        Row(Modifier.size(56.dp).background(
            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp)
        ).padding(3.dp).then(edge)) {
            @Composable fun DarkCell(modifier: Modifier) = Box(
                if (dark != null) modifier.background(dark) else modifier.background(Color.White).drawBehind { hatch() })
            Column(Modifier.weight(1f)) {
                Box(Modifier.weight(1f).fillMaxWidth().background(light))
                DarkCell(Modifier.weight(1f).fillMaxWidth())
            }
            Column(Modifier.weight(1f)) {
                DarkCell(Modifier.weight(1f).fillMaxWidth())
                Box(Modifier.weight(1f).fillMaxWidth().background(light))
            }
        }
        Text(label, fontSize = 13.sp)
    }
}

@Composable internal fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!checked) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp)
            Text(subtitle, fontSize = 12.sp, color = LocalPalette.current.muted)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
