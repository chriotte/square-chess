package com.dataespresso.squarechess

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/*
 * My puzzles: puzzles players make, on squarechess.org (site/api/puzzles.php in the web repo). A player
 * sets up a position (the position editor), plays the solution here, picks the goal and, if they like,
 * a theme as the hint, and saves it to their account. Puzzles can be gathered into sets; a link opens a
 * puzzle or set for anyone (on the website), and friends can send each other puzzles. No free text: the
 * title comes from the side to play and the goal. They never change the rating. Play Store app only.
 */

data class MyPuzzle(val code: String, val fen: String, val moves: List<String>, val goal: String, val hint: String?,
                    val author: String?, val updated: Long) {
    fun toPuzzle(): Puzzle = customPuzzle(code, fen, moves, goal, hint, author)
    companion object {
        fun fromJson(j: JSONObject) = MyPuzzle(j.optString("code"), j.optString("fen"),
            j.optJSONArray("moves")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
            j.optString("goal", "best"), j.optStringOrNull("hint"), j.optStringOrNull("author"), j.optLong("updated"))
    }
}
data class PuzzleSetInfo(val code: String, val name: String, val number: Int, val puzzles: List<MyPuzzle>, val author: String?) {
    companion object {
        fun fromJson(j: JSONObject) = PuzzleSetInfo(j.optString("code"), j.optString("name", "mixed"), j.optInt("number", 1),
            j.optJSONArray("puzzles")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map(MyPuzzle::fromJson) }.orEmpty(),
            j.optStringOrNull("author"))
    }
}
data class PuzzleInboxItem(val id: Long, val from: String?, val seen: Boolean, val puzzle: MyPuzzle?, val set: PuzzleSetInfo?)
data class MyPuzzlesData(val puzzles: List<MyPuzzle>, val sets: List<PuzzleSetInfo>)

/** A puzzle or set to solve: what the puzzle screen plays, in order. */
data class CustomRun(val code: String, val isSet: Boolean, val name: String?, val number: Int, val author: String?, val puzzles: List<MyPuzzle>)

val MY_PUZZLE_GOALS = listOf("mate", "win", "best")
/** The themes a maker can pick as the hint (the server's list: the themes, not "mate in n"). */
val MY_PUZZLE_HINTS: List<String> get() = TRAINING_TAGS.filter { !it.startsWith("mateIn") }
val MY_PUZZLE_SET_NAMES: List<String> get() = listOf("mixed") + MY_PUZZLE_HINTS

/** A code as typed or pasted: "abcd-efgh" or a whole link. */
fun puzzleCodeOf(text: String): String {
    val s = Regex("/p/([A-Za-z0-9-]+)").find(text)?.groupValues?.get(1) ?: text
    return s.filter { it.isLetterOrDigit() }.uppercase().take(8)
}
fun puzzleCodeText(code: String) = if (code.length == 8) code.take(4) + "-" + code.drop(4) else code
/** The link anyone can open: squarechess.org/p/CODE (the website's browser version, or this app). */
fun puzzleShareLink(code: String) = "${SignInConfig.server}/p/$code"
/** The code in a puzzle link that opened the app, or null when [uri] is not one. */
fun puzzleCodeFromLink(scheme: String?, host: String?, path: String?): String? {
    if (scheme != "https" || host != "squarechess.org") return null
    val code = Regex("^/p/([A-Za-z0-9-]{8,9})/?$").find(path.orEmpty())?.groupValues?.get(1) ?: return null
    return puzzleCodeOf(code).takeIf { it.length == 8 }
}

