package com.dataespresso.squarechess

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * The app's My puzzles client against a real local website (the web repo's qa/api_stack.sh). Skipped
 * unless SC_LIVE_SERVER and two bearer tokens for different new accounts, SC_LIVE_A and SC_LIVE_B,
 * are set, so normal test runs never touch the network.
 */
class MyPuzzlesLiveTest {
    private val server = System.getenv("SC_LIVE_SERVER").orEmpty()
    private lateinit var a: MyPuzzlesApi
    private lateinit var b: MyPuzzlesApi
    private lateinit var anyone: MyPuzzlesApi
    private lateinit var bName: String

    @Before fun live() {
        assumeTrue(ONLINE && server.isNotEmpty() && System.getenv("SC_LIVE_A") != null && System.getenv("SC_LIVE_B") != null)
        val api = SyncApi(server, timeoutMs = 10_000)
        val ta = System.getenv("SC_LIVE_A")!!; val tb = System.getenv("SC_LIVE_B")!!
        a = MyPuzzlesApi(api, ta); b = MyPuzzlesApi(api, tb); anyone = MyPuzzlesApi(api, null)
        bName = api.username(tb)
        val oa = OnlineApi(api, ta); val ob = OnlineApi(api, tb)
        if (bName !in oa.friends().friends) {
            val (status, _) = ob.addFriend(oa.friends().code)
            if (status == "sent") oa.answerFriend(bName, true)
        }
    }

    @Test fun makeShareSendAndSolve() {
        // Mate in 2 with two rooks, with a hint, in a new set.
        val set = a.saveSet(null, "fork")
        val p = a.save(null, "6k1/8/8/8/8/8/R7/1R4K1 w - - 0 1", listOf("a2a7", "g8f8", "b1b8"), "mate", "fork", set.code)
        assertEquals(8, p.code.length); assertEquals("mate", p.goal); assertEquals("fork", p.hint)
        val mine = a.mine()
        assertTrue(mine.puzzles.any { it.code == p.code })
        assertEquals(listOf(p.code), mine.sets.first { it.code == set.code }.puzzles.map { it.code })

        // Anyone opens it by its code, in any form.
        val run = anyone.open(puzzleCodeText(p.code).lowercase())
        assertFalse(run.isSet); assertEquals(p.moves, run.puzzles.single().moves)
        val setRun = anyone.open(puzzleShareLink(set.code))
        assertTrue(setRun.isSet); assertEquals("fork", setRun.name); assertEquals(1, setRun.puzzles.size)
        val session = requireNotNull(PuzzleSession.start(setRun.puzzles.single().toPuzzle()))
        assertEquals(PuzzleState.SOLVING, session.state)

        // A mate goal needs mate; the server says why.
        val refused = runCatching { a.save(null, "6k1/8/8/8/8/8/R7/1R4K1 w - - 0 1", listOf("a2a7"), "mate", null, null) }.exceptionOrNull()
        assertEquals("not_mate", (refused as SyncError.Server).code)

        // Sent to a friend: it waits in their inbox until opened.
        assertTrue(a.send(bName, set.code))
        val inbox = b.inbox()
        val item = inbox.first { it.set?.code == set.code }
        assertFalse(item.seen)
        b.markSeen(listOf(item.id))
        assertTrue(b.inbox().first { it.id == item.id }.seen)
        b.removeFromInbox(listOf(item.id))
        assertTrue(b.inbox().none { it.id == item.id })

        // Change and delete.
        val changed = a.save(p.code, p.fen, p.moves, "best", null, null)
        assertEquals(p.code, changed.code); assertEquals("best", changed.goal); assertNull(changed.hint)
        a.delete(p.code); a.deleteSet(set.code)
        val gone = runCatching { anyone.open(p.code) }.exceptionOrNull()
        assertEquals("no_puzzle", (gone as SyncError.Server).code)
    }
}
