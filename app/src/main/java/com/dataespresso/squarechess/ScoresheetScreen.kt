package com.dataespresso.squarechess

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/*
 * Scan a scoresheet (dev build first): photos or pictures of a handwritten scoresheet become a game.
 * Everything runs on the device: finding the boxes (ScoresheetImage), reading them (ScoresheetReader)
 * and turning the readings into legal moves (ScoresheetDecoder). The player then checks the marked
 * moves and saves the game, which opens like any other.
 */

/** A page photo: where it is and a small picture of it. */
private class ScanPhoto(val uri: Uri, val thumb: ImageBitmap)

/** The longest side a photo is read at; the grid finder scales it down further. */
private const val PHOTO_MAX_SIDE = 2400

/** Opens a picture the right way up (camera photos carry their turn in EXIF), at most [maxSide] pixels long. */
private fun loadBitmap(context: Context, uri: Uri, maxSide: Int): Bitmap? = runCatching {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        ?: return null
    val degrees = resolver.openInputStream(uri)?.use { input ->
        when (android.media.ExifInterface(input).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } ?: 0f
    val turned = if (degrees == 0f) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    val scale = maxSide.toFloat() / maxOf(turned.width, turned.height)
    if (scale < 1f) Bitmap.createScaledBitmap(turned, (turned.width * scale).toInt(), (turned.height * scale).toInt(), true) else turned
}.getOrNull()

private fun Bitmap.toGrey(): GreyImage {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    return GreyImage(width, height, FloatArray(pixels.size) { i ->
        val c = pixels[i]
        0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)
    })
}

