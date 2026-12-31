package com.dataespresso.squarechess

import android.app.Application
import android.content.ClipboardManager
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Moves taken back are kept (the timeline), the move list can be copied, and text mode plays by
 * typing. Runs only in the separate .dev package: it clears saved games.
 */
@RunWith(AndroidJUnit4::class)
class TimelineDeviceTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()

    private class ScriptedEngine: EngineController {
        val moves=Channel<CompletableDeferred<String>>(Channel.UNLIMITED)
        override suspend fun start() {}
        override suspend fun newGame() {}
        override suspend fun search(fen: String, moves: List<String>, level: Int): String =
            CompletableDeferred<String>().also { this.moves.send(it) }.await()
        override suspend fun hint(fen: String, moves: List<String>): String = error("no hints here")
        override fun stop() {}
        override suspend fun close() {}
    }

    private suspend fun until(message: String, condition: suspend () -> Boolean) {
        try { withTimeout(5_000) { while(!condition()) delay(20) } }
        catch(e: Exception) { throw AssertionError("Timed out: $message",e) }
    }

    private fun withViewModel(block: suspend (GameViewModel, ScriptedEngine, ChessDatabase) -> Unit) = runBlocking {
        val context=instrumentation.targetContext
        check(isIsolatedTestPackage(context.packageName))
        val db=openChessDatabase(context)
        db.clearAllTables()
        val engine=ScriptedEngine()
        val viewModel=GameViewModel(context.applicationContext as Application,engine)
        val store=ViewModelStore().apply { put("timeline-test",viewModel) }
        try {
            until("ready") { viewModel.state.value.ready }
            viewModel.foreground()
            block(viewModel,engine,db)
        } finally { store.clear(); db.close() }
    }

    @Test fun undoKeepsTheMovesAndRedoOrTheSameMoveBringsThemBack() = withViewModel { vm, engine, db ->
        vm.newGame(GameMode.COMPUTER,1,true).join()
        vm.enter("e2e4").join(); engine.moves.receive().complete("e7e5")
        until("reply") { db.games().latest()!!.moves=="e2e4 e7e5" }
        vm.enter("g1f3").join(); engine.moves.receive().complete("b8c6")
        until("second reply") { db.games().latest()!!.moves=="e2e4 e7e5 g1f3 b8c6" }
        assertFalse(db.games().latest()!!.unrated)

        // Undo takes back the reply and the player's move, and keeps both.
        vm.undo().join()
        until("undone") { db.games().latest()!!.moves=="e2e4 e7e5" }
        assertEquals("g1f3 b8c6",db.games().latest()!!.undone)
        assertTrue("taking back makes the game unrated",db.games().latest()!!.unrated)
        assertEquals(listOf("e2e4","e7e5","g1f3","b8c6"),vm.state.value.timelineMoves())

        // Redo puts both back; the computer is not asked to move.
        vm.redo().join()
        until("redone") { db.games().latest()!!.moves=="e2e4 e7e5 g1f3 b8c6" }
        assertEquals("",db.games().latest()!!.undone)
        assertTrue(engine.moves.isEmpty)

        // Play from move 1 (the computer's turn) lands after its kept reply, so nothing is replayed.
        vm.playFrom(1).join()
        until("from move 1") { db.games().latest()!!.moves=="e2e4 e7e5" }
        assertEquals("g1f3 b8c6",db.games().latest()!!.undone)
        assertTrue(engine.moves.isEmpty)

        // Playing the same move as the kept one keeps the rest; the computer's same reply clears it.
        vm.enter("g1f3").join()
        assertEquals("b8c6",db.games().latest()!!.undone)
        engine.moves.receive().complete("b8c6")
        until("same line") { db.games().latest()!!.undone=="" && db.games().latest()!!.moves.endsWith("b8c6") }

        // A different move starts a new line: the kept moves go.
        vm.undo().join()
        until("undone again") { db.games().latest()!!.undone=="g1f3 b8c6" }
        vm.enter("d2d4").join()
        assertEquals("e2e4 e7e5 d2d4",db.games().latest()!!.moves)
        assertEquals("",db.games().latest()!!.undone)
        engine.moves.receive().complete("e5d4")
    }

    @Test fun aFinishedLineFinishesAgainWhenRedone() = withViewModel { vm, _, db ->
        vm.newGame(GameMode.LOCAL_TWO_PLAYER,1,true).join()
        for(m in listOf("f2f3","e7e5","g2g4","d8h4")) vm.enter(m).join()
        until("mate") { db.games().latest()!!.result=="0-1" }
        // Two players: one move at a time, and the game carries on.
        vm.undo().join()
        until("taken back") { db.games().latest()!!.result=="*" }
        assertEquals("f2f3 e7e5 g2g4",db.games().latest()!!.moves)
        assertEquals("d8h4",db.games().latest()!!.undone)
        vm.redo().join()
        until("mate again") { db.games().latest()!!.result=="0-1" }
        assertEquals("Checkmate",db.games().latest()!!.resultReason)
        assertEquals("",db.games().latest()!!.undone)
    }

    // ---- On screen ----

    private fun find(node: AccessibilityNodeInfo?, match: (String) -> Boolean): AccessibilityNodeInfo? {
        if(node==null || !node.refresh()) return null
        val text=node.text?.toString(); val description=node.contentDescription?.toString()
        if((text!=null && match(text)) || (description!=null && match(description))) return node
        for(i in 0 until node.childCount) find(node.getChild(i),match)?.let { return it }
        return null
    }
    private fun waitNode(label: String, match: (String) -> Boolean = { it==label || labelMatches(it,label) }): AccessibilityNodeInfo {
        val deadline=SystemClock.uptimeMillis()+30_000
        var attempts=0
        while(SystemClock.uptimeMillis()<deadline) {
            dismissImmersiveModePrompt()
            // A slow emulator can show the system's "isn't responding" prompt: wait, as a person would.
            if(find(activeRoot()) { it.endsWith("isn't responding") }!=null)
                find(activeRoot()) { it=="Wait" }?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            find(activeRoot(),match)?.let { return it }
            if(++attempts%20==0) scrollForward()
            SystemClock.sleep(100)
        }
        fun visible(node: AccessibilityNodeInfo?): String {
            if(node==null) return ""
            return "[${node.text}/${node.contentDescription}]" + (0 until node.childCount).joinToString("") { visible(node.getChild(it)) }
        }
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            java.io.File(instrumentation.targetContext.filesDir,"timeline-test-failure.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
            }
        }
        error("Missing UI node: $label; tree=${visible(activeRoot())}")
    }
    private fun tap(label: String) {
        var node=waitNode(label)
        while(!node.isClickable && node.parent!=null) node=node.parent
        assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync()
    }
    private fun setText(label: String, text: String) {
        var node=waitNode(label)
        while(!node.isEditable && node.parent!=null) node=node.parent
        val args=Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text) }
        assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args))
        instrumentation.waitForIdleSync()
    }
    private suspend fun waitFor(message: String, condition: suspend () -> Boolean) {
        try { withTimeout(10_000) { while(!condition()) delay(50) } }
        catch(e: Exception) { throw AssertionError("Timed out: $message",e) }
    }

    @Test fun movesCopyRedoAndTextModeOnScreen() = runBlocking {
        val context=instrumentation.targetContext
        check(isIsolatedTestPackage(context.packageName))
        val settings=SettingsStore(context)
        settings.save(settings.load().copy(textMode=false))
        val db=openChessDatabase(context)
        db.clearAllTables()
        db.games().save(SavedGame("timeline-fixture",GameMode.LOCAL_TWO_PLAYER.name,moves="e2e4 e7e5 g1f3",undone="b8c6 f1b5"))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                tap("Continue game")
                // The move list: selectable text, moves taken back included, and a Copy button.
                tap("Menu"); tap("Move list")
                waitNode("move list text") { it.contains("Nf3") && it.contains("Nc6") && it.contains("Bb5") }
                waitNode("Grey moves were taken back") { it.startsWith("Grey moves were taken back") }
                tap("Copy moves")
                var copied: String?=null
                scenario.onActivity { copied=it.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString() }
                assertEquals("1. e4 e5 2. Nf3",copied)
                tap("Close")

                // Redo from the menu puts the next kept move back.
                tap("Menu"); tap("Redo move")
                waitFor("redo") { db.games().latest()!!.moves=="e2e4 e7e5 g1f3 b8c6" }
                assertEquals("f1b5",db.games().latest()!!.undone)

                // Text mode: no board, the moves written out, a move typed.
                tap("Menu"); tap("Text mode")
                waitNode("Your move")
                assertNull("no board in text mode",find(activeRoot()) { it=="e4, white pawn" })
                setText("Your move","Ke4")
                tap("Play")
                waitNode("Illegal or incomplete move")
                setText("Your move","Bc4")
                tap("Play")
                waitFor("typed move") { db.games().latest()!!.moves=="e2e4 e7e5 g1f3 b8c6 f1c4" }
                assertEquals("a different move starts a new line","",db.games().latest()!!.undone)
                // With the on-screen keyboard open on a short screen, Show the pieces waits for it to close.
                scenario.onActivity { WindowCompat.getInsetsController(it.window,it.window.decorView).hide(WindowInsetsCompat.Type.ime()) }
                tap("Show the pieces")
                waitNode("white pieces") { it.startsWith("White: Ke1, Qd1") && it.contains("Bc4") }

                // Review, step back two moves and carry on from there: the later moves are kept.
                tap("Menu"); tap("Review game")
                tap("Previous move"); tap("Previous move")
                tap("Menu"); tap("Play from here")
                waitNode("Play from here?")
                tap("Play from here")
                waitFor("played from move 3") { db.games().latest()!!.moves=="e2e4 e7e5 g1f3" }
                assertEquals("b8c6 f1c4",db.games().latest()!!.undone)

                // Back to the board.
                tap("Menu"); tap("Text mode")  // the switch, now on: off again shows the board
                waitNode("e4, white pawn")
                assertFalse(SettingsStore(context).load().textMode)
            }
        } finally {
            settings.save(settings.load().copy(textMode=false))
            db.close()
        }
    }
}
