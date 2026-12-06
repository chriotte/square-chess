package com.dataespresso.squarechess

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What went wrong with a call, in words for the player: offline, or the server's own message. */
@Composable private fun problemText(e: Throwable): String = when (e) {
    is SyncError.Offline -> stringResource(R.string.online_offline)
    is SyncError.SignedOut -> stringResource(R.string.sync_problem_session)
    else -> (e as? SyncError)?.serverMessage ?: stringResource(R.string.online_offline)
}

/** The online API for the signed-in player, or null when signed out. */
private fun onlineApi(sync: SyncManager): OnlineApi? = sync.token?.let { OnlineApi(sync.webApi, it) }

/** Keeps a finished game (with its moves) in this player's game history; it syncs like other games. */
private suspend fun keepInHistory(context: android.content.Context, sync: SyncManager, g: OnlineGame) = withContext(Dispatchers.IO) {
    val games = appChessDatabase(context).games()
    val game = onlineSavedGame(g, context.getString(R.string.web_on_deleted), games.get(onlineHistoryId(g.id))) ?: return@withContext
    games.save(game)
    sync.requestSync()
}

/** Finished games from the list (which has no moves) that are not in the history yet, a few at a time. */
private suspend fun keepFinished(context: android.content.Context, sync: SyncManager, api: OnlineApi, list: List<OnlineGame>) {
    val games = appChessDatabase(context).games()
    val missing = list.filter { it.status == "finished" }
        .filter { g -> withContext(Dispatchers.IO) { games.get(onlineHistoryId(g.id)) }?.result != g.result }
    for (g in missing.take(5)) runCatching { withContext(Dispatchers.IO) { api.game(g.id).game } }.getOrNull()?.let { keepInHistory(context, sync, it) }
}

/** "1 day per move", "3 days per move" or "10+5". */
@Composable fun speedText(g: OnlineGame): String =
    if (g.speed == "daily") stringResource(if (g.days == 1) R.string.web_on_day_move else R.string.web_on_days_move, g.days ?: 1)
    else "${g.base}+${g.inc}"

/** "2 days left", "5 hours left", "12 minutes left": time left for a daily move. */
@Composable fun leftText(ms: Long): String {
    if (ms <= 0) return stringResource(R.string.web_on_time_up)
    val hours = ms / 3_600_000.0
    return when {
        hours >= 48 -> stringResource(R.string.web_on_days_left, (hours / 24).toInt())
        hours >= 2 -> stringResource(R.string.web_on_hours_left, hours.toInt())
        else -> stringResource(R.string.web_on_minutes_left, maxOf(1, (ms / 60_000).toInt()))
    }
}

@Composable private fun opponentName(g: OnlineGame) = g.opponent ?: stringResource(R.string.web_on_deleted)

@Composable private fun resultFor(g: OnlineGame): String = when {
    g.result == "1/2-1/2" -> stringResource(R.string.draw)
    g.result == "*" -> stringResource(R.string.web_on_aborted)
    (g.result == "1-0") == (g.you == "w") -> stringResource(R.string.you_won)
    else -> stringResource(R.string.you_lost)
}

@Composable private fun endedText(g: OnlineGame): String = stringResource(when (g.status) {
    "declined" -> R.string.web_on_declined; "expired" -> R.string.web_on_expired; "aborted" -> R.string.web_on_aborted
    else -> R.string.web_on_cancelled
})

/** One line about a game for lists: whose move, what is waiting, or the result. */
@Composable fun gameLine(g: OnlineGame, now: Long): String {
    val who = opponentName(g)
    return when {
        g.status == "challenge" -> stringResource(if (g.challengerIsYou) R.string.web_on_waiting_accept else R.string.web_on_challenged_you, who)
        g.active -> {
            val left = if (g.speed == "daily" && g.deadline != null) " · " + leftText(g.deadline - now) else ""
            when (g.theirOffer) {
                "draw" -> stringResource(R.string.web_on_offers_draw, who)
                "takeback" -> stringResource(R.string.web_on_asks_takeback, who)
                else -> stringResource(if (g.myTurn) R.string.web_on_your_move_vs else R.string.web_on_their_move, who) + left
            }
        }
        g.status == "finished" -> "${resultFor(g)} · $who"
        else -> "${endedText(g)} · $who"
    }
}

