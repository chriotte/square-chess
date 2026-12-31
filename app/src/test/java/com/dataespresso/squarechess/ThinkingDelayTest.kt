package com.dataespresso.squarechess

import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkingDelayTest {
    @Test fun aForcedMoveIsQuick() {
        assertEquals(500L, thinkingDelayMs(1, 0.9))
    }
    @Test fun otherMovesTakeOneToThreeAndAHalfSeconds() {
        assertEquals(1000L, thinkingDelayMs(20, 0.0))
        assertEquals(2250L, thinkingDelayMs(20, 0.5))
        assertEquals(3500L, thinkingDelayMs(20, 1.0))
        assertEquals(3500L, thinkingDelayMs(20, 7.0))
    }
}