class MyPuzzlesApi(private val api: SyncApi, private val token: String?) {
    private fun get(path: String) = api.call("GET", path, token)
    private fun post(path: String, body: JSONObject) = api.call("POST", path, token, body.toString(), "application/json")
    fun mine(): MyPuzzlesData = get("puzzles/mine").let { j ->
        MyPuzzlesData(j.optJSONArray("puzzles").objects().map(MyPuzzle::fromJson), j.optJSONArray("sets").objects().map(PuzzleSetInfo::fromJson))
    }
    fun save(code: String?, fen: String, moves: List<String>, goal: String, hint: String?, set: String?): MyPuzzle =
        MyPuzzle.fromJson(post("puzzles/save", JSONObject().put("fen", fen).put("moves", JSONArray(moves)).put("goal", goal)
            .put("hint", hint ?: JSONObject.NULL).apply { code?.let { put("code", it) }; set?.let { put("set", it) } }).getJSONObject("puzzle"))
    fun delete(code: String) { post("puzzles/delete", JSONObject().put("code", code)) }
    fun saveSet(code: String?, name: String, puzzles: List<String>? = null): PuzzleSetInfo =
        PuzzleSetInfo.fromJson(post("puzzles/set/save", JSONObject().put("name", name).apply {
            code?.let { put("code", it) }; puzzles?.let { put("puzzles", JSONArray(it)) } }).getJSONObject("set"))
    fun deleteSet(code: String) { post("puzzles/set/delete", JSONObject().put("code", code)) }
    /** A puzzle or set by its code; anyone can open one. */
    fun open(code: String): CustomRun = get("puzzles/get?code=${puzzleCodeOf(code)}").let { j ->
        j.optJSONObject("set")?.let { PuzzleSetInfo.fromJson(it) }?.let { CustomRun(it.code, true, it.name, it.number, it.author, it.puzzles) }
            ?: MyPuzzle.fromJson(j.getJSONObject("puzzle")).let { CustomRun(it.code, false, null, 1, it.author, listOf(it)) }
    }
    /** True when sent, false when this friend already had it from you. */
    fun send(to: String, code: String): Boolean = post("puzzles/send", JSONObject().put("to", to).put("code", code)).optBoolean("sent")
    fun inbox(): List<PuzzleInboxItem> = get("puzzles/inbox").optJSONArray("inbox").objects().map { j ->
        PuzzleInboxItem(j.optLong("id"), j.optStringOrNull("from"), j.optBoolean("seen"),
            j.optJSONObject("puzzle")?.let(MyPuzzle::fromJson), j.optJSONObject("set")?.let(PuzzleSetInfo::fromJson))
    }
    fun markSeen(ids: List<Long>) { post("puzzles/inbox", JSONObject().put("seen", JSONArray(ids))) }
    fun removeFromInbox(ids: List<Long>) { post("puzzles/inbox", JSONObject().put("remove", JSONArray(ids))) }
}
private fun JSONArray?.objects(): List<JSONObject> = this?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

fun myPuzzlesApi(sync: SyncManager): MyPuzzlesApi = MyPuzzlesApi(sync.webApi, sync.token)

// ---- Words ------------------------------------------------------------------------------------

/** "Mate in 2", "Win material", "Find the best move". */
@Composable fun puzzleGoalText(goal: String, moves: Int): String = when (goal) {
    "mate" -> pluralStringResource(R.plurals.mp_title_mate, (moves + 1) / 2, (moves + 1) / 2)
    "win" -> stringResource(R.string.mp_goal_win)
    else -> stringResource(R.string.mp_goal_best)
}
/** "White to play · Mate in 2". */
@Composable fun myPuzzleTitle(fen: String, moves: Int, goal: String): String =
    stringResource(if (fen.split(' ').getOrNull(1) == "b") R.string.mp_title_black else R.string.mp_title_white) + " · " + puzzleGoalText(goal, moves)
@Composable fun myPuzzleTitle(p: MyPuzzle) = myPuzzleTitle(p.fen, p.moves.size, p.goal)
@Composable fun themeText(tag: String): String = tagName(tag)?.let { stringResource(it) } ?: tag
/** "Forks 2", "Puzzles 1". */
@Composable fun puzzleSetName(name: String?, number: Int): String =
    (if (name == null || name == "mixed") stringResource(R.string.puzzles) else themeText(name)) + " " + number