/** A box as the player sees it: the levelled page's ink in that place, dark on white. */
private fun boxPicture(page: SheetPage, box: SheetBox): ImageBitmap {
    val w = box.ink.width; val h = box.ink.height
    val colours = IntArray(w * h) { i ->
        val x = box.x + i % w; val y = box.y + i / w
        val ink = if (x < page.page.width && y < page.page.height) page.page[x, y] else 0f
        val v = (255 * (1 - ink)).toInt().coerceIn(0, 255)
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    return Bitmap.createBitmap(colours, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun moveLabel(ply: Int, initialFen: String): String {
    val blackFirst = initialFen.split(" ").getOrNull(1) == "b"
    val index = ply + if (blackFirst) 1 else 0
    val number = index / 2 + (initialFen.split(" ").getOrNull(5)?.toIntOrNull() ?: 1)
    return if (index % 2 == 0) "$number." else "$number…"
}

/** A part of the levelled page as the player sees it (the header with the names). */
private fun areaPicture(page: SheetPage, area: PageArea): ImageBitmap {
    val colours = IntArray(area.width * area.height) { i ->
        val x = area.x + i % area.width; val y = area.y + i / area.width
        val ink = if (x < page.page.width && y < page.page.height) page.page[x, y] else 0f
        val v = (255 * (1 - ink)).toInt().coerceIn(0, 255)
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    return Bitmap.createBitmap(colours, area.width, area.height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * Names to offer for the players of a scanned game: the players on this device, then the names in
 * the game history (most used first). The names are never read from the photo, and stay on the device.
 */
fun scanNameSuggestions(players: List<String>, games: List<SavedGame>): List<String> {
    val fromGames = games.flatMap { listOf(it.white, it.black) }
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != "White" && it != "Black" && !it.startsWith("Computer") }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    return (players.map { it.trim() }.filter { it.isNotEmpty() } + fromGames).distinctBy { it.lowercase() }.take(12)
}

@Composable fun ScoresheetScreen(prefs: AppSettings, knownNames: List<String>, onExit: () -> Unit, onSave: (SavedGame) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    val photos = remember { mutableStateListOf<ScanPhoto>() }
    var reading by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var scan by remember { mutableStateOf<ScoresheetScan?>(null) }
    var check by remember { mutableStateOf<ScoresheetCheck?>(null) }
    // Every state of the check, the first one first: the last is shown, undo goes back one.
    val states = remember { mutableStateListOf<CheckState>() }
    var deciding by remember { mutableStateOf(false) }
    val decoder = remember { ScoresheetDecoder() }
    val reader = remember { runCatching { ScoresheetReader(context.assets.open(ScoresheetReader.ASSET).use { it.readBytes() }) }.getOrNull() }
    var pendingPhoto by remember { mutableStateOf<Uri?>(null) }
    fun clear() { scan = null; check = null; states.clear() }
    BackHandler { if (states.isNotEmpty()) clear() else onExit() }

    fun addPhoto(uri: Uri) {
        scope.launch {
            val thumb = withContext(Dispatchers.IO) { loadBitmap(context, uri, 320) }
            if (thumb == null) error = context.getString(R.string.scan_image_failed)
            else { error = null; photos += ScanPhoto(uri, thumb.asImageBitmap()) }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingPhoto; pendingPhoto = null
        if (ok && uri != null) addPhoto(uri)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris -> uris.forEach(::addPhoto) }

    /** Applies a correction off the main thread and keeps the new state. */
    fun correct(change: (ScoresheetCheck, CheckState) -> CheckState) {
        val c = check ?: return
        val current = states.lastOrNull() ?: return
        if (deciding) return
        deciding = true
        scope.launch {
            try { states += withContext(Dispatchers.Default) { change(c, current) } } finally { deciding = false }
        }
    }
    fun readAll() {
        val r = reader ?: return
        error = null; reading = 0f
        val uris = photos.map { it.uri }
        scope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    val greys = uris.map { uri -> (withContext(Dispatchers.IO) { loadBitmap(context, uri, PHOTO_MAX_SIDE) } ?: throw IllegalStateException()).toGrey() }
                    val s = ScoresheetScan.read(greys, r) { p -> scope.launch { reading = 0.8f * p } }
                    val empty = s.pages.indexOfFirst { it.boxes.isEmpty() }
                    s to empty
                }
                val (s, emptyPage) = result
                if (emptyPage >= 0) { error = context.getString(R.string.scan_no_boxes, emptyPage + 1); return@launch }
                val c = ScoresheetCheck(s.readings, decoder)
                val first = withContext(Dispatchers.Default) { c.start() }
                if (first.game.moves.isEmpty()) { error = context.getString(R.string.scan_no_moves); return@launch }
                scan = s; check = c; states.clear(); states += first
            } catch (e: IllegalStateException) {
                error = context.getString(R.string.scan_image_failed)
            } finally { reading = null }
        }
    }

    val sheet = scan; val c = check; val state = states.lastOrNull()
    if (sheet != null && c != null && state != null) {
        CheckScreen(sheet, c, state, canUndo = states.size > 1, deciding, prefs, knownNames,
            onCorrect = ::correct, onUndo = { if (!deciding && states.size > 1) states.removeAt(states.lastIndex) },
            onStartAgain = { clear(); photos.clear() }, onSave = onSave, onExit = onExit)
        return
    }

    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onExit) { Text(stringResource(R.string.scan_back)) }
        Text(stringResource(R.string.scan_title), fontFamily = FontFamily.Serif, fontSize = 30.sp)
        Text(stringResource(R.string.scan_intro))
        Text(stringResource(R.string.scan_tips), fontSize = 13.sp, color = palette.muted)
        photos.forEachIndexed { i, photo ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(photo.thumb, contentDescription = stringResource(R.string.scan_page, i + 1), modifier = Modifier.size(72.dp), contentScale = ContentScale.Fit)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.scan_page, i + 1), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                if (i > 0) TextButton(onClick = { photos.add(i - 1, photos.removeAt(i)) }) { Text(stringResource(R.string.scan_move_page_up)) }
                TextButton(onClick = { photos.removeAt(i) }) { Text(stringResource(R.string.scan_remove_page)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = reading == null, onClick = {
                val dir = File(context.cacheDir, "scans").apply { mkdirs() }
                val file = File(dir, "page-${System.currentTimeMillis()}.jpg")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                pendingPhoto = uri
                camera.launch(uri)
            }) { Text(stringResource(R.string.scan_take_photo)) }
            OutlinedButton(enabled = reading == null, onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text(stringResource(R.string.scan_choose_image)) }
        }
        val progress = reading
        if (progress != null) {
            Text(stringResource(R.string.scan_reading))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        } else if (photos.isNotEmpty() && reader != null) {
            Button(onClick = ::readAll, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_read)) }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

/** One line of the check list: a move, or a box read as no move. */
private sealed interface CheckRow {
    data class MoveRow(val move: DecodedMove) : CheckRow
    data class SkippedRow(val cell: Int, val byHand: Boolean) : CheckRow
}

/** What a dialog is open for. */
private sealed interface CheckDialog {
    data class OnMove(val ply: Int) : CheckDialog
    data class OnBox(val cell: Int) : CheckDialog
    /** Put a move in before [ply] (the number of moves: after the last one). */
    data class PutIn(val ply: Int) : CheckDialog
    /** A board for [ply]'s position; [then] says what the move played does. */
    data class Board(val ply: Int, val then: BoardUse, val cell: Int? = null) : CheckDialog
}
private enum class BoardUse { CHANGE, PUT_IN, READ_BOX }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun CheckScreen(scan: ScoresheetScan, check: ScoresheetCheck, state: CheckState, canUndo: Boolean, deciding: Boolean,
                                    prefs: AppSettings, knownNames: List<String>,
                                    onCorrect: ((ScoresheetCheck, CheckState) -> CheckState) -> Unit, onUndo: () -> Unit,
                                    onStartAgain: () -> Unit, onSave: (SavedGame) -> Unit, onExit: () -> Unit) {
    val palette = LocalPalette.current
    val game = state.game
    val pictures = remember(scan) { HashMap<Int, ImageBitmap>() }
    fun picture(cell: Int): ImageBitmap = pictures.getOrPut(cell) { scan.boxes[cell].let { b -> boxPicture(scan.pages[b.page], b.box) } }
    val header = remember(scan) { scan.pages.firstOrNull()?.let { p -> p.header?.let { areaPicture(p, it) } } }
    var dialog by remember { mutableStateOf<CheckDialog?>(null) }
    val white = stringResource(R.string.white); val black = stringResource(R.string.black)
    var whiteName by remember { mutableStateOf("") }
    var blackName by remember { mutableStateOf("") }
    val automatic = remember(game) { game.result() }
    var result by remember(game) { mutableStateOf(automatic) }
    var saveError by remember { mutableStateOf(false) }
    val doubtful = game.moves.count { it.doubtful }
    // Ink below the last move (a result, a signature) is not worth a mention.
    val lastCell = game.moves.lastOrNull { it.cell != null }?.cell ?: -1
    val rows = remember(game) {
        val list = ArrayList<Pair<Int, CheckRow>>()
        for (m in game.moves) list += (m.cell ?: m.at) * 2 + (if (m.cell == null) 0 else 1) to CheckRow.MoveRow(m)
        for (cell in game.skippedCells) if (cell < lastCell) list += cell * 2 + 1 to CheckRow.SkippedRow(cell, state.edits.boxes[cell] == NO_MOVE)
        list.sortedBy { it.first }.map { it.second }
    }

    LazyColumn(Modifier.pageWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onExit) { Text(stringResource(R.string.scan_back)) }
                    Spacer(Modifier.weight(1f))
                    if (canUndo) OutlinedButton(enabled = !deciding, onClick = onUndo) { Text(stringResource(R.string.scan_undo)) }
                }
                Text(stringResource(R.string.scan_title), fontFamily = FontFamily.Serif, fontSize = 30.sp)
                Text(stringResource(R.string.scan_summary, game.moves.size, doubtful))
                Text(stringResource(R.string.scan_check_hint), fontSize = 13.sp, color = palette.muted)
                if (state.unfit.isNotEmpty()) Text(stringResource(R.string.scan_unfit), color = MaterialTheme.colorScheme.error)
                if (deciding) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        items(rows.size, key = { i -> when (val r = rows[i]) { is CheckRow.MoveRow -> "m ${r.move.ply} ${r.move.uci} ${r.move.cell}"; is CheckRow.SkippedRow -> "s ${r.cell}" } }) { i ->
            when (val r = rows[i]) {
                is CheckRow.MoveRow -> MoveLine(r.move, game.initialFen, r.move.ply in state.updated, r.move.cell?.let { scan.boxes[it].box.struck } == true,
                    r.move.cell?.let { picture(it) }) { if (!deciding) dialog = CheckDialog.OnMove(r.move.ply) }
                is CheckRow.SkippedRow -> SkippedLine(picture(r.cell), r.byHand, scan.boxes[r.cell].box.struck) { if (!deciding) dialog = CheckDialog.OnBox(r.cell) }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 16.dp)) {
                OutlinedButton(enabled = !deciding, onClick = { dialog = CheckDialog.PutIn(game.moves.size) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.scan_insert_end))
                }
                val skipped = game.skippedCells.count { it < lastCell }
                if (skipped > 0) Text(pluralStringResource(R.plurals.scan_skipped, skipped, skipped), fontSize = 13.sp, color = palette.muted)
                Text(stringResource(R.string.scan_players), fontWeight = FontWeight.SemiBold)
                if (header != null) {
                    Text(stringResource(R.string.scan_header_hint), fontSize = 13.sp, color = palette.muted)
                    Image(header, contentDescription = stringResource(R.string.scan_header_hint), contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp).background(androidx.compose.ui.graphics.Color.White))
                }
                NameField(whiteName, stringResource(R.string.scan_white_name), knownNames) { whiteName = it }
                NameField(blackName, stringResource(R.string.scan_black_name), knownNames) { blackName = it }
                Text(stringResource(R.string.scan_names_private), fontSize = 12.sp, color = palette.muted)
                Text(stringResource(R.string.scan_result), fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (r in listOf("1-0", "0-1", "1/2-1/2", "*")) FilterChip(selected = result == r, onClick = { result = r },
                        label = { Text(if (r == "*") stringResource(R.string.scan_result_unknown) else r.replace("1/2", "½")) })
                }
                if (saveError) Text(stringResource(R.string.scan_not_legal), color = MaterialTheme.colorScheme.error)
                Button(enabled = !deciding, onClick = {
                    // Only a legal game is saved.
                    val moves = check.legalMoves(state)
                    if (moves == null) { saveError = true; return@Button }
                    val reason = if (result == automatic && result != "*") ChessPosition(game.initialFen, moves).automaticResultReason().orEmpty() else ""
                    onSave(SavedGame(id = UUID.randomUUID().toString(), mode = GameMode.PHYSICAL_BOARD_RECORDING.name, initialFen = game.initialFen,
                        moves = moves.joinToString(" "), white = whiteName.trim().ifEmpty { white }, black = blackName.trim().ifEmpty { black },
                        result = result, resultReason = reason, unrated = true))
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_save)) }
                TextButton(onClick = onStartAgain) { Text(stringResource(R.string.scan_start_again)) }
            }
        }
    }

    val close = { dialog = null }
    when (val d = dialog) {
        null -> {}
        is CheckDialog.OnMove -> {
            val m = game.moves.getOrNull(d.ply)
            if (m == null) close() else {
                val fen = remember(state, d.ply) { check.fenBefore(state, d.ply) }
                AppAlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.scan_move_label, moveLabel(m.ply, game.initialFen))) }, text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (m.cell != null) {
                            Image(picture(m.cell), contentDescription = null, modifier = Modifier.fillMaxWidth().height(90.dp).background(androidx.compose.ui.graphics.Color.White), contentScale = ContentScale.Fit)
                            Text(stringResource(R.string.scan_read_as, check.cells[m.cell].text.ifEmpty { "–" }), fontSize = 13.sp, color = palette.muted)
                            if (scan.boxes[m.cell].box.struck) Text(stringResource(R.string.scan_kind_crossed), fontSize = 13.sp, color = palette.muted)
                        } else if (!m.byHand) Text(stringResource(R.string.scan_added_note))
                        kindText(m, m.ply in state.updated)?.let { Text(it, color = palette.accent) }
                        Text(stringResource(R.string.scan_now, m.san), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        val others = m.options.filter { it.uci != m.uci }.take(4)
                        if (others.isNotEmpty()) {
                            Text(stringResource(R.string.scan_other_moves), fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (o in others) OutlinedButton(onClick = { close(); onCorrect { c, s -> c.change(s, d.ply, o.san) } }) {
                                    Text(o.san, fontSize = 17.sp)
                                }
                            }
                        }
                        TypeMove(fen) { san -> close(); onCorrect { c, s -> c.change(s, d.ply, san) } }
                        TextButton(onClick = { dialog = CheckDialog.Board(d.ply, BoardUse.CHANGE) }) { Text(stringResource(R.string.scan_on_board)) }
                        TextButton(onClick = { dialog = CheckDialog.PutIn(d.ply) }) { Text(stringResource(R.string.scan_insert_before)) }
                        TextButton(onClick = { close(); onCorrect { c, s -> c.delete(s, d.ply) } }) { Text(stringResource(R.string.scan_delete_move)) }
                    }
                }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } })
            }
        }
        is CheckDialog.OnBox -> {
            val ply = remember(state, d.cell) { check.plyAtBox(state, d.cell) }
            val fen = remember(state, d.cell) { check.fenBefore(state, ply) }
            val options = remember(state, d.cell) { check.optionsForBox(state, d.cell) }
            AppAlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.scan_read_box_as)) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Image(picture(d.cell), contentDescription = null, modifier = Modifier.fillMaxWidth().height(90.dp).background(androidx.compose.ui.graphics.Color.White), contentScale = ContentScale.Fit)
                    Text(stringResource(R.string.scan_read_as, check.cells[d.cell].text.ifEmpty { "–" }), fontSize = 13.sp, color = palette.muted)
                    if (scan.boxes[d.cell].box.struck) Text(stringResource(R.string.scan_kind_crossed), fontSize = 13.sp, color = palette.muted)
                    Text(stringResource(R.string.scan_box_move, moveLabel(ply, game.initialFen)))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (o in options.take(4)) OutlinedButton(onClick = { close(); onCorrect { c, s -> c.readBox(s, d.cell, o.san) } }) { Text(o.san, fontSize = 17.sp) }
                    }
                    TypeMove(fen) { san -> close(); onCorrect { c, s -> c.readBox(s, d.cell, san) } }
                    TextButton(onClick = { dialog = CheckDialog.Board(ply, BoardUse.READ_BOX, d.cell) }) { Text(stringResource(R.string.scan_on_board)) }
                }
            }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } })
        }
        is CheckDialog.PutIn -> {
            val fen = remember(state, d.ply) { check.fenBefore(state, d.ply) }
            AppAlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.scan_insert_title, moveLabel(d.ply, game.initialFen))) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.scan_insert_hint))
                    TypeMove(fen) { san -> close(); onCorrect { c, s -> c.insert(s, d.ply, san) } }
                    TextButton(onClick = { dialog = CheckDialog.Board(d.ply, BoardUse.PUT_IN) }) { Text(stringResource(R.string.scan_on_board)) }
                }
            }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
        }
        is CheckDialog.Board -> {
            val fen = remember(state, d.ply) { check.fenBefore(state, d.ply) }
            val before = remember(fen) { ChessPosition(fen) }
            AppAlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.scan_move_label, moveLabel(d.ply, game.initialFen))) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.scan_board_hint))
                    ChessBoard(before, flip = before.board.sideToMove == com.github.bhlangonijr.chesslib.Side.BLACK, interactive = true,
                        lastMove = game.moves.getOrNull(d.ply - 1)?.uci, modifier = Modifier.fillMaxWidth().aspectRatio(1f), prefs = prefs) { uci ->
                        close()
                        when (d.then) {
                            BoardUse.CHANGE -> onCorrect { c, s -> c.change(s, d.ply, uci) }
                            BoardUse.PUT_IN -> onCorrect { c, s -> c.insert(s, d.ply, uci) }
                            BoardUse.READ_BOX -> d.cell?.let { cell -> onCorrect { c, s -> c.readBox(s, cell, uci) } }
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
        }
    }
}

