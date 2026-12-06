package com.dataespresso.squarechess

import org.json.JSONArray
import org.json.JSONObject

/**
 * Friends and online games with them, on squarechess.org (site/api/online.php, docs/online.md in
 * the web repo). The server checks every move and keeps the clocks; the app shows the board and
 * asks for news. Play Store app only ([ONLINE]), and only when signed in. There is no chat: only
 * fixed signals that Little Robot carries.
 */
data class OnlineGame(
    val id: Long, val rev: Int, val status: String, val speed: String, val days: Int?, val base: Int?, val inc: Int?,
    val white: String?, val black: String?, val you: String, val challengerIsYou: Boolean, val opponent: String?,
    val initialFen: String, val ply: Int, val turn: String, val result: String, val reason: String?, val offer: String?,
    val whiteMs: Long?, val blackMs: Long?, val turnSince: Long?, val deadline: Long?, val updated: Long, val group: Long?,
    val moves: List<String>?, val canClaimDraw: Boolean, val signals: List<OnlineSignal>
) {
    val active: Boolean get() = status == "active"
    val myTurn: Boolean get() = active && turn == you
    /** An offer from the other player that waits for an answer: "draw" or "takeback". */
    val theirOffer: String? get() = offer?.takeIf { active && !it.endsWith(":$you") }?.substringBefore(':')
    val myOffer: String? get() = offer?.takeIf { active && it.endsWith(":$you") }?.substringBefore(':')
    val ended: Boolean get() = status != "challenge" && status != "active"
    /** Something for this player to do: a challenge to answer, a move, or an offer. */
    val needsYou: Boolean get() = (status == "challenge" && !challengerIsYou) || myTurn || theirOffer != null

    companion object {
        fun fromJson(j: JSONObject) = OnlineGame(
            id = j.optLong("id"), rev = j.optInt("rev"), status = j.optString("status"), speed = j.optString("speed"),
            days = j.optIntOrNull("days"), base = j.optIntOrNull("base"), inc = j.optIntOrNull("inc"),
            white = j.optStringOrNull("white"), black = j.optStringOrNull("black"), you = j.optString("you", "w"),
            challengerIsYou = j.optString("challenger") == "you", opponent = j.optStringOrNull("opponent"),
            initialFen = j.optString("initialFen", START_FEN), ply = j.optInt("ply"), turn = j.optString("turn", "w"),
            result = j.optString("result", "*"), reason = j.optStringOrNull("reason"), offer = j.optStringOrNull("offer"),
            whiteMs = j.optLongOrNull("whiteMs"), blackMs = j.optLongOrNull("blackMs"), turnSince = j.optLongOrNull("turnSince"),
            deadline = j.optLongOrNull("deadline"), updated = j.optLong("updated"), group = j.optLongOrNull("group"),
            moves = j.optJSONArray("moves")?.let { a -> (0 until a.length()).map { a.optString(it) } },
            canClaimDraw = j.optBoolean("canClaimDraw", false),
            signals = j.optJSONArray("signals")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
                OnlineSignal(it.optString("by"), it.optString("key"), it.optLong("at")) } }.orEmpty()
        )
    }
}

/** A fixed message from one player, carried by Little Robot: [key] is one of [ONLINE_SIGNALS]. */
data class OnlineSignal(val by: String, val key: String, val at: Long)

val ONLINE_SIGNALS = listOf("good_luck", "have_fun", "nice_move", "oops", "thinking", "good_game", "thanks", "again")
val ONLINE_DAILY_DAYS = listOf(1, 3, 7)
val ONLINE_LIVE_TIMES = listOf(10 to 5, 15 to 10, 30 to 0)

data class FriendsInfo(
    val code: String, val link: String, val findable: Boolean, val canBeFindable: Boolean, val moveMail: Boolean, val canMail: Boolean,
    val friends: List<String>, val incoming: List<String>, val outgoing: List<String>, val blocked: List<String>
)

/** A game and the server's clock at the time, so the app can count clocks down with the server's time. */
data class OnlineReply(val game: OnlineGame?, val now: Long)

/** A friend code (eight letters and digits, with or without the dash) rather than a username. */
fun looksLikeFriendCode(text: String) = Regex("^[A-HJKMNP-Za-hjkmnp-z2-9]{4}-?[A-HJKMNP-Za-hjkmnp-z2-9]{4}$").matches(text.trim())

class OnlineApi(private val api: SyncApi, private val token: String) {
    private fun get(path: String) = api.call("GET", path, token)
    private fun post(path: String, body: JSONObject) = api.call("POST", path, token, body.toString(), "application/json")
    private fun reply(j: JSONObject) = OnlineReply(j.optJSONObject("game")?.let(OnlineGame::fromJson), j.optLong("now", System.currentTimeMillis()))
    private fun names(a: JSONArray?) = a?.let { (0 until it.length()).mapNotNull { i -> it.optJSONObject(i)?.optString("name") } }.orEmpty()

