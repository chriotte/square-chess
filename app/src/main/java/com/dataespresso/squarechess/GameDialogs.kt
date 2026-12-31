package com.dataespresso.squarechess

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.github.bhlangonijr.chesslib.Piece
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/*
 * The game's dialogs: a new game, the menu at the board, and the smaller ones it opens. The
 * activity decides which one is open (by name) and what their buttons do.
 */

/**
 * The new-game dialog's choices. Kept when the screen turns; a position file being read, and its
 * error, are not (they were never saved).
 */
@Stable class NewGameSetup(mode: GameMode = GameMode.COMPUTER, level: Int = DEFAULT_LEVEL, white: Boolean = true, hints: Boolean = false,
                           evaluation: Boolean = false, clockPreset: String = "Untimed", fen: String? = null, fromEditor: Boolean = false,
                           moreOptions: Boolean = false) {
    var mode by mutableStateOf(mode)
    var level by mutableIntStateOf(level)
    var white by mutableStateOf(white)
    var hints by mutableStateOf(hints)
    var evaluation by mutableStateOf(evaluation)
    var clockPreset by mutableStateOf(clockPreset)
    /** The starting position, when not the standard one: from a .fen file or the position editor. */
    var fen by mutableStateOf(fen)
    var fromEditor by mutableStateOf(fromEditor)
    var moreOptions by mutableStateOf(moreOptions)
    var fenError by mutableStateOf<String?>(null)
    var fenReading by mutableStateOf(false)

    /** A fresh dialog for [mode]; the level, side and time control stay as last chosen. */
    fun reset(mode: GameMode) {
        this.mode = mode; hints = false; evaluation = false; moreOptions = false
        fen = null; fromEditor = false; fenError = null; fenReading = false
    }
    /** The same choices as [game], for Play again. */
    fun repeat(game: SavedGame) {
        mode = runCatching { GameMode.valueOf(game.mode) }.getOrDefault(mode)
        level = game.level; white = game.humanWhite; hints = game.hintsEnabled; evaluation = game.evaluationEnabled
    }

    companion object {
        val Saver = listSaver<NewGameSetup, Any?>(
            save = { listOf(it.mode.name, it.level, it.white, it.hints, it.evaluation, it.clockPreset, it.fen, it.fromEditor, it.moreOptions) },
            restore = { NewGameSetup(GameMode.valueOf(it[0] as String), it[1] as Int, it[2] as Boolean, it[3] as Boolean, it[4] as Boolean,
                it[5] as String, it[6] as String?, it[7] as Boolean, it[8] as Boolean) })
    }
}

/** A heading inside the New game dialog. */
@Composable private fun SetupLabel(text: String) =
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))

/** An on/off choice in the New game dialog: its name and a switch, on one line. */
@Composable private fun SetupSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

/**
 * A Chess960 starting position as the player sees it: White's back row, a to h, in the chosen
 * piece set, so the number means something. Black's row is the same, mirrored.
 */