@Composable private fun callProblem(e: Throwable): String = when {
    e is SyncError.Offline -> stringResource(R.string.mp_offline)
    e is SyncError.SignedOut -> stringResource(R.string.sync_problem_session)
    (e as? SyncError.Server)?.code == "no_puzzle" -> stringResource(R.string.mp_no_puzzle)
    (e as? SyncError.Server)?.code == "set_full" -> stringResource(R.string.mp_set_full)
    (e as? SyncError.Server)?.code == "not_friends" -> stringResource(R.string.mp_no_friends)
    else -> (e as? SyncError)?.serverMessage ?: stringResource(R.string.mp_offline)
}

@Composable private fun PageHeader(back: String, title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text(back) }
        Spacer(Modifier.width(8.dp))
        Text(title, fontFamily = FontFamily.Serif, fontSize = 24.sp, modifier = Modifier.semantics { heading() })
    }
}

// ---- Sharing ----------------------------------------------------------------------------------

/** Sharing a puzzle or set: Share (the system sheet), Copy link, and Send to a friend. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun PuzzleSharePanel(sync: SyncManager, code: String, title: String, isSet: Boolean, onSolve: (() -> Unit)? = null) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val link = puzzleShareLink(code)
    var friends by remember(code) { mutableStateOf<List<String>?>(null) }
    var status by remember(code) { mutableStateOf<String?>(null) }
    var problem by remember(code) { mutableStateOf<Throwable?>(null) }
    val copied = stringResource(R.string.mp_link_copied)
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = palette.card)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text("${puzzleCodeText(code)} · ${stringResource(R.string.mp_shared_note)}", fontSize = 13.sp, color = palette.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "$title\n$link"), null))
                }) { Text(stringResource(R.string.mp_share)) }
                OutlinedButton(onClick = {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(title, link))
                    status = copied
                }) { Text(stringResource(R.string.mp_copy_link)) }
                if (friends == null) OutlinedButton(onClick = {
                    scope.launch {
                        problem = null
                        runCatching { withContext(Dispatchers.IO) { sync.token?.let { OnlineApi(sync.webApi, it).friends().friends }.orEmpty() } }
                            .onSuccess { friends = it }.onFailure { problem = it }
                    }
                }) { Text(stringResource(R.string.mp_send)) }
                onSolve?.let { OutlinedButton(onClick = it) { Text(stringResource(if (isSet) R.string.mp_set_play else R.string.mp_solve)) } }
            }
            friends?.let { list ->
                if (list.isEmpty()) Text(stringResource(R.string.mp_no_friends), color = palette.muted)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val sentTo = { name: String -> context.getString(R.string.mp_sent, name) }
                    list.forEach { name ->
                        AssistChip(onClick = {
                            scope.launch {
                                runCatching { withContext(Dispatchers.IO) { myPuzzlesApi(sync).send(name, code) } }
                                    .onSuccess { status = sentTo(name) }.onFailure { problem = it }
                            }
                        }, label = { Text("${stringResource(R.string.mp_send)}: $name") })
                    }
                }
            }
            status?.let { Text(it, color = palette.muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            problem?.let { Text(callProblem(it), color = MaterialTheme.colorScheme.error) }
        }
    }
}

// ---- Making a puzzle --------------------------------------------------------------------------

/**
 * Make a puzzle from [fen] (the solver to move), or change one of the player's own ([editing]). The
 * maker plays the line on the board, both sides, ending with the solver's move; picks the goal (Mate
 * only when the line mates), a theme as the hint, and a set.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun PuzzleMakerScreen(sync: SyncManager, signedIn: Boolean, fen: String, editing: MyPuzzle?, editingCode: String?, prefs: AppSettings,
                                  onBack: () -> Unit, onSignIn: () -> Unit, onChangePosition: (String) -> Unit,
                                  onSolve: (CustomRun) -> Unit, onMakeAnother: (String) -> Unit) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val start = editing?.fen ?: fen
    var line by rememberSaveable(start) { mutableStateOf(editing?.moves.orEmpty()) }
    var goal by rememberSaveable(start) { mutableStateOf(editing?.goal) }
    var hint by rememberSaveable(start) { mutableStateOf(editing?.hint) }
    var setCode by rememberSaveable(start) { mutableStateOf<String?>(null) }
    var sets by remember { mutableStateOf<List<PuzzleSetInfo>>(emptyList()) }
    var saved by remember(start) { mutableStateOf<MyPuzzle?>(null) }
    // The puzzle this page writes to: the one being changed, or the one it already saved. Kept when the
    // screen turns (the puzzle itself is fetched again), so saving again changes it instead of making a copy.
    var savedCode by rememberSaveable(start) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Throwable?>(null) }
    val position = remember(start, line) { ChessPosition(start, line) }
    val mates = position.board.isMated
    val ends = line.size % 2 == 1
    val over = position.automaticResult() != null
    val white = start.split(' ').getOrNull(1) != "b"
    LaunchedEffect(signedIn) {
        if (signedIn) runCatching { withContext(Dispatchers.IO) { myPuzzlesApi(sync).mine() } }.onSuccess { data ->
            sets = data.sets
            if (editing != null && setCode == null) setCode = data.sets.firstOrNull { s -> s.puzzles.any { it.code == editing.code } }?.code
        }
    }
    fun play(uci: String) {
        if (saved != null || over) return
        val move = position.resolve(uci) ?: return
        val next = line + move.toString()
        line = next
        val nowMates = ChessPosition(start, next).board.isMated
        if (nowMates) goal = "mate" else if (goal == "mate") goal = null
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        val wide = maxWidth > maxHeight * 1.15f
        // A phone scrolls the whole page (board, line and choices); a wide screen keeps the board beside them.
        val boardSide = if (wide) minOf(maxHeight - 64.dp, maxWidth * 0.55f) else minOf(maxWidth, maxHeight * 0.6f).coerceAtLeast(200.dp)
        val board = @Composable {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(if (white) R.string.mp_title_white else R.string.mp_title_black), fontWeight = FontWeight.Bold)
                Box(Modifier.size(boardSide)) {
                    ChessBoard(position, !white, saved == null && !over, line.lastOrNull(), Modifier.fillMaxSize(), prefs) { play(it) }
                }
            }
        }
        val controls = @Composable { mod: Modifier ->
            Column(mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!signedIn) {
                    Text(stringResource(R.string.mp_sign_in))
                    Button(onClick = onSignIn) { Text(stringResource(R.string.sync_sign_in)) }
                }
                val done = saved
                if (done != null) {
                    PuzzleSharePanel(sync, done.code, myPuzzleTitle(done), false, onSolve = { onSolve(CustomRun(done.code, false, null, 1, null, listOf(done))) })
                    Text(stringResource(R.string.mp_saved), color = palette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onMakeAnother(start) }) { Text(stringResource(R.string.mp_make)) }
                        TextButton(onClick = onBack) { Text(stringResource(R.string.mp_title)) }
                    }
                    return@Column
                }
                Text(stringResource(R.string.mp_make_help), fontSize = 14.sp)
                Text(stringResource(R.string.mp_solution), fontWeight = FontWeight.Bold)
                if (line.isEmpty()) Text(stringResource(R.string.mp_solution_empty), color = palette.muted)
                else {
                    val san = remember(start, line) { position.san }
                    line.indices.forEach { i ->
                        Text("${i + 1}. ${stringResource(if (i % 2 == 0) R.string.mp_your_move else R.string.mp_reply)} ${san.getOrElse(i) { line[i] }}",
                            fontWeight = if (i % 2 == 0) FontWeight.Bold else FontWeight.Normal)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = line.isNotEmpty(), onClick = {
                        line = line.dropLast(1); if (goal == "mate" && !ChessPosition(start, line).board.isMated) goal = null
                    }) { Text(stringResource(R.string.mp_undo)) }
                    OutlinedButton(onClick = { onChangePosition(start) }) { Text(stringResource(R.string.mp_edit_position)) }
                }
                if (!signedIn) return@Column
                Text(stringResource(R.string.mp_goal), fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MY_PUZZLE_GOALS.forEach { g ->
                        FilterChip(selected = goal == g, enabled = g != "mate" || mates, onClick = { goal = g },
                            label = { Text(stringResource(when (g) { "mate" -> R.string.mp_goal_mate; "win" -> R.string.mp_goal_win; else -> R.string.mp_goal_best })) })
                    }
                }
                Choice(stringResource(R.string.mp_hint_label), hint?.let { themeText(it) } ?: stringResource(R.string.mp_hint_none),
                    listOf(null to stringResource(R.string.mp_hint_none)) + MY_PUZZLE_HINTS.map { it to themeText(it) }) { hint = it }
                if (sets.isNotEmpty()) Choice(stringResource(R.string.mp_set_add),
                    sets.firstOrNull { it.code == setCode }?.let { puzzleSetName(it.name, it.number) } ?: stringResource(R.string.mp_set_none),
                    listOf(null to stringResource(R.string.mp_set_none)) + sets.map { it.code to puzzleSetName(it.name, it.number) }) { setCode = it }
                val issue = when {
                    line.isEmpty() -> null
                    !ends -> stringResource(R.string.mp_need_end)
                    goal == "mate" && !mates -> stringResource(R.string.mp_mate_needed)
                    else -> null
                }
                if (ends && goal != null) Text(myPuzzleTitle(start, line.size, goal!!), fontWeight = FontWeight.Bold)
                issue?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                problem?.let { Text(callProblem(it), color = MaterialTheme.colorScheme.error) }
                Button(enabled = ends && goal != null && issue == null && !saving, modifier = Modifier.fillMaxWidth(), onClick = {
                    saving = true; problem = null
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { myPuzzlesApi(sync).save(editing?.code ?: editingCode ?: savedCode, start, line, goal!!, hint, setCode) } }
                            .onSuccess { saved = it; savedCode = it.code }.onFailure { problem = it }
                        saving = false
                    }
                }) { Text(stringResource(R.string.mp_save)) }
                Text(stringResource(R.string.mp_not_rated), fontSize = 13.sp, color = palette.muted)
            }
        }
        Column {
            PageHeader("‹ " + stringResource(R.string.mp_title), stringResource(R.string.mp_make), onBack)
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { board(); controls(Modifier.weight(1f).verticalScroll(rememberScrollState())) }
            else Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                board(); controls(Modifier.fillMaxWidth())
            }
        }
    }
}

/** A labelled drop-down of [options] (value to label): a button showing the choice, and a menu. */
@Composable private fun <T> Choice(label: String, shown: String, options: List<Pair<T, String>>, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 13.sp, color = LocalPalette.current.muted)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("$shown  ▾") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (value, text) -> DropdownMenuItem(text = { Text(text) }, onClick = { onPick(value); open = false }) }
            }
        }
    }
}