    fun friends(): FriendsInfo = get("online/friends").let {
        FriendsInfo(it.optString("code"), it.optString("link"), it.optBoolean("findable"), it.optBoolean("canBeFindable"),
            it.optBoolean("moveMail"), it.optBoolean("canMail"), names(it.optJSONArray("friends")), names(it.optJSONArray("incoming")),
            names(it.optJSONArray("outgoing")), names(it.optJSONArray("blocked")))
    }
    fun newCode() { post("online/code/new", JSONObject()) }
    fun setFindable(on: Boolean) { post("online/settings", JSONObject().put("findable", on)) }
    fun setMoveMail(on: Boolean) { post("online/settings", JSONObject().put("moveMail", on)) }
    /** "friends" or "sent", and the other player's name. */
    fun addFriend(text: String): Pair<String, String> = post("online/friend/add",
        JSONObject().put("code", if (looksLikeFriendCode(text)) text.trim() else "").put("username", text.trim())).let { it.optString("status") to it.optString("name") }
    fun answerFriend(name: String, accept: Boolean) { post("online/friend/answer", JSONObject().put("name", name).put("accept", accept)) }
    fun removeFriend(name: String) { post("online/friend/remove", JSONObject().put("name", name)) }
    fun block(name: String, block: Boolean = true) { post("online/friend/block", JSONObject().put("name", name).put("block", block)) }

    fun games(): Pair<List<OnlineGame>, Long> = get("online/games").let { j ->
        val a = j.optJSONArray("games") ?: JSONArray()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map(OnlineGame::fromJson) to j.optLong("now", System.currentTimeMillis())
    }
    /** The game, or a reply without one while nothing changed since [rev]. */
    fun game(id: Long, rev: Int? = null) = reply(get("online/game?id=$id" + (rev?.let { "&rev=$it" } ?: "")))
    fun challenge(opponent: String, speed: String, days: Int?, base: Int?, inc: Int?, colour: String, group: Long? = null) = reply(post("online/challenge",
        JSONObject().put("opponent", opponent).put("speed", speed).put("colour", colour).apply {
            days?.let { put("days", it) }; base?.let { put("base", it) }; inc?.let { put("inc", it) }; group?.let { put("group", it) } }))
    fun answer(id: Long, action: String) = reply(post("online/answer", JSONObject().put("id", id).put("action", action)))
    fun move(id: Long, ply: Int, move: String) = reply(post("online/move", JSONObject().put("id", id).put("ply", ply).put("move", move)))
    fun resign(id: Long) = reply(post("online/resign", JSONObject().put("id", id)))
    fun abort(id: Long) = reply(post("online/abort", JSONObject().put("id", id)))
    fun offer(id: Long, action: String) = reply(post("online/offer", JSONObject().put("id", id).put("action", action)))
    fun claim(id: Long, what: String) = reply(post("online/claim", JSONObject().put("id", id).put("what", what)))
    fun signal(id: Long, key: String) = reply(post("online/signal", JSONObject().put("id", id).put("signal", key)))
    fun report(id: Long, reason: String) { post("online/report", JSONObject().put("id", id).put("reason", reason)) }
}

/** The history id of an online game, the same as on the website, so the two keep one copy. */
fun onlineHistoryId(gameId: Long) = "online-$gameId"

/**
 * A finished online game as a game in the history (it syncs like other games), or null when the
 * game did not finish with moves or [old] already has it. [deleted] names a player who left.
 */
fun onlineSavedGame(g: OnlineGame, deleted: String, old: SavedGame? = null): SavedGame? {
    val moves = g.moves ?: return null
    if (g.status != "finished" || runCatching { ChessPosition(g.initialFen, moves) }.isFailure) return null
    if (old != null && old.moves.split(' ').count { it.isNotBlank() } == moves.size && old.result == g.result) return null
    return SavedGame(
        id = onlineHistoryId(g.id), mode = GameMode.ONLINE.name, initialFen = g.initialFen, moves = moves.joinToString(" "),
        white = g.white ?: deleted, black = g.black ?: deleted, humanWhite = g.you == "w", level = DEFAULT_LEVEL,
        result = g.result, resultReason = g.reason ?: "Game finished", updated = g.updated,
        orientationFlipped = (g.you == "b").takeIf { it }, unrated = true, savedName = old?.savedName
    )
}

/** Games that want something from this player first, then the ones waiting on the other, then the rest. */
fun byAttention(games: List<OnlineGame>, now: Long): List<OnlineGame> {
    fun rank(g: OnlineGame) = when {
        g.status == "challenge" && !g.challengerIsYou -> 0
        g.active && (g.myTurn || g.theirOffer != null) -> 1
        g.active -> 2
        g.status == "challenge" -> 3
        else -> 4
    }
    return games.sortedWith(compareBy<OnlineGame> { rank(it) }.thenBy { it.deadline ?: now }.thenByDescending { it.updated })
}

internal fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key) || !has(key)) null else optString(key)
internal fun JSONObject.optIntOrNull(key: String): Int? = if (isNull(key) || !has(key)) null else optInt(key)
internal fun JSONObject.optLongOrNull(key: String): Long? = if (isNull(key) || !has(key)) null else optLong(key)