/** A move in the check list: its number, the box it was read from, the move and how it came about. */
@Composable private fun MoveLine(m: DecodedMove, initialFen: String, updated: Boolean, struck: Boolean, picture: ImageBitmap?, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(Modifier.fillMaxWidth().clip(shape)
        .then(when {
            m.byHand -> Modifier.border(3.dp, palette.text, shape)
            m.doubtful || updated -> Modifier.border(2.dp, palette.accent, shape)
            else -> Modifier
        })
        .card(palette).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(moveLabel(m.ply, initialFen), modifier = Modifier.width(52.dp), color = palette.muted)
        Box(Modifier.width(120.dp).height(44.dp).background(androidx.compose.ui.graphics.Color.White), contentAlignment = Alignment.CenterStart) {
            if (picture != null) Image(picture, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.san, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            kindText(m, updated)?.let { Text(it, fontSize = 12.sp, color = if (m.byHand) palette.text else palette.accent, fontWeight = if (m.byHand) FontWeight.SemiBold else null) }
            if (struck) Text(stringResource(R.string.scan_kind_crossed), fontSize = 12.sp, color = palette.muted)
        }
    }
}

/** A box read as no move, between the moves: tap to read it as one. */
@Composable private fun SkippedLine(picture: ImageBitmap, byHand: Boolean, struck: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(Modifier.fillMaxWidth().clip(shape).then(if (byHand) Modifier.border(3.dp, palette.text, shape) else Modifier)
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(52.dp))
        Box(Modifier.width(120.dp).height(36.dp).background(androidx.compose.ui.graphics.Color.White), contentAlignment = Alignment.CenterStart) {
            Image(picture, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(if (byHand) R.string.scan_box_taken_out else R.string.scan_box_skipped), fontSize = 13.sp, color = palette.muted)
            if (struck) Text(stringResource(R.string.scan_kind_crossed), fontSize = 12.sp, color = palette.muted)
        }
    }
}

