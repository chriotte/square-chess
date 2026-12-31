package com.dataespresso.squarechess

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class GamepadTest {
    private class Calls { val log=mutableListOf<String>() }
    private fun actions(c: Calls)=GamepadActions(menu={c.log+="menu"},boardOnly={c.log+="boardOnly"},hint={c.log+="hint"},
        flip={c.log+="flip"},step={c.log+="step $it"})

    @Test fun theFirstDpadPressShowsTheCursorThenMovesItWithinTheBoard() {
        val cursor=BoardCursor()
        assertTrue(gamepadKey(KeyEvent.KEYCODE_DPAD_UP,cursor,GamepadActions(),onGame=true,reviewing=false))
        assertTrue(cursor.visible); assertEquals(4 to 6,cursor.col to cursor.row)
        repeat(10) { gamepadKey(KeyEvent.KEYCODE_DPAD_UP,cursor,GamepadActions(),onGame=true,reviewing=false) }
        assertEquals(0,cursor.row)
        repeat(10) { gamepadKey(KeyEvent.KEYCODE_DPAD_RIGHT,cursor,GamepadActions(),onGame=true,reviewing=false) }
        assertEquals(7,cursor.col)
    }

    @Test fun aPressesAndBOnlyCancelsAPickedUpPiece() {
        val cursor=BoardCursor()
        gamepadKey(KeyEvent.KEYCODE_BUTTON_A,cursor,GamepadActions(),onGame=true,reviewing=false)
        assertEquals("the first A only shows the cursor",0,cursor.presses)
        gamepadKey(KeyEvent.KEYCODE_BUTTON_A,cursor,GamepadActions(),onGame=true,reviewing=false)
        assertEquals(1,cursor.presses)
        assertFalse("nothing picked up: B goes on to Back",gamepadKey(KeyEvent.KEYCODE_BUTTON_B,cursor,GamepadActions(),onGame=true,reviewing=false))
        cursor.hasSelection=true
        assertTrue(gamepadKey(KeyEvent.KEYCODE_BUTTON_B,cursor,GamepadActions(),onGame=true,reviewing=false))
        assertEquals(1,cursor.cancels)
    }

    @Test fun theOtherButtonsWorkInGamesOnly() {
        val c=Calls(); val cursor=BoardCursor()
        for(key in listOf(KeyEvent.KEYCODE_BUTTON_START,KeyEvent.KEYCODE_BUTTON_SELECT,KeyEvent.KEYCODE_BUTTON_X,
                KeyEvent.KEYCODE_BUTTON_Y,KeyEvent.KEYCODE_BUTTON_L1,KeyEvent.KEYCODE_BUTTON_R1))
            assertTrue(gamepadKey(key,cursor,actions(c),onGame=true,reviewing=false))
        assertEquals(listOf("menu","boardOnly","hint","flip","step -1","step 1"),c.log)
        c.log.clear()
        assertFalse(gamepadKey(KeyEvent.KEYCODE_BUTTON_START,cursor,actions(c),onGame=false,reviewing=false))
        assertTrue(c.log.isEmpty())
    }

    @Test fun whileReviewingTheDpadStepsThroughTheGame() {
        val c=Calls(); val cursor=BoardCursor()
        for(key in listOf(KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN))
            gamepadKey(key,cursor,actions(c),onGame=true,reviewing=true)
        assertEquals(listOf("step -1","step 1","step -1000","step 1000"),c.log)
        assertFalse(cursor.visible)
        assertFalse("A does nothing on a reviewed position",gamepadKey(KeyEvent.KEYCODE_BUTTON_A,cursor,actions(c),onGame=true,reviewing=true))
    }
}
