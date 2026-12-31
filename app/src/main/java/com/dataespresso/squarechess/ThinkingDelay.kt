package com.dataespresso.squarechess

/**
 * The "Computer takes its time" setting: how long the computer's move should take in all, like
 * a person thinking, so its replies don't land the moment the player lets go of a piece. A forced
 * move (only one legal move) is quick; otherwise 1 to 3.5 seconds, picked by [random] (0..1).
 * The engine's own time counts towards it. Timed games get no delay: it would cost clock time.
 * Mirrors thinkingDelayMs in the website's game.js.
 */
fun thinkingDelayMs(legalMoves: Int, random: Double): Long =
    if (legalMoves <= 1) 500L else 1000L + (random.coerceIn(0.0, 1.0) * 2500).toLong()
