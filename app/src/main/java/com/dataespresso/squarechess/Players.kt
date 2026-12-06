package com.dataespresso.squarechess

import android.app.Activity
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Someone who plays on this device. [id] "" is the first player, whose data is the app's original data. */
data class Player(val id: String, val name: String)

/**
 * Players on one device, for example a parent and a child sharing a tablet. Each player has their
 * own games, puzzle progress, ratings, buddy, stickers and settings, and can stay offline or sign
 * in to their own squarechess.org account. Only the app's language is shared.
 *
 * The first player keeps the original file names, so nothing moves for people who never add a
 * player; the others get the same files with their id added.
 */
object Players {
    private const val PREFS = "players"
    private const val LIST = "list"
    private const val ACTIVE = "active"
    /** The longest name a player can have. */
    const val NAME_MAX = 30

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Every player, the first one first. The first player always exists, with "" as its name until one is given. */
    fun all(context: Context): List<Player> {
        val stored = runCatching { JSONArray(prefs(context).getString(LIST, "[]")) }.getOrDefault(JSONArray())
        val players = (0 until stored.length()).mapNotNull { i ->
            stored.optJSONObject(i)?.let { Player(it.optString("id"), it.optString("name")) }
        }.distinctBy { it.id }
        return if (players.none { it.id == "" }) listOf(Player("", "")) + players else players.sortedBy { if (it.id == "") 0 else 1 }
    }

    private fun store(context: Context, players: List<Player>) {
        val json = JSONArray(players.map { JSONObject().put("id", it.id).put("name", it.name) })
        prefs(context).edit().putString(LIST, json.toString()).commit()
    }

    /** The player using the app now. */
    fun activeId(context: Context): String = prefs(context).getString(ACTIVE, "").orEmpty().takeIf { id -> all(context).any { it.id == id } } ?: ""
    fun active(context: Context): Player = all(context).first { it.id == activeId(context) }

    /** The SharedPreferences file [base] for the player using the app now. */
    fun prefsName(context: Context, base: String): String = fileFor(base, activeId(context))
    /** The database file for the player using the app now. */
    fun databaseName(context: Context): String = databaseFor(activeId(context))

    private fun fileFor(base: String, id: String) = if (id.isEmpty()) base else "$base.$id"
    private fun databaseFor(id: String) = if (id.isEmpty()) "square-chess.db" else "square-chess.$id.db"

    /**
     * Adds a player. They start with the current player's board, pieces, sounds and display
     * settings, but their own buddy, stickers and everything else.
     */
    fun add(context: Context, name: String): Player {
        val player = Player(UUID.randomUUID().toString().take(8), name.trim().take(NAME_MAX))
        store(context, all(context) + player)
        val current = SettingsStore(context).load()
        SettingsStore(context, fileFor(SETTINGS, player.id)).save(AppSettings().copy(
            sound = current.sound, haptics = current.haptics, coordinates = current.coordinates, legalMoves = current.legalMoves,
            boardTheme = current.boardTheme, pieceSet = current.pieceSet, eink = current.eink, einkGreySquares = current.einkGreySquares,
            faceToFace = current.faceToFace, spokenMovesInWords = current.spokenMovesInWords, world = current.world, playful = current.playful))
        return player
    }

    fun rename(context: Context, id: String, name: String) =
        store(context, all(context).map { if (it.id == id) it.copy(name = name.trim().take(NAME_MAX)) else it })

    /** Removes a player who is not using the app now, with all their games and settings on this device. */
    fun remove(context: Context, id: String) {
        if (id.isEmpty() || id == activeId(context)) return
        store(context, all(context).filter { it.id != id })
        val app = context.applicationContext
        app.deleteDatabase(databaseFor(id))
        listOf(SETTINGS, PuzzleViewModel.PREFS, ACCOUNT).forEach { app.deleteSharedPreferences(fileFor(it, id)) }
    }

    /**
     * Switches to [id] and starts the app again for them. The open screens, the database and the
     * sync connection all belong to the previous player, so they are let go and opened afresh.
     */
    fun switchTo(activity: Activity, id: String) {
        if (id == activeId(activity)) return
        prefs(activity).edit().putString(ACTIVE, id).commit()
        forgetAppDatabase()
        SyncManager.reset()
        val restart = Intent(activity, activity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity.startActivity(restart)
        activity.finish()
    }

    /** A player's own settings, for example to draw their buddy on the switch button. */
    fun settingsOf(context: Context, id: String): AppSettings = SettingsStore(context, fileFor(SETTINGS, id)).load()

    const val SETTINGS = "settings"
    const val ACCOUNT = "account"
}

/** The squarechess.org username [id] is signed in with on this device, or null when they play offline. */
fun Players.username(context: Context, id: String): String? =
    AccountStore(context.getSharedPreferences(if (id.isEmpty()) ACCOUNT else "$ACCOUNT.$id", Context.MODE_PRIVATE))
        .takeIf { it.signedIn }?.username

/** A player's name as shown: their own, or "Player 1" for a first player who has not been given one. */
@androidx.compose.runtime.Composable
fun playerName(player: Player): String =
    player.name.ifBlank { androidx.compose.ui.res.stringResource(R.string.player_first_default) }