@Composable private fun Chess960Row(rank: String) {
    val pieces = rank.map { Piece.fromFenSymbol(it.toString()) }
    val res = appResources()
    val description = pieces.joinToString(", ") { res.getString(squarePieceName(it)) }
    Row(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(6.dp)).semantics { contentDescription = description }) {
        pieces.forEachIndexed { i, piece ->
            Box(Modifier.size(32.dp).background(if (i % 2 == 0) Color(0xFF526D62) else Color(0xFFF2E7CF)), contentAlignment = Alignment.Center) {
                Image(piecePainter(piece), contentDescription = null, modifier = Modifier.fillMaxSize().padding(2.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun NewGameDialog(setup: NewGameSetup, ratingPrefs: TrainingPrefs, onPickFen: () -> Unit, onStart: () -> Unit, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    var clockPresetMenu by remember { mutableStateOf(false) }
    AppAlertDialog(onDismissRequest = onDismiss, title = {
        Text(when (setup.mode) {
            GameMode.COMPUTER -> stringResource(R.string.play_against_computer)
            GameMode.LOCAL_TWO_PLAYER -> stringResource(R.string.over_the_board)
            else -> stringResource(R.string.record_physical_game)
        })
    }, text = {
        // In order: the opponent (level and side), the start position, the clock, then the switches;
        // the rare things (a position from a file) behind More options, and the rating note last.
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (setup.mode == GameMode.COMPUTER) {
                val shownLevel = setup.level.coerceIn(1, ENGINE_LEVELS.size)
                val difficultyDescription = stringResource(R.string.difficulty)
                Text("${levelLabel(shownLevel)} · ${stringResource(engineLevel(shownLevel).description)} · ${stringResource(R.string.rating_level, levelRating(shownLevel))}")
                Slider(value = shownLevel.toFloat(), onValueChange = { setup.level = it.roundToInt() }, valueRange = 1f..10f, steps = 8,
                    colors = SliderDefaults.colors(inactiveTrackColor = palette.inactiveTrack),
                    modifier = Modifier.semantics { contentDescription = difficultyDescription })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.easier), fontSize = 12.sp, color = palette.muted)
                    Text(stringResource(R.string.stronger), fontSize = 12.sp, color = palette.muted)
                }
                SetupLabel(stringResource(R.string.choose_side))
                SideSelectionButtons(
                    selectedWhite = setup.white,
                    whiteDescription = stringResource(R.string.play_as_white),
                    blackDescription = stringResource(R.string.play_as_black),
                    onWhiteSelected = { setup.white = true },
                    onBlackSelected = { setup.white = false }
                )
            } else Text(stringResource(if (setup.mode == GameMode.PHYSICAL_BOARD_RECORDING) R.string.recording_help else R.string.over_board_help),
                fontSize = 13.sp, color = palette.muted)

            // The start position: standard, Chess960 (Chess960.kt), or one from a .fen file or the editor.
            val chess960 = setup.fen?.let(::isChess960Fen) == true
            val ownPosition = setup.fen != null && !chess960
            SetupLabel(stringResource(R.string.start_position))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = setup.fen == null, onClick = { setup.fen = null; setup.fromEditor = false; setup.fenError = null },
                    label = { Text(stringResource(R.string.standard_position)) })
                FilterChip(selected = chess960, onClick = {
                    if (!chess960) { setup.fen = chess960Fen(randomChess960()); setup.fromEditor = false; setup.fenError = null }
                }, label = { Text(stringResource(R.string.chess960)) })
                FilterChip(selected = ownPosition, enabled = !setup.fenReading, onClick = onPickFen,
                    label = { Text(stringResource(R.string.start_from_file)) })
            }
            if (chess960) {
                Chess960Row(chess960BackRank(chess960Number(setup.fen!!) ?: CHESS960_STANDARD))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.chess960_position, chess960Number(setup.fen!!) ?: 0), fontSize = 12.sp,
                        color = palette.muted, modifier = Modifier.weight(1f))
                    TextButton(onClick = { setup.fen = chess960Fen(randomChess960()) }) { Text(stringResource(R.string.chess960_another)) }
                }
                Text(stringResource(R.string.chess960_help), fontSize = 12.sp, color = palette.muted)
            }
            if (setup.fenReading) Text(stringResource(R.string.importing_position), fontSize = 13.sp)
            if (ownPosition) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (setup.fromEditor) R.string.starting_from_setup else R.string.starting_from_imported),
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                TextButton(onClick = onPickFen, enabled = !setup.fenReading) { Text(stringResource(R.string.replace_position)) }
            }
            setup.fenError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }

            if (setup.mode != GameMode.PHYSICAL_BOARD_RECORDING) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.time_control_title), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Box {
                    val presetName = presetText(setup.clockPreset)
                    val presetDescription = stringResource(R.string.time_control_description, presetName)
                    TextButton(onClick = { clockPresetMenu = true }, modifier = Modifier.semantics { contentDescription = presetDescription }) {
                        Text("$presetName ▾")
                    }
                    DropdownMenu(expanded = clockPresetMenu, onDismissRequest = { clockPresetMenu = false }, border = menuBorder()) {
                        CLOCK_PRESETS.forEach { preset ->
                            DropdownMenuItem(text = { Text(presetText(preset.label)) }, onClick = { setup.clockPreset = preset.label; clockPresetMenu = false })
                        }
                    }
                }
            }
            if (setup.mode == GameMode.COMPUTER) SetupSwitch(stringResource(R.string.allow_hints), setup.hints) { setup.hints = it }
            // Recording a real-board game has no engine help; see recording_help.
            if (setup.mode != GameMode.PHYSICAL_BOARD_RECORDING) SetupSwitch(stringResource(R.string.show_evaluation), setup.evaluation) { setup.evaluation = it }

            // Whether this game will count for the game rating, and why not.
            if (setup.mode == GameMode.COMPUTER) {
                val rated = !setup.evaluation && (setup.fen == null || setup.fen == START_FEN)
                val current = remember { ratingPrefs.gameRating }
                Text(if (rated) stringResource(R.string.rating_setup_rated, ratingText(current.rating, current.games)) else stringResource(R.string.rating_setup_unrated),
                    fontSize = 12.sp, color = palette.muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }, confirmButton = {
        TextButton(enabled = !setup.fenReading && setup.fenError == null, onClick = onStart) { Text(stringResource(R.string.start_game)) }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

/**
 * The menu at the board. [onDialog] opens another dialog by name ("" closes the menu); the
 * other callbacks do their thing, and the menu closes after them.
 */
@Composable fun GameMenuDialog(s: GameUi, vm: GameViewModel, reviewPly: Int?, textMode: Boolean, onDialog: (String) -> Unit,
                               onStartReview: () -> Unit, onEndReview: () -> Unit, onTextMode: () -> Unit,
                               boardOnly: Boolean, onBoardOnly: (Boolean) -> Unit, onFlip: () -> Unit,
                               faceToFace: Boolean, onFaceToFace: (Boolean) -> Unit,
                               onEditor: (String) -> Unit, onHome: () -> Unit, onSaveClose: () -> Unit) {
    val context = LocalContext.current
    val close = { onDialog("") }
    // The position on the board: the reviewed one while reviewing.
    fun shown() = reviewPly?.let { ChessPosition(s.position.initialFen, s.timelineMoves().take(it)) } ?: s.position
    @Composable fun Item(label: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) =
        TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(),
            colors = if (danger) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors()) {
            Text(label, modifier = Modifier.fillMaxWidth())
        }
    AppAlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.at_the_board)) }, text = {
        // Four groups, most used first: the game in play, going through it, how the board looks (switches
        // that stay open so the change shows behind), and keeping or sharing it; then leaving.
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val computerGame = s.game?.mode == GameMode.COMPUTER.name
            val inPlay = s.game?.result == "*" && reviewPly == null
            if (inPlay) {
                MenuSection(stringResource(R.string.section_game))
                if (s.hintsAvailable()) {
                    if (s.visibleHint() != null) Item(stringResource(R.string.hide_hint)) { vm.clearHint(); close() }
                    else Item(stringResource(R.string.show_hint), enabled = s.canEnterMove() && !s.hintBusy) { vm.requestHint(); close() }
                }
                if (s.position.moves.isNotEmpty()) Item(stringResource(R.string.undo_take_back), enabled = !s.busy) { onDialog("undo") }
                if (s.undoneMoves().isNotEmpty()) Item(stringResource(R.string.redo_move), enabled = !s.busy) { vm.redo(); close() }
                if (s.position.canClaimDraw()) Item(stringResource(R.string.claim_draw)) { vm.end("1/2-1/2", "Draw claimed"); close() }
                if (computerGame && s.engineError != null) Item(stringResource(R.string.retry_engine)) { vm.maybeEngine(); close() }
                // Last in the group, in red: it ends the game.
                if (computerGame) Item(stringResource(R.string.resign), danger = true) { onDialog("resign") }
                else Item(stringResource(R.string.end_game), danger = true) { onDialog("end") }
            }
            MenuSection(stringResource(R.string.section_review))
            if (reviewPly == null) Item(stringResource(R.string.review_game), enabled = !s.busy) { onStartReview(); close() }
            else {
                Item(stringResource(R.string.return_to_game)) { onEndReview(); close() }
                if (reviewPly != s.position.moves.size) Item(stringResource(R.string.play_from_here)) { onDialog("playfrom") }
            }
            if (s.canAnalyse()) Item(stringResource(R.string.analyse_game)) { vm.analyse(); close() }
            Item(stringResource(R.string.move_list)) { onDialog("history") }

            MenuSection(stringResource(R.string.section_board))
            // Board only stays on for every game until it is switched off; Back shows the buttons until the next move.
            if (!textMode) MenuSwitch(stringResource(R.string.board_only), boardOnly, onBoardOnly)
            // Over the board: the pieces at the top turned round for the player across the table.
            if (!textMode && s.game?.mode == GameMode.LOCAL_TWO_PLAYER.name) MenuSwitch(stringResource(R.string.face_to_face), faceToFace, onFaceToFace)
            MenuSwitch(stringResource(R.string.text_mode), textMode) { onTextMode(); close() }
            if (!textMode) Item(stringResource(R.string.flip_board)) { onFlip(); close() }

            MenuSection(stringResource(R.string.section_keep))
            if (s.game != null && s.position.moves.isNotEmpty()) Item(stringResource(R.string.save_for_later)) { onDialog("savelater") }
            Item(stringResource(R.string.editor_from_game)) { val fen = shown().board.fen; close(); onEditor(fen) }
            s.game?.let { game ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        context.startActivity(Intent.createChooser(fenShareIntent(shown()), context.getString(R.string.share_fen_chooser)))
                        close()
                    }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.share_fen), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    OutlinedButton(onClick = {
                        context.startActivity(Intent.createChooser(pgnShareIntent(game), context.getString(R.string.share_pgn_chooser)))
                        close()
                    }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.share_pgn), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onHome, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.save_home), textAlign = TextAlign.Center) }
                // For e-ink devices with the navigation bar hidden. The clock pause is saved before the app closes.
                OutlinedButton(onClick = { close(); onSaveClose() }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.save_close), textAlign = TextAlign.Center) }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.back_to_board)) } })
}

