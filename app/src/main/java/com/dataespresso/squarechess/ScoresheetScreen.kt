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
import androidx.compose.foundation.lazy.itemsIndexed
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

@Composable fun ScoresheetScreen(prefs: AppSettings, onExit: () -> Unit, onSave: (SavedGame) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    val photos = remember { mutableStateListOf<ScanPhoto>() }
    var reading by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var scan by remember { mutableStateOf<ScoresheetScan?>(null) }
    var decoded by remember { mutableStateOf<DecodedGame?>(null) }
    var fixed by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var deciding by remember { mutableStateOf(false) }
    val decoder = remember { ScoresheetDecoder() }
    val reader = remember { runCatching { ScoresheetReader(context.assets.open(ScoresheetReader.ASSET).use { it.readBytes() }) }.getOrNull() }
    var pendingPhoto by remember { mutableStateOf<Uri?>(null) }
    BackHandler { if (decoded != null) { decoded = null; scan = null; fixed = emptyMap() } else onExit() }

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

    fun redecode(newFixed: Map<Int, String>) {
        val s = scan ?: return
        fixed = newFixed; deciding = true
        scope.launch {
            decoded = withContext(Dispatchers.Default) { decoder.decode(s.readings, edits = SheetEdits(boxes = newFixed)) }
            deciding = false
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
                val game = withContext(Dispatchers.Default) { decoder.decode(s.readings) }
                if (game.moves.isEmpty()) { error = context.getString(R.string.scan_no_moves); return@launch }
                scan = s; fixed = emptyMap(); decoded = game
            } catch (e: IllegalStateException) {
                error = context.getString(R.string.scan_image_failed)
            } finally { reading = null }
        }
    }

    val game = decoded; val sheet = scan
    if (game != null && sheet != null) {
        CheckScreen(sheet, game, deciding, prefs, onFix = { cell, uci -> redecode(fixed + (cell to uci)) },
            onStartAgain = { decoded = null; scan = null; fixed = emptyMap(); photos.clear() },
            onSave = onSave, onExit = onExit)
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

@Composable private fun CheckScreen(scan: ScoresheetScan, game: DecodedGame, deciding: Boolean, prefs: AppSettings,
                                    onFix: (Int, String) -> Unit, onStartAgain: () -> Unit, onSave: (SavedGame) -> Unit, onExit: () -> Unit) {
    val palette = LocalPalette.current
    val pictures = remember(scan) { HashMap<Int, ImageBitmap>() }
    fun picture(cell: Int): ImageBitmap = pictures.getOrPut(cell) { scan.boxes[cell].let { b -> boxPicture(scan.pages[b.page], b.box) } }
    var open by remember { mutableStateOf<DecodedMove?>(null) }
    var board by remember { mutableStateOf<DecodedMove?>(null) }
    val white = stringResource(R.string.white); val black = stringResource(R.string.black)
    var whiteName by remember { mutableStateOf("") }
    var blackName by remember { mutableStateOf("") }
    val automatic = remember(game) { game.result() }
    var result by remember(game) { mutableStateOf(automatic) }
    val doubtful = game.moves.count { it.doubtful }

    LazyColumn(Modifier.pageWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
                TextButton(onClick = onExit) { Text(stringResource(R.string.scan_back)) }
                Text(stringResource(R.string.scan_title), fontFamily = FontFamily.Serif, fontSize = 30.sp)
                Text(stringResource(R.string.scan_summary, game.moves.size, doubtful))
                Text(stringResource(R.string.scan_check_hint), fontSize = 13.sp, color = palette.muted)
                if (deciding) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        itemsIndexed(game.moves, key = { i, m -> "$i ${m.uci} ${m.cell}" }) { _, m ->
            val shape = RoundedCornerShape(10.dp)
            Row(Modifier.fillMaxWidth().clip(shape)
                .then(if (m.doubtful) Modifier.border(2.dp, palette.accent, shape) else Modifier)
                .card(palette).clickable { open = m }.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(moveLabel(m.ply, game.initialFen), modifier = Modifier.width(52.dp), color = palette.muted)
                Box(Modifier.width(120.dp).height(44.dp).background(androidx.compose.ui.graphics.Color.White), contentAlignment = Alignment.CenterStart) {
                    if (m.cell != null) Image(picture(m.cell), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.san, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    kindText(m)?.let { Text(it, fontSize = 12.sp, color = palette.accent) }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 16.dp)) {
                // Ink below the last move (a result, a signature) is not worth a mention.
                val lastCell = game.moves.lastOrNull { it.cell != null }?.cell ?: -1
                val skipped = game.skippedCells.count { it < lastCell }
                if (skipped > 0) Text(pluralStringResource(R.plurals.scan_skipped, skipped, skipped), fontSize = 13.sp, color = palette.muted)
                OutlinedTextField(whiteName, { whiteName = it.take(60) }, singleLine = true, label = { Text(stringResource(R.string.scan_white_name)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(blackName, { blackName = it.take(60) }, singleLine = true, label = { Text(stringResource(R.string.scan_black_name)) }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.scan_result), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (r in listOf("1-0", "0-1", "1/2-1/2", "*")) FilterChip(selected = result == r, onClick = { result = r },
                        label = { Text(if (r == "*") stringResource(R.string.scan_result_unknown) else r.replace("1/2", "½")) })
                }
                Button(enabled = !deciding, onClick = {
                    val reason = if (result == automatic && result != "*") ChessPosition(game.initialFen, game.uci).automaticResultReason().orEmpty() else ""
                    onSave(SavedGame(id = UUID.randomUUID().toString(), mode = GameMode.PHYSICAL_BOARD_RECORDING.name, initialFen = game.initialFen,
                        moves = game.uci.joinToString(" "), white = whiteName.trim().ifEmpty { white }, black = blackName.trim().ifEmpty { black },
                        result = result, resultReason = reason, unrated = true))
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_save)) }
                TextButton(onClick = onStartAgain) { Text(stringResource(R.string.scan_start_again)) }
            }
        }
    }

    open?.let { m ->
        val close = { open = null }
        AppAlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.scan_move_label, moveLabel(m.ply, game.initialFen))) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (m.cell != null) {
                    Image(picture(m.cell), contentDescription = null, modifier = Modifier.fillMaxWidth().height(90.dp).background(androidx.compose.ui.graphics.Color.White), contentScale = ContentScale.Fit)
                    Text(stringResource(R.string.scan_read_as, scan.boxes[m.cell].reading.text.ifEmpty { "–" }), fontSize = 13.sp, color = palette.muted)
                } else Text(stringResource(R.string.scan_added_note))
                kindText(m)?.let { Text(it, color = palette.accent) }
                if (m.cell != null) {
                    Text(stringResource(R.string.scan_other_moves), fontWeight = FontWeight.SemiBold)
                    for (o in m.options.take(5)) {
                        val pct = (o.probability * 100).toInt()
                        TextButton(onClick = { onFix(m.cell, o.uci); close() }, enabled = o.uci != m.uci) {
                            Text("${o.san}   ${if (pct < 1) "<1" else pct.toString()} %", fontSize = 18.sp)
                        }
                    }
                    TextButton(onClick = { board = m; close() }) { Text(stringResource(R.string.scan_on_board)) }
                    TextButton(onClick = { onFix(m.cell, NO_MOVE); close() }) { Text(stringResource(R.string.scan_not_a_move)) }
                }
            }
        }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } })
    }
    board?.let { m ->
        val close = { board = null }
        val before = remember(m, game) { ChessPosition(game.initialFen, game.uci.take(m.ply)) }
        AppAlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.scan_move_label, moveLabel(m.ply, game.initialFen))) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.scan_board_hint))
                ChessBoard(before, flip = before.board.sideToMove == com.github.bhlangonijr.chesslib.Side.BLACK, interactive = true,
                    lastMove = game.uci.getOrNull(m.ply - 1), modifier = Modifier.fillMaxWidth().aspectRatio(1f), prefs = prefs) { uci ->
                    m.cell?.let { onFix(it, uci) }; close()
                }
            }
        }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable private fun kindText(m: DecodedMove): String? = when {
    m.kind == DecodedKind.GUESSED -> stringResource(R.string.scan_kind_guessed)
    m.kind == DecodedKind.ADDED -> stringResource(R.string.scan_kind_added)
    m.kind == DecodedKind.CHOSEN -> stringResource(R.string.scan_kind_chosen)
    m.doubtful -> stringResource(R.string.scan_kind_unclear)
    else -> null
}
