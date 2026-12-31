package com.dataespresso.squarechess

import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Playing with a gamepad or the controls of a handheld (RG Rotate and the like): the d-pad moves a
 * cursor over the board and A presses the square under it, like a tap, so a piece is picked up and
 * put down without touching the screen. B puts a picked-up piece back (otherwise it is Back).
 *
 * The cursor is in screen cells (column 0 at the left, row 0 at the top), so up is always up,
 * whichever way the board is turned. The board reads [presses] and [cancels]: each new count is
 * one press of A or B.
 */
class BoardCursor {
    var visible by mutableStateOf(false)
    var col by mutableIntStateOf(4)
    var row by mutableIntStateOf(6)
    var presses by mutableIntStateOf(0)
    var cancels by mutableIntStateOf(0)
    /** Written by the board: a piece is picked up, so B puts it back instead of going back. */
    var hasSelection=false

    /** The first d-pad press only shows the cursor, where it was last. */
    fun move(dCol: Int, dRow: Int) {
        if(!visible) { visible=true; return }
        col=(col+dCol).coerceIn(0,7); row=(row+dRow).coerceIn(0,7)
    }
    fun press() { if(!visible) visible=true else presses++ }
    fun cancel(): Boolean { if(!visible || !hasSelection) return false; cancels++; return true }
}

/** The cursor of the board on screen; null where no gamepad play is offered. */
val LocalBoardCursor=staticCompositionLocalOf<BoardCursor?> { null }

/** What the buttons other than the d-pad, A and B do on the game screen; set by the screen while it is shown. */
class GamepadActions(
    val menu: () -> Unit = {},
    val boardOnly: () -> Unit = {},
    val hint: () -> Unit = {},
    val flip: () -> Unit = {},
    /** L1 (-1) and R1 (+1): through the game, starting a review from the live game. */
    val step: (Int) -> Unit = {},
)

/**
 * A key from a gamepad or a d-pad remote. A keyboard's arrow keys are left alone: they move the
 * focus between buttons, as they always have.
 */
fun isGamepadKey(event: KeyEvent): Boolean {
    if(KeyEvent.isGamepadButton(event.keyCode)) return true
    if(event.keyCode !in DPAD_KEYS) return false
    // The event's own source and its device's: a hat or stick turned into d-pad keys, or keys sent
    // by a test tool, can come from a stand-in device.
    val sources=event.source or (event.device?.sources ?: 0)
    fun has(source: Int)=sources and source==source
    if(has(InputDevice.SOURCE_GAMEPAD) || has(InputDevice.SOURCE_JOYSTICK)) return true
    return event.isFromSource(InputDevice.SOURCE_DPAD) && event.device?.keyboardType!=InputDevice.KEYBOARD_TYPE_ALPHABETIC
}

private val DPAD_KEYS=setOf(KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,
    KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_CENTER)

/**
 * One key press on a board screen. True when it was used; false lets it go on (B then works as
 * Back, through the system's own fallback). [onGame] is false on a puzzle: only the board's keys.
 */
fun gamepadKey(keyCode: Int, cursor: BoardCursor, actions: GamepadActions, onGame: Boolean, reviewing: Boolean): Boolean =
    when(keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> { if(reviewing) actions.step(-1000) else cursor.move(0,-1); true }
        KeyEvent.KEYCODE_DPAD_DOWN -> { if(reviewing) actions.step(1000) else cursor.move(0,1); true }
        KeyEvent.KEYCODE_DPAD_LEFT -> { if(reviewing) actions.step(-1) else cursor.move(-1,0); true }
        KeyEvent.KEYCODE_DPAD_RIGHT -> { if(reviewing) actions.step(1) else cursor.move(1,0); true }
        KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_DPAD_CENTER -> { if(!reviewing) cursor.press(); !reviewing }
        KeyEvent.KEYCODE_BUTTON_B -> cursor.cancel()
        KeyEvent.KEYCODE_BUTTON_START -> { if(onGame) actions.menu(); onGame }
        KeyEvent.KEYCODE_BUTTON_SELECT -> { if(onGame) actions.boardOnly(); onGame }
        KeyEvent.KEYCODE_BUTTON_X -> { if(onGame && !reviewing) actions.hint(); onGame }
        KeyEvent.KEYCODE_BUTTON_Y -> { if(onGame) actions.flip(); onGame }
        KeyEvent.KEYCODE_BUTTON_L1 -> { if(onGame) actions.step(-1); onGame }
        KeyEvent.KEYCODE_BUTTON_R1 -> { if(onGame) actions.step(1); onGame }
        else -> false
    }