/** A field to type a move in, read leniently against the position [fen]; [onMove] gets its SAN. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun TypeMove(fen: String, onMove: (String) -> Unit) {
    var text by remember(fen) { mutableStateOf("") }
    var answer by remember(fen) { mutableStateOf<TypedMove?>(null) }
    var typed by remember(fen) { mutableStateOf("") }
    fun use() {
        val a = readTypedMove(text, fen)
        typed = text.trim(); answer = a
        if (a is TypedMove.Found) onMove(a.san)
    }
    // The answer above the field, where the on-screen keyboard does not cover it.
    when (val a = answer) {
        is TypedMove.NotLegal -> Text(stringResource(R.string.scan_type_not_legal, typed), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        is TypedMove.Unreadable -> Text(stringResource(R.string.scan_type_unreadable, typed), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        is TypedMove.Several -> {
            Text(stringResource(R.string.scan_type_several, typed), fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (o in a.options) OutlinedButton(onClick = { onMove(o.san) }) { Text(o.san) }
            }
        }
        else -> {}
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(text, { text = it.take(12); answer = null }, singleLine = true, label = { Text(stringResource(R.string.scan_type_label)) },
            isError = answer is TypedMove.NotLegal || answer is TypedMove.Unreadable,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { use() }), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Button(enabled = text.isNotBlank(), onClick = ::use) { Text(stringResource(R.string.scan_type_use)) }
    }
}

/** A name field with the names this device knows offered below it. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun NameField(value: String, label: String, known: List<String>, onChange: (String) -> Unit) {
    OutlinedTextField(value, { onChange(it.take(60)) }, singleLine = true, label = { Text(label) }, modifier = Modifier.fillMaxWidth())
    val typed = value.trim()
    val offered = known.filter { it != typed && (typed.isEmpty() || it.contains(typed, ignoreCase = true)) }.take(6)
    if (offered.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (n in offered) SuggestionChip(onClick = { onChange(n) }, label = { Text(n) })
    }
}

@Composable private fun kindText(m: DecodedMove, updated: Boolean): String? = when {
    m.kind == DecodedKind.CHOSEN -> stringResource(R.string.scan_kind_chosen)
    updated -> stringResource(R.string.scan_kind_updated)
    m.kind == DecodedKind.GUESSED -> stringResource(R.string.scan_kind_guessed)
    m.kind == DecodedKind.ADDED -> stringResource(R.string.scan_kind_added)
    m.doubtful -> stringResource(R.string.scan_kind_unclear)
    else -> null
}
