package com.dataespresso.squarechess

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Players on one device keep their own files, and Save for later keeps a copy of a game. Runs only
 * in the separate .dev package: it adds and removes players and clears saved games.
 */
@RunWith(AndroidJUnit4::class)
class PlayersDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @After fun backToFirstPlayer() {
        context.getSharedPreferences("players", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun eachPlayerHasTheirOwnFilesAndTheFirstKeepsTheOriginalOnes() {
        check(isIsolatedTestPackage(context.packageName))
        backToFirstPlayer()
        assertEquals(listOf(Player("", "")), Players.all(context))
        assertEquals("settings", Players.prefsName(context, "settings"))
        assertEquals("square-chess.db", Players.databaseName(context))

        SettingsStore(context).save(SettingsStore(context).load().copy(pieceSet = PieceSet.CHESSNUT, buddy = Buddy.MAGNUS, playful = true))
        val magnus = Players.add(context, "  Magnus  ")
        assertEquals("Magnus", magnus.name)
        assertEquals(2, Players.all(context).size)
        // A new player has the current display settings but their own buddy.
        val his = SettingsStore(context, "settings.${magnus.id}").load()
        assertTrue(his.playful)
        assertEquals(Buddy.ROBOT, his.buddy)

        // As the active player, he reads and writes his own files.
        context.getSharedPreferences("players", Context.MODE_PRIVATE).edit().putString("active", magnus.id).commit()
        assertEquals("settings.${magnus.id}", Players.prefsName(context, "settings"))
        assertEquals("square-chess.${magnus.id}.db", Players.databaseName(context))
        assertEquals("Magnus", Players.active(context).name)

        // The player using the app cannot be removed; another one can, with their files.
        Players.remove(context, magnus.id)
        assertEquals(2, Players.all(context).size)
        context.getSharedPreferences("players", Context.MODE_PRIVATE).edit().putString("active", "").commit()
        Players.rename(context, "", "Dad")
        assertEquals("Dad", Players.active(context).name)
        Players.remove(context, magnus.id)
        assertEquals(listOf(Player("", "Dad")), Players.all(context))
        assertFalse(context.getDatabasePath("square-chess.${magnus.id}.db").exists())
    }

    @Test fun saveForLaterKeepsACopyAndTheOpenGameStaysTheOneToContinue() = runBlocking {
        check(isIsolatedTestPackage(context.packageName))
        val db = openChessDatabase(context)
        db.clearAllTables()
        db.games().save(SavedGame("open", GameMode.LOCAL_TWO_PLAYER.name, moves = "e2e4 e7e5 g1f3", undone = "b8c6"))
        val vm = GameViewModel(context.applicationContext as Application, object : EngineController {
            override suspend fun start() {}
            override suspend fun newGame() {}
            override suspend fun search(fen: String, moves: List<String>, level: Int) = error("no engine here")
            override suspend fun hint(fen: String, moves: List<String>) = error("no engine here")
            override fun stop() {}
            override suspend fun close() {}
        })
        val store = ViewModelStore().apply { put("players-test", vm) }
        try {
            withTimeout(5_000) { while (!vm.state.value.ready || vm.state.value.game == null) delay(20) }
            vm.saveForLater("  Before the knight  ").join()
            vm.saveForLater("After the first moves", ply = 2).join()
            val saved = savedForLater(db.games().allOldestFirst())
            assertEquals(2, saved.size)
            val whole = saved.first { it.savedName == "Before the knight" }
            assertEquals("e2e4 e7e5 g1f3", whole.moves)
            assertNotEquals("open", whole.id)
            assertTrue("a copy never counts for the rating", whole.unrated)
            assertEquals("e2e4 e7e5", saved.first { it.savedName == "After the first moves" }.moves)
            // The open game is still the latest, so Continue game opens it, not a copy.
            assertEquals("open", db.games().latest()!!.id)
            assertEquals(listOf("open"), recentGames(db.games().allOldestFirst()).map { it.id })
        } finally { store.clear(); db.close() }
    }
}