/** An on/off choice in the game menu: its name and a switch on one line; the menu stays open. */
@Composable private fun MenuSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

@Composable fun SaveForLaterDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val defaultName = stringResource(R.string.save_for_later_default, historyDate(System.currentTimeMillis()))
    var name by remember { mutableStateOf(defaultName) }
    AppAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.save_for_later)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.save_for_later_text))
                OutlinedTextField(name, { name = it.take(SAVED_NAME_MAX) }, singleLine = true,
                    label = { Text(stringResource(R.string.save_for_later_name)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(name.ifBlank { defaultName })
                android.widget.Toast.makeText(context, R.string.saved_for_later_done, android.widget.Toast.LENGTH_SHORT).show()
            }) { Text(stringResource(R.string.save_for_later_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

/** A question with one button that does it and one that does not: resign, take back, play from here. */
@Composable fun ConfirmDialog(title: String, text: String, confirm: String, dismiss: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AppAlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss) } })
}

/** A finished import or export: what happened, and OK. */
@Composable fun MessageDialog(title: String, message: String, onDismiss: () -> Unit) {
    AppAlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { Text(message, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } })
}

/** Over the board or a recorded game: the players say how it ended. */
@Composable fun EndGameDialog(onEnd: (String) -> Unit, onDismiss: () -> Unit) {
    AppAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.end_title)) }, text = {
        Column {
            Text(stringResource(R.string.end_text))
            listOf(R.string.white_wins to "1-0", R.string.black_wins to "0-1", R.string.draw to "1/2-1/2").forEach { (name, result) ->
                TextButton(onClick = { onEnd(result) }) { Text(stringResource(name)) }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun ExportDialog(mode: ExportModeFilter, period: ExportPeriod, onMode: (ExportModeFilter) -> Unit, onPeriod: (ExportPeriod) -> Unit,
                             count: suspend (ExportModeFilter, ExportPeriod) -> Int, onSave: () -> Unit, onShare: () -> Unit, onDismiss: () -> Unit) {
    var games by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(mode, period) { games = count(mode, period) }
    AppAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.export_title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.export_text), fontSize = 13.sp)
            MenuSection(stringResource(R.string.section_games))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportModeFilter.entries.filter { ONLINE || it.mode != GameMode.ONLINE }.forEach { option ->
                    FilterChip(selected = mode == option, onClick = { onMode(option) }, label = { Text(stringResource(option.label)) })
                }
            }
            MenuSection(stringResource(R.string.section_period))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportPeriod.entries.forEach { option ->
                    FilterChip(selected = period == option, onClick = { onPeriod(option) }, label = { Text(stringResource(option.label)) })
                }
            }
            Text(when (val n = games) { null -> stringResource(R.string.counting_games); 0 -> stringResource(R.string.no_games_match); else -> pluralStringResource(R.plurals.games_selected, n, n) },
                fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
        }
    }, confirmButton = { TextButton(enabled = (games ?: 0) > 0, onClick = onSave) { Text(stringResource(R.string.save_file)) } },
        dismissButton = {
            Row {
                TextButton(enabled = (games ?: 0) > 0, onClick = onShare) { Text(stringResource(R.string.share)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        })
}

/** The moves so far, to select or copy in one go; moves taken back follow in grey. */
@Composable fun MoveListDialog(s: GameUi, reviewPly: Int?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val fields = s.position.initialFen.split(" ")
    val whiteFirst = fields.getOrNull(1) != "b"; val firstNumber = fields.getOrNull(5)?.toIntOrNull() ?: 1
    val playedSan = remember(s.position) { s.position.san }
    val takenBack = remember(s.position, s.game?.undone) {
        val all = s.timelineMoves(); if (all.size == s.position.moves.size) emptyList() else ChessPosition(s.position.initialFen, all).san.drop(s.position.moves.size)
    }
    AppAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.moves_title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            MoveListSummary(s)
            if (playedSan.isEmpty() && takenBack.isEmpty()) Text(stringResource(R.string.no_moves))
            else SelectableMoveList(playedSan, takenBack, firstNumber, whiteFirst, current = reviewPly, modifier = Modifier.padding(vertical = 4.dp))
            if (takenBack.isNotEmpty()) Text(stringResource(R.string.moves_taken_back_note), fontSize = 13.sp, color = palette.muted, modifier = Modifier.padding(top = 8.dp))
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = if (playedSan.isEmpty()) null else {
            {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(context.getString(R.string.moves_title), movesAsText(playedSan, firstNumber, whiteFirst)))
                    // Android 13 and later show their own notice for a copy.
                    if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, R.string.moves_copied, android.widget.Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.copy_moves)) }
            }
        })
}