/**
 * Friends and online games: the games first (the ones waiting for you on top), friend requests,
 * friends to challenge, your friend code, and the two settings. Asks the server for news every
 * 15 seconds while it is open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun OnlineScreen(sync: SyncManager, signedIn: Boolean, onExit: () -> Unit, onSignIn: () -> Unit,
                             onOpenGame: (Long) -> Unit, challengeFirst: String? = null, challengeGroup: Long? = null) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var games by remember { mutableStateOf<List<OnlineGame>?>(null) }
    var friends by remember { mutableStateOf<FriendsInfo?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var problem by remember { mutableStateOf<Throwable?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var challenge by remember { mutableStateOf(challengeFirst) }
    var confirm by remember { mutableStateOf<Pair<String, String>?>(null) } // kind to name
    var addText by remember { mutableStateOf("") }
    val res = appResources()

    suspend fun reload() {
        val api = onlineApi(sync) ?: return
        try {
            val (list, serverNow) = withContext(Dispatchers.IO) { api.games() }
            val info = withContext(Dispatchers.IO) { api.friends() }
            games = byAttention(list, serverNow); friends = info; now = serverNow; problem = null
            keepFinished(context, sync, api, list)
        } catch (e: Throwable) { problem = e }
    }
    fun act(block: suspend (OnlineApi) -> Unit) {
        val api = onlineApi(sync) ?: return
        scope.launch {
            try { block(api); reload() } catch (e: Throwable) { problem = e }
        }
    }
    if (signedIn) LaunchedEffect(Unit) { while (true) { reload(); delay(15_000) } }

    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onExit, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.home_back)) }
        Text(stringResource(R.string.web_on_title), fontFamily = FontFamily.Serif, fontSize = 30.sp, modifier = Modifier.semantics { heading() })
        if (!signedIn) {
            Text(stringResource(R.string.web_on_login_text))
            Button(onClick = onSignIn) { Text(stringResource(R.string.sync_sign_in)) }
            return@Column
        }
        problem?.let { Text(problemText(it), color = palette.accent, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        note?.let { Text(it, fontWeight = FontWeight.Medium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }

        MenuSection(stringResource(R.string.web_on_your_games))
        val list = games
        when {
            list == null -> Text(stringResource(R.string.web_on_loading), color = palette.muted)
            list.isEmpty() -> Text(stringResource(R.string.web_on_no_games), color = palette.muted)
            else -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette)) {
                list.forEachIndexed { i, g ->
                    if (i > 0) HorizontalDivider(color = palette.muted.copy(alpha = 0.25f))
                    Row(Modifier.fillMaxWidth().clickable { onOpenGame(g.id) }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(gameLine(g, now), fontWeight = if (g.needsYou) FontWeight.Bold else FontWeight.Normal)
                            Text(speedText(g), fontSize = 13.sp, color = palette.muted)
                        }
                        if (g.needsYou) Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(palette.accent))
                        Text(" ›", color = palette.accent, fontSize = 20.sp)
                    }
                }
            }
        }

        val info = friends ?: return@Column
        if (info.incoming.isNotEmpty() || info.outgoing.isNotEmpty()) {
            MenuSection(stringResource(R.string.web_on_requests))
            info.incoming.forEach { name ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Button(onClick = { act { withContext(Dispatchers.IO) { it.answerFriend(name, true) }; note = res.getString(R.string.web_on_now_friends, name) } }) { Text(stringResource(R.string.web_on_accept)) }
                    OutlinedButton(onClick = { act { withContext(Dispatchers.IO) { it.answerFriend(name, false) } } }) { Text(stringResource(R.string.web_on_decline)) }
                }
            }
            info.outgoing.forEach { name ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(name); Text(stringResource(R.string.web_on_waiting), fontSize = 13.sp, color = palette.muted) }
                    TextButton(onClick = { act { withContext(Dispatchers.IO) { it.removeFriend(name) } } }) { Text(stringResource(R.string.web_on_withdraw)) }
                }
            }
        }

        MenuSection(stringResource(R.string.web_on_friends))
        if (info.friends.isEmpty()) Text(stringResource(R.string.web_on_no_friends), color = palette.muted)
        info.friends.forEach { name ->
            var menu by remember(name) { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Button(onClick = { challenge = name }) { Text(stringResource(R.string.web_on_challenge)) }
                Box {
                    TextButton(onClick = { menu = true }) { Text("⋯", fontSize = 20.sp) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.web_on_remove)) }, onClick = { menu = false; confirm = "remove" to name })
                        DropdownMenuItem(text = { Text(stringResource(R.string.web_on_block)) }, onClick = { menu = false; confirm = "block" to name })
                    }
                }
            }
        }

        MenuSection(stringResource(R.string.web_on_add_title))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.web_on_your_code), fontSize = 13.sp, color = palette.muted)
            Text(info.code, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 2.sp)
            Text(stringResource(R.string.web_on_code_help), fontSize = 14.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, info.link)
                    runCatching { context.startActivity(Intent.createChooser(send, null)) }
                }) { Text(stringResource(R.string.online_share_link)) }
                TextButton(onClick = { confirm = "code" to "" }) { Text(stringResource(R.string.web_on_new_code)) }
            }
            OutlinedTextField(addText, { addText = it.take(40) }, label = { Text(stringResource(R.string.web_on_add_label)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            Button(enabled = addText.isNotBlank(), onClick = {
                val text = addText
                act { api ->
                    val (status, name) = withContext(Dispatchers.IO) { api.addFriend(text) }
                    note = res.getString(if (status == "friends") R.string.web_on_now_friends else R.string.web_on_request_sent, name)
                    addText = ""
                }
            }) { Text(stringResource(R.string.web_on_add)) }
        }

        if (info.canBeFindable) SettingSwitch(stringResource(R.string.web_on_findable), stringResource(R.string.web_on_findable_help), info.findable) { on ->
            act { withContext(Dispatchers.IO) { it.setFindable(on) } }
        } else Text(stringResource(R.string.web_on_findable_managed), fontSize = 13.sp, color = palette.muted)
        SettingSwitch(stringResource(R.string.web_on_mail),
            stringResource(if (info.canMail) R.string.web_on_mail_help else R.string.web_on_mail_confirm), info.moveMail && info.canMail) { on ->
            if (info.canMail) act { withContext(Dispatchers.IO) { it.setMoveMail(on) } }
        }
        if (info.blocked.isNotEmpty()) {
            MenuSection(stringResource(R.string.web_on_blocked))
            info.blocked.forEach { name ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f))
                    TextButton(onClick = { act { withContext(Dispatchers.IO) { it.block(name, false) } } }) { Text(stringResource(R.string.web_on_unblock)) }
                }
            }
        }
        Text(stringResource(R.string.web_on_safety), fontSize = 13.sp, color = palette.muted)
        Spacer(Modifier.height(16.dp))
    }

    challenge?.let { name ->
        ChallengeDialog(name, onDismiss = { challenge = null }) { speed, days, base, inc, colour ->
            challenge = null
            act { api ->
                val reply = withContext(Dispatchers.IO) { api.challenge(name, speed, days, base, inc, colour, challengeGroup.takeIf { name == challengeFirst }) }
                reply.game?.let { onOpenGame(it.id) }
            }
        }
    }
    confirm?.let { (kind, name) ->
        val (title, text, yes) = when (kind) {
            "remove" -> Triple(stringResource(R.string.web_on_remove_title, name), stringResource(R.string.web_on_remove_text), stringResource(R.string.web_on_remove))
            "block" -> Triple(stringResource(R.string.web_on_block_title, name), stringResource(R.string.web_on_block_text), stringResource(R.string.web_on_block))
            else -> Triple(stringResource(R.string.web_on_new_code_title), stringResource(R.string.web_on_new_code_text), stringResource(R.string.web_on_new_code))
        }
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(title) }, text = { Text(text) },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
            confirmButton = { TextButton(onClick = {
                confirm = null
                act { api ->
                    withContext(Dispatchers.IO) { when (kind) { "remove" -> api.removeFriend(name); "block" -> api.block(name); else -> api.newCode() } }
                    note = when (kind) { "block" -> res.getString(R.string.web_on_blocked_done, name); "code" -> res.getString(R.string.web_on_new_code_done); else -> null }
                }
            }) { Text(yes) } })
    }
}

/** How to play a friend: daily (days per move) or live (minutes plus seconds per move), and which colour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun ChallengeDialog(name: String, onDismiss: () -> Unit, onSend: (speed: String, days: Int?, base: Int?, inc: Int?, colour: String) -> Unit) {
    var speed by remember { mutableStateOf("daily") }
    var days by remember { mutableIntStateOf(3) }
    var live by remember { mutableStateOf(ONLINE_LIVE_TIMES[0]) }
    var colour by remember { mutableStateOf("random") }
    val palette = LocalPalette.current
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.web_on_challenge_title, name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.web_on_challenge_text, name))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(speed == "daily", { speed = "daily" }, { Text(stringResource(R.string.web_on_daily)) })
                    FilterChip(speed == "live", { speed = "live" }, { Text(stringResource(R.string.web_on_live)) })
                }
                if (speed == "daily") {
                    Text(stringResource(R.string.web_on_time_per_move), fontSize = 13.sp, color = palette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ONLINE_DAILY_DAYS.forEach { d ->
                            FilterChip(days == d, { days = d }, { Text(if (d == 1) stringResource(R.string.web_on_day) else stringResource(R.string.web_on_days, d)) })
                        }
                    }
                } else {
                    Text(stringResource(R.string.web_on_live_help), fontSize = 13.sp, color = palette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ONLINE_LIVE_TIMES.forEach { t -> FilterChip(live == t, { live = t }, { Text("${t.first}+${t.second}") }) }
                    }
                }
                Text(stringResource(R.string.web_on_colour), fontSize = 13.sp, color = palette.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(colour == "random", { colour = "random" }, { Text(stringResource(R.string.web_on_random)) })
                    FilterChip(colour == "w", { colour = "w" }, { Text(stringResource(R.string.online_white)) })
                    FilterChip(colour == "b", { colour = "b" }, { Text(stringResource(R.string.online_black)) })
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { Button(onClick = {
            if (speed == "daily") onSend("daily", days, null, null, colour) else onSend("live", null, live.first, live.second, colour)
        }) { Text(stringResource(R.string.web_on_send_challenge)) } })
}

/**
 * An online game with a friend. The server checks moves and keeps the clocks; this screen shows
 * the board and asks for news: every 2 seconds in a live game while it is the friend's move,
 * less often in daily games and on your own move. No chat: only fixed signals.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun OnlineGameScreen(sync: SyncManager, id: Long, prefs: AppSettings, onExit: () -> Unit, onPlayAgain: (String) -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val res = appResources()
    var game by remember(id) { mutableStateOf<OnlineGame?>(null) }
    var offset by remember { mutableLongStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Throwable?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var signalNote by remember { mutableStateOf<String?>(null) }
    var seenSignal by remember(id) { mutableLongStateOf(-1L) }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val sounds = remember { MoveSounds() }
    DisposableEffect(Unit) { onDispose { sounds.release() } }
    fun serverNow() = System.currentTimeMillis() + offset

    fun take(next: OnlineGame, now: Long) {
        offset = now - System.currentTimeMillis()
        val before = game?.moves?.size ?: next.moves?.size ?: 0
        // Signals from the friend, carried by Little Robot; the ones already there when the game opened are not shown again.
        val newest = next.signals.maxOfOrNull { it.at } ?: 0L
        if (seenSignal >= 0) next.signals.lastOrNull { it.at > seenSignal && it.by != next.you }?.let {
            signalNote = res.getString(R.string.web_sig_strange) + " “" + res.getString(signalLabel(it.key)) + "”"
        }
        seenSignal = maxOf(seenSignal, newest)
        if (next.ended && game?.ended != true) scope.launch { keepInHistory(context, sync, next) }
        game = next
        if ((next.moves?.size ?: 0) > before && prefs.sound) lastMoveSound(ChessPosition(next.initialFen, next.moves.orEmpty()))?.let(sounds::play)
    }
    suspend fun refresh(force: Boolean = false) {
        val api = onlineApi(sync) ?: return
        try {
            val r = withContext(Dispatchers.IO) { api.game(id, if (force) null else game?.rev) }
            if (r.game != null) take(r.game, r.now) else offset = r.now - System.currentTimeMillis()
            problem = null
        } catch (e: Throwable) { if (game == null) problem = e }
    }
    fun run(block: (OnlineApi) -> OnlineReply) {
        val api = onlineApi(sync) ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { block(api) }
                r.game?.let { take(it, r.now) }; problem = null
            } catch (e: Throwable) {
                if ((e as? SyncError.Server)?.code == "stale") refresh(true) else { problem = e; refresh(true) }
            }
            busy = false
        }
    }
    LaunchedEffect(id) { refresh(true); if (seenSignal < 0) seenSignal = game?.signals?.maxOfOrNull { it.at } ?: 0L }
    // Asking for news: often while waiting in a live game, rarely when the game has ended.
    LaunchedEffect(game?.rev, game?.status, game?.turn) {
        val g = game ?: return@LaunchedEffect
        if (g.ended) return@LaunchedEffect
        val waiting = g.status == "challenge" || !g.myTurn || g.offer != null
        val live = g.speed == "live"
        while (true) {
            delay(if (waiting) (if (live) 2_000L else 15_000L) else (if (live) 5_000L else 30_000L))
            refresh()
        }
    }
    // The clocks count down here between answers from the server.
    LaunchedEffect(game?.speed, game?.status) {
        while (game?.active == true) { tick = System.currentTimeMillis(); delay(if (game?.speed == "live") 200 else 30_000) }
    }
    LaunchedEffect(signalNote) { if (signalNote != null) { delay(9_000); signalNote = null } }

    val g = game
    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onExit, contentPadding = PaddingValues(0.dp)) { Text("‹ " + stringResource(R.string.web_on_title)) }
        if (g == null) {
            Text(problem?.let { problemText(it) } ?: stringResource(R.string.web_on_loading), color = palette.muted)
            return@Column
        }
        val who = opponentName(g)
        Text(stringResource(R.string.web_on_vs, who) + " · " + speedText(g), fontSize = 20.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.semantics { heading() })
        val moves = g.moves.orEmpty()
        val position = remember(g.initialFen, moves) { ChessPosition(g.initialFen, moves) }
        val flip = g.you == "b"
        @Composable fun strip(side: String) {
            val name = (if (side == "w") g.white else g.black) ?: stringResource(R.string.web_on_deleted)
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name + if (side == g.you) " (" + stringResource(R.string.web_on_you) + ")" else "", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                val running = g.active && g.turn == side
                if (g.speed == "live") {
                    val base = if (side == "w") g.whiteMs else g.blackMs
                    if (base != null) {
                        @Suppress("UNUSED_EXPRESSION") tick
                        val ms = maxOf(0L, if (running && g.ply >= 2 && g.turnSince != null) base - (serverNow() - g.turnSince) else base)
                        val text = "%d:%02d".format(ms / 60_000, (ms / 1000) % 60)
                        Text(text, fontFamily = FontFamily.Monospace, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            color = if (running) palette.onAccent else palette.text,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (running) palette.accent else palette.card).padding(horizontal = 10.dp, vertical = 4.dp))
                        if (running && ms == 0L) LaunchedEffect(Unit) { refresh(true) }
                    }
                } else if (running && g.deadline != null) {
                    @Suppress("UNUSED_EXPRESSION") tick
                    Text(leftText(g.deadline - serverNow()), fontSize = 14.sp, color = palette.muted)
                }
            }
        }
        strip(if (flip) "w" else "b")
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            ChessBoard(position, flip, g.myTurn && !busy, moves.lastOrNull(), Modifier.fillMaxSize(), prefs) { uci ->
                if (!g.myTurn || busy) return@ChessBoard
                // Show the move at once; the server's answer replaces it.
                val ply = g.ply
                game = g.copy(moves = moves + uci, ply = ply + 1, turn = if (g.turn == "w") "b" else "w")
                if (prefs.sound) lastMoveSound(ChessPosition(g.initialFen, moves + uci))?.let(sounds::play)
                run { it.move(id, ply, uci) }
            }
        }
        strip(if (flip) "b" else "w")

        val status = when {
            g.status == "challenge" -> stringResource(if (g.challengerIsYou) R.string.web_on_waiting_accept else R.string.web_on_challenged_you, who)
            g.active -> if (g.myTurn) stringResource(R.string.status_your_move) else stringResource(R.string.web_on_waiting_for, who)
            g.status == "finished" -> resultFor(g)
            else -> endedText(g)
        }
        Text(status, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (g.ended && g.reason != null) Text(reasonText(LocalContext.current.resources, g.reason), color = palette.muted)
        val theirTimeUp = g.active && g.speed == "daily" && !g.myTurn && g.deadline != null && g.deadline <= serverNow()
        if (theirTimeUp) Text(stringResource(R.string.web_on_their_time_up, who), color = palette.muted)
        problem?.let { Text(problemText(it), color = palette.accent) }
        signalNote?.let {
            Text(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                fontWeight = FontWeight.Medium)
        }
        g.theirOffer?.let { kind ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (kind == "draw") R.string.web_on_offers_draw else R.string.web_on_asks_takeback, who), fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy, onClick = { run { it.offer(id, kind) } }) { Text(stringResource(R.string.web_on_accept)) }
                    OutlinedButton(enabled = !busy, onClick = { run { it.offer(id, "decline") } }) { Text(stringResource(R.string.web_on_decline)) }
                }
            }
        }
        g.myOffer?.let { kind ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (kind == "draw") R.string.web_on_draw_offered else R.string.web_on_takeback_asked), Modifier.weight(1f))
                TextButton(enabled = !busy, onClick = { run { it.offer(id, "withdraw") } }) { Text(stringResource(R.string.web_on_withdraw)) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                g.status == "challenge" && g.challengerIsYou -> OutlinedButton(enabled = !busy, onClick = { run { it.answer(id, "cancel") } }) { Text(stringResource(R.string.web_on_cancel_challenge)) }
                g.status == "challenge" -> {
                    Button(enabled = !busy, onClick = { run { it.answer(id, "accept") } }) { Text(stringResource(R.string.web_on_accept)) }
                    OutlinedButton(enabled = !busy, onClick = { run { it.answer(id, "decline") } }) { Text(stringResource(R.string.web_on_decline)) }
                }
                g.active -> {
                    if (g.canClaimDraw) OutlinedButton(enabled = !busy, onClick = { run { it.claim(id, "draw") } }) { Text(stringResource(R.string.claim_draw)) }
                    if (theirTimeUp) Button(enabled = !busy, onClick = { dialog = "claim" }) { Text(stringResource(R.string.web_on_claim_win)) }
                    if (g.offer == null) {
                        if (!g.myTurn && g.ply > 0) OutlinedButton(enabled = !busy, onClick = { run { it.offer(id, "takeback") } }) { Text(stringResource(R.string.web_on_ask_takeback)) }
                        OutlinedButton(enabled = !busy, onClick = { dialog = "draw" }) { Text(stringResource(R.string.web_on_offer_draw)) }
                    }
                    if (g.ply < 2) OutlinedButton(enabled = !busy, onClick = { dialog = "abort" }) { Text(stringResource(R.string.web_on_abort)) }
                    else OutlinedButton(enabled = !busy, onClick = { dialog = "resign" }) { Text(stringResource(R.string.resign)) }
                }
                else -> if (g.opponent != null) Button(onClick = { onPlayAgain(g.opponent) }) { Text(stringResource(R.string.web_on_play_again)) }
            }
            if (g.opponent != null && (g.active || g.status == "finished")) OutlinedButton(onClick = { dialog = "signal" }) { Text(stringResource(R.string.web_sig_button)) }
        }
        if (moves.isNotEmpty()) {
            MenuSection(stringResource(R.string.move_list))
            val san = remember(position) { runCatching { position.san }.getOrDefault(emptyList()) }
            Text(san.chunked(2).mapIndexed { i, pair -> "${i + 1}. " + pair.joinToString(" ") }.joinToString("   "), fontSize = 15.sp)
        }
        if (g.opponent != null && g.status != "challenge") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { dialog = "report" }) { Text(stringResource(R.string.web_on_report)) }
            TextButton(onClick = { dialog = "block" }) { Text(stringResource(R.string.web_on_block)) }
        }
        Spacer(Modifier.height(16.dp))
    }

    if (g != null) when (dialog) {
        "signal" -> AlertDialog(onDismissRequest = { dialog = null }, title = { Text(stringResource(R.string.web_sig_button)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.web_sig_help), fontSize = 13.sp, color = palette.muted)
                    ONLINE_SIGNALS.forEach { key ->
                        TextButton(onClick = {
                            dialog = null
                            signalNote = res.getString(R.string.web_sig_sent) + " “" + res.getString(signalLabel(key)) + "”"
                            run { api -> api.signal(id, key).also { r -> r.game?.signals?.maxOfOrNull { it.at }?.let { seenSignal = maxOf(seenSignal, it) } } }
                        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(signalLabel(key)), Modifier.fillMaxWidth()) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } })
        "report" -> {
            var reason by remember { mutableStateOf("") }
            AlertDialog(onDismissRequest = { dialog = null }, title = { Text(stringResource(R.string.web_on_report_title, opponentName(g))) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.web_on_report_text))
                        OutlinedTextField(reason, { reason = it.take(500) }, label = { Text(stringResource(R.string.web_on_report_label)) }, minLines = 3)
                    }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
                confirmButton = { TextButton(onClick = {
                    dialog = null
                    val text = reason
                    onlineApi(sync)?.let { api -> scope.launch {
                        try { withContext(Dispatchers.IO) { api.report(id, text) }; signalNote = res.getString(R.string.web_on_report_done) } catch (e: Throwable) { problem = e }
                    } }
                }) { Text(stringResource(R.string.web_on_report_send)) } })
        }
        null -> Unit
        else -> {
            val who = opponentName(g)
            val (title, text, yes) = when (dialog) {
                "claim" -> Triple(stringResource(R.string.web_on_claim_win), stringResource(R.string.web_on_claim_win_text, who), stringResource(R.string.web_on_claim_win))
                "draw" -> Triple(stringResource(R.string.web_on_offer_draw), stringResource(R.string.web_on_offer_draw_text, who), stringResource(R.string.web_on_offer_draw))
                "abort" -> Triple(stringResource(R.string.web_on_abort), stringResource(R.string.web_on_abort_text), stringResource(R.string.web_on_abort))
                "block" -> Triple(stringResource(R.string.web_on_block_title, who), stringResource(R.string.web_on_block_text), stringResource(R.string.web_on_block))
                else -> Triple(stringResource(R.string.resign_title), stringResource(R.string.online_resign_text, who), stringResource(R.string.resign))
            }
            val kind = dialog
            AlertDialog(onDismissRequest = { dialog = null }, title = { Text(title) }, text = { Text(text) },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
                confirmButton = { TextButton(onClick = {
                    dialog = null
                    when (kind) {
                        "claim" -> run { it.claim(id, "time") }
                        "draw" -> run { it.offer(id, "draw") }
                        "abort" -> run { it.abort(id) }
                        "block" -> onlineApi(sync)?.let { api -> scope.launch {
                            try { withContext(Dispatchers.IO) { api.block(who) }; onExit() } catch (e: Throwable) { problem = e }
                        } }
                        else -> run { it.resign(id) }
                    }
                }) { Text(yes) } })
        }
    }
}

private fun signalLabel(key: String): Int = when (key) {
    "good_luck" -> R.string.web_sig_good_luck; "have_fun" -> R.string.web_sig_have_fun; "nice_move" -> R.string.web_sig_nice_move
    "oops" -> R.string.web_sig_oops; "thinking" -> R.string.web_sig_thinking; "good_game" -> R.string.web_sig_good_game
    "thanks" -> R.string.web_sig_thanks; else -> R.string.web_sig_again
}

/** How many online games wait for this player (a challenge, a move or an offer), for the Home tile. */
suspend fun onlineWaiting(sync: SyncManager): Int? = onlineApi(sync)?.let { api ->
    runCatching { withContext(Dispatchers.IO) { api.games().first.count { it.needsYou } } }.getOrNull()
}