// ---- My puzzles -------------------------------------------------------------------------------

/**
 * My puzzles: puzzles friends sent, the player's own puzzles and sets (solve, share, change, delete,
 * put in a set), and a box for a puzzle's code or link.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun MyPuzzlesScreen(sync: SyncManager, signedIn: Boolean, onExit: () -> Unit, onSignIn: () -> Unit, onMake: () -> Unit,
                                onEdit: (MyPuzzle) -> Unit, onSolve: (CustomRun) -> Unit) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<MyPuzzlesData?>(null) }
    var inbox by remember { mutableStateOf<List<PuzzleInboxItem>>(emptyList()) }
    var problem by remember { mutableStateOf<Throwable?>(null) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var codeText by rememberSaveable { mutableStateOf("") }
    var codeProblem by remember { mutableStateOf<Throwable?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(signedIn, reload) {
        if (!signedIn) return@LaunchedEffect
        runCatching { withContext(Dispatchers.IO) { myPuzzlesApi(sync).let { it.mine() to it.inbox() } } }
            .onSuccess { (mine, received) -> data = mine; inbox = received; problem = null }.onFailure { problem = it }
    }
    fun act(call: (MyPuzzlesApi) -> Unit) = scope.launch {
        runCatching { withContext(Dispatchers.IO) { call(myPuzzlesApi(sync)) } }.onFailure { problem = it }
        reload++
    }
    fun openCode(code: String, inboxId: Long? = null) = scope.launch {
        codeProblem = null
        runCatching { withContext(Dispatchers.IO) {
            val api = myPuzzlesApi(sync)
            inboxId?.let { id -> runCatching { api.markSeen(listOf(id)) } }
            api.open(code)
        } }.onSuccess { if (it.puzzles.isEmpty()) codeProblem = SyncError.Server("no_puzzle", 404) else onSolve(it) }.onFailure { codeProblem = it }
    }

    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("‹ " + stringResource(R.string.puzzles), stringResource(R.string.mp_title), onExit)
        if (!signedIn) {
            Text(stringResource(R.string.mp_sign_in))
            Button(onClick = onSignIn) { Text(stringResource(R.string.sync_sign_in)) }
        }
        problem?.let { Text(callProblem(it), color = MaterialTheme.colorScheme.error) }
        val d = data
        if (signedIn && d == null && problem == null) Text("…", color = palette.muted)
        if (inbox.isNotEmpty()) {
            Text(stringResource(R.string.mp_from_friends), fontFamily = FontFamily.Serif, fontSize = 20.sp, modifier = Modifier.semantics { heading() })
            inbox.forEach { item ->
                val title = item.set?.let { puzzleSetName(it.name, it.number) + " · " + pluralStringResource(R.plurals.mp_count, it.puzzles.size, it.puzzles.size) }
                    ?: item.puzzle?.let { myPuzzleTitle(it) } ?: ""
                val code = item.set?.code ?: item.puzzle?.code ?: return@forEach
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.mp_from, item.from ?: "?") + if (item.seen) "" else " · ●", fontSize = 13.sp, color = palette.muted)
                    }
                    Button(onClick = { openCode(code, item.id.takeIf { !item.seen }) }) {
                        Text(stringResource(if (item.set != null) R.string.mp_set_play else R.string.mp_solve))
                    }
                    TextButton(onClick = { act { it.removeFromInbox(listOf(item.id)) } }) { Text(stringResource(R.string.mp_remove)) }
                }
            }
            HorizontalDivider()
        }
        if (d != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mp_title), fontFamily = FontFamily.Serif, fontSize = 20.sp, modifier = Modifier.weight(1f).semantics { heading() })
                Button(onClick = onMake) { Text(stringResource(R.string.mp_make)) }
            }
            if (d.puzzles.isEmpty()) Text(stringResource(R.string.mp_empty), color = palette.muted)
            d.puzzles.forEach { p ->
                val inSets = d.sets.filter { s -> s.puzzles.any { it.code == p.code } }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(myPuzzleTitle(p), fontWeight = FontWeight.Bold)
                    Text((listOf(puzzleCodeText(p.code)) + inSets.map { puzzleSetName(it.name, it.number) } +
                        listOfNotNull(p.hint?.let { stringResource(R.string.mp_hint_shown, themeText(it)) })).joinToString(" · "),
                        fontSize = 13.sp, color = palette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { onSolve(CustomRun(p.code, false, null, 1, null, listOf(p))) }) { Text(stringResource(R.string.mp_solve)) }
                        OutlinedButton(onClick = { open = if (open == p.code) null else p.code }) { Text(stringResource(R.string.mp_share)) }
                        OutlinedButton(onClick = { onEdit(p) }) { Text(stringResource(R.string.mp_edit)) }
                        d.sets.filter { s -> s.puzzles.none { it.code == p.code } }.takeIf { it.isNotEmpty() }?.let { others ->
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { menu = true }) { Text(stringResource(R.string.mp_set_add)) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    others.forEach { s ->
                                        DropdownMenuItem(text = { Text(puzzleSetName(s.name, s.number)) }, onClick = {
                                            menu = false; act { it.saveSet(s.code, s.name, s.puzzles.map { x -> x.code } + p.code) }
                                        })
                                    }
                                }
                            }
                        }
                        TextButton(onClick = { confirm = p.code to false }) { Text(stringResource(R.string.mp_delete)) }
                    }
                    if (open == p.code) PuzzleSharePanel(sync, p.code, myPuzzleTitle(p), false)
                }
            }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mp_sets), fontFamily = FontFamily.Serif, fontSize = 20.sp, modifier = Modifier.weight(1f).semantics { heading() })
                OutlinedButton(onClick = { act { it.saveSet(null, "mixed") } }) { Text(stringResource(R.string.mp_new_set)) }
            }
            d.sets.forEach { s ->
                val name = puzzleSetName(s.name, s.number)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(name, fontWeight = FontWeight.Bold)
                    Text(pluralStringResource(R.plurals.mp_count, s.puzzles.size, s.puzzles.size), fontSize = 13.sp, color = palette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(enabled = s.puzzles.isNotEmpty(), onClick = { onSolve(CustomRun(s.code, true, s.name, s.number, null, s.puzzles)) }) {
                            Text(stringResource(R.string.mp_set_play))
                        }
                        OutlinedButton(onClick = { open = if (open == s.code) null else s.code }) { Text(stringResource(R.string.mp_share)) }
                        TextButton(onClick = { confirm = s.code to true }) { Text(stringResource(R.string.mp_delete)) }
                    }
                    if (open == s.code) {
                        Choice(stringResource(R.string.mp_set_name), puzzleSetName(s.name, s.number).substringBeforeLast(' '),
                            MY_PUZZLE_SET_NAMES.map { it to if (it == "mixed") stringResource(R.string.puzzles) else themeText(it) }) { n ->
                            if (n != s.name) act { it.saveSet(s.code, n) }
                        }
                        s.puzzles.forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(myPuzzleTitle(p), Modifier.weight(1f))
                                TextButton(onClick = { act { it.saveSet(s.code, s.name, s.puzzles.map { x -> x.code } - p.code) } }) { Text(stringResource(R.string.mp_remove)) }
                            }
                        }
                        PuzzleSharePanel(sync, s.code, name, true)
                    }
                }
            }
            if (inbox.isEmpty()) Text(stringResource(R.string.mp_inbox_empty), fontSize = 13.sp, color = palette.muted)
        }
        HorizontalDivider()
        Text(stringResource(R.string.mp_open_code), fontFamily = FontFamily.Serif, fontSize = 20.sp, modifier = Modifier.semantics { heading() })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(codeText, { codeText = it }, label = { Text(stringResource(R.string.mp_code_label)) }, singleLine = true,
                placeholder = { Text("ABCD-EFGH") }, modifier = Modifier.weight(1f))
            Button(enabled = puzzleCodeOf(codeText).length == 8, onClick = { openCode(puzzleCodeOf(codeText)) }) { Text(stringResource(R.string.mp_open)) }
        }
        codeProblem?.let { Text(callProblem(it), color = MaterialTheme.colorScheme.error) }
        Text(stringResource(R.string.mp_not_rated), fontSize = 13.sp, color = palette.muted)
    }
    confirm?.let { (code, isSet) ->
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.mp_delete)) },
            text = { Text(stringResource(if (isSet) R.string.mp_delete_set_confirm else R.string.mp_delete_confirm)) },
            confirmButton = { TextButton(onClick = { confirm = null; act { if (isSet) it.deleteSet(code) else it.delete(code) } }) { Text(stringResource(R.string.mp_delete)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } })
    }
}
