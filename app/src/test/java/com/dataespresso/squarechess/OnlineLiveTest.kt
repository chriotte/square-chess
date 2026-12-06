package com.dataespresso.squarechess

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * The app's online client against a real local website (the web repo's qa/api_stack.sh). Skipped
 * unless SC_LIVE_SERVER and two bearer tokens for different new accounts, SC_LIVE_A and SC_LIVE_B,
 * are set, so normal test runs never touch the network.
 */
class OnlineLiveTest {
    private val server = System.getenv("SC_LIVE_SERVER").orEmpty()
    private lateinit var a: OnlineApi
    private lateinit var b: OnlineApi
    private lateinit var bName: String
    private lateinit var aName: String

    @Before fun live() {
        assumeTrue(ONLINE && server.isNotEmpty() && System.getenv("SC_LIVE_A") != null && System.getenv("SC_LIVE_B") != null)
        val api = SyncApi(server, timeoutMs = 10_000)
        a = OnlineApi(api, System.getenv("SC_LIVE_A")!!)
        b = OnlineApi(api, System.getenv("SC_LIVE_B")!!)
        aName = api.username(System.getenv("SC_LIVE_A")!!)
        bName = api.username(System.getenv("SC_LIVE_B")!!)
        if (bName !in a.friends().friends) {
            val (status, name) = b.addFriend(a.friends().code)
            assertTrue(status == "sent" || status == "friends")
            assertEquals(aName, name)
            if (status == "sent") {
                assertTrue(bName in a.friends().incoming)
                a.answerFriend(bName, true)
            }
        }
        assertTrue(aName in b.friends().friends)
    }

    @Test fun dailyGameToCheckmateWithTheCheapCheck() {
        val made = a.challenge(bName, "daily", 3, null, null, "w").game!!
        assertEquals("challenge", made.status)
        assertTrue(made.challengerIsYou)
        val waiting = b.games().first.first { it.id == made.id }
        assertTrue(waiting.needsYou)
        assertEquals("b", waiting.you)
        var g = b.answer(made.id, "accept").game!!
        assertTrue(g.active)
        assertEquals(3, g.days)
        assertNotNull(g.deadline)
        for ((who, move) in listOf(a to "f2f3", b to "e7e5", a to "g2g4")) g = who.move(made.id, g.ply, move).game!!
        assertTrue(b.game(made.id).game!!.myTurn)
        // Nothing changed since this rev: no game in the reply.
        assertNull(a.game(made.id, g.rev).game)
        g = b.move(made.id, g.ply, "d8h4").game!!
        assertTrue(g.ended)
        assertEquals("0-1", g.result)
        assertEquals("Checkmate", g.reason)
        assertEquals(listOf("f2f3", "e7e5", "g2g4", "d8h4"), a.game(made.id).game!!.moves)
        assertFalse(a.games().first.first { it.id == made.id }.needsYou)
    }

    @Test fun liveGameWithClocksSignalsTakebackAndDraw() {
        var g = b.challenge(aName, "live", null, 10, 5, "b").game!!
        g = a.answer(g.id, "accept").game!!
        assertEquals("w", g.you)
        assertEquals(10 * 60_000L, g.whiteMs)
        g = a.move(g.id, 0, "e2e4").game!!
        g = a.signal(g.id, "good_luck").game!!
        assertEquals("good_luck", b.game(g.id).game!!.signals.last().key)
        g = b.move(g.id, g.ply, "e7e5").game!!
        g = b.offer(g.id, "takeback").game!!
        assertEquals("takeback", g.myOffer)
        assertEquals("takeback", a.game(g.id).game!!.theirOffer)
        g = a.offer(g.id, "takeback").game!!
        assertEquals(1, g.ply)
        g = b.move(g.id, g.ply, "c7c5").game!!
        g = a.offer(g.id, "draw").game!!
        g = b.offer(g.id, "draw").game!!
        assertTrue(g.ended)
        assertEquals("Draw agreed", g.reason)
        assertEquals("1/2-1/2", g.result)
    }

    @Test fun declineResignAndBadMoves() {
        val c = a.challenge(bName, "daily", 1, null, null, "random").game!!
        assertEquals("declined", b.answer(c.id, "decline").game!!.status)
        var g = a.challenge(bName, "daily", 7, null, null, "w").game!!
        g = b.answer(g.id, "accept").game!!
        val error = runCatching { a.move(g.id, 0, "e2e5") }.exceptionOrNull()
        assertTrue("illegal move refused: $error", error is SyncError.Server)
        val stale = runCatching { a.move(g.id, 3, "e2e4") }.exceptionOrNull()
        assertTrue("stale ply refused: $stale", stale is SyncError.Server)
        g = a.move(g.id, 0, "e2e4").game!!
        g = b.resign(g.id).game!!
        assertEquals("1-0", g.result)
        assertEquals("Black resigned", g.reason)
    }
}

/** Finished online games in the history: the same id and shape as the website keeps. */
class OnlineHistoryTest {
    private fun game(status: String = "finished", moves: List<String>? = listOf("f2f3", "e7e5", "g2g4", "d8h4"), result: String = "0-1", you: String = "w") =
        OnlineGame(7, 3, status, "daily", 3, null, null, "ann", null, you, true, null, START_FEN, moves?.size ?: 0, "w", result,
            "Checkmate", null, null, null, null, null, 1234L, null, moves, false, emptyList())

    @Test fun aFinishedGameBecomesAnOnlineHistoryGame() {
        val g = onlineSavedGame(game(), "Deleted player")!!
        assertEquals("online-7", g.id)
        assertEquals(GameMode.ONLINE.name, g.mode)
        assertEquals("f2f3 e7e5 g2g4 d8h4", g.moves)
        assertEquals("ann", g.white)
        assertEquals("Deleted player", g.black)
        assertTrue(g.humanWhite)
        assertTrue(g.unrated)
        assertEquals(1234L, g.updated)
        assertNull(g.orientationFlipped)
        assertEquals(true, onlineSavedGame(game(you = "b"), "x")!!.orientationFlipped)
    }

    @Test fun onlyFinishedGamesWithLegalMovesAndOnlyOnce() {
        assertNull(onlineSavedGame(game(status = "active"), "x"))
        assertNull(onlineSavedGame(game(status = "aborted"), "x"))
        assertNull(onlineSavedGame(game(moves = null), "x"))
        assertNull(onlineSavedGame(game(moves = listOf("e2e5")), "x"))
        val kept = onlineSavedGame(game(), "x")!!
        assertNull(onlineSavedGame(game(), "x", kept))
        assertNotNull(onlineSavedGame(game(result = "1-0"), "x", kept))
    }

    @Test fun anOnlineGameFromTheWebsiteSyncsIn() {
        val data = onlineSavedGame(game(), "x")!!.toSyncData()
        val back = savedGameFromSync("online-7", 1234L, data)!!
        assertEquals(GameMode.ONLINE.name, back.mode)
        assertEquals("0-1", back.result)
    }
}
