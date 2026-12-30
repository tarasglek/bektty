package com.bekti.bektty.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarsReturnTest {
    private val bars = BarsReturn()

    private fun tap(focus: Boolean = true, hardwareKeyboard: Boolean = false) = bars.tap(focus, hardwareKeyboard)

    @Test fun bringsBackTheKeyboardAndThenTheBars() {
        assertFalse(tap())
        bars.keyboardShown = true
        assertTrue(tap())
        // The same again after both went.
        bars.keyboardShown = false
        assertFalse(tap())
        bars.keyboardShown = true
        // Closing the keyboard with its own button starts over.
        bars.keyboardShown = false
        assertFalse(tap())
    }

    @Test fun bringsBackTheBarsWhenTheKeyboardStaysAway() {
        assertFalse(tap())
        assertTrue(tap())
        assertFalse(tap())
    }

    @Test fun bringsBackTheBarsAtOnceWithAHardwareKeyboard() = assertTrue(tap(hardwareKeyboard = true))

    @Test fun aTapThatMovesTheFocusBringsBackNoBars() {
        bars.keyboardShown = true
        assertFalse(tap(focus = false))
        assertFalse(tap(focus = false, hardwareKeyboard = true))
        assertTrue(tap())
    }
}