/**
 * The game is over: the result and why, the game rating, the buddy's reaction and any new
 * stickers, then Review, Analyse (a game played without evaluation), Play again or Save & home.
 * [onStickersSeen] marks the stickers this card told about, so Home does not call them new.
 */
@Composable fun GameResultDialog(event: ResultEvent, s: GameUi, settings: AppSettings, earned: Set<Sticker>, onStickersSeen: (List<Sticker>) -> Unit,
                                 onReview: () -> Unit, onAnalyse: () -> Unit, onPlayAgain: () -> Unit, onHome: () -> Unit) {
    val res = appResources()
    AppAlertDialog(
        onDismissRequest = onReview,
        title = { Text(stringResource(resultHeadline(event.result, s.game))) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(reasonText(res, event.reason))
                Text(resultScore(res, event.result, s.game), modifier = Modifier.padding(top = 8.dp), fontWeight = FontWeight.Medium)
                // Against the computer: what the game did to the game rating, or that it did not count.
                val ratedGame = s.game
                if (ratedGame?.mode == GameMode.COMPUTER.name) {
                    val r = ratedGame.rating
                    val line = if (r != null) stringResource(R.string.rating_game_after, ratingText(r.after, if (r.provisional) 0 else PROVISIONAL), changeText(r.change))
                        else stringResource(R.string.rating_game_unrated)
                    Text(line, modifier = Modifier.padding(top = 4.dp).semantics { contentDescription = line.replace('−', '-') })
                }
                if (settings.showPlayroom) {
                    val game = s.game
                    val playerWon = event.result != "1/2-1/2" && (game?.mode != GameMode.COMPUTER.name || ((event.result == "1-0") == game.humanWhite))
                    val fresh = (earned - settings.seenStickers).sortedBy { it.ordinal }.take(3)
                    val extra = if (fresh.isEmpty()) null else stringResource(R.string.sticker_new, fresh.joinToString(", ") { res.getString(it.label) })
                    BuddyReaction(settings, earned, if (playerWon) BuddyMoment.WIN else BuddyMoment.GOOD_GAME, Modifier.padding(top = 12.dp), extra,
                        bubbleColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                    // Told once: the stickers in this card are not new on Home afterwards.
                    val told by rememberUpdatedState(fresh)
                    DisposableEffect(Unit) { onDispose { if (told.isNotEmpty()) onStickersSeen(told) } }
                }
                TextButton(onClick = onReview) { Text(stringResource(R.string.review_board)) }
                // Without evaluation during the game, the moves can still be rated now.
                if (s.canAnalyse()) TextButton(onClick = onAnalyse) { Text(stringResource(R.string.analyse_game)) }
            }
        },
        confirmButton = { TextButton(onClick = onPlayAgain) { Text(stringResource(R.string.play_again)) } },
        dismissButton = { TextButton(onClick = onHome) { Text(stringResource(R.string.save_home)) } }
    )
}
