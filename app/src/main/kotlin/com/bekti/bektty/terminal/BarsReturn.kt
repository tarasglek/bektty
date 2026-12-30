package com.bekti.bektty.terminal

/**
 * What a tap on the terminal brings back while the bars are hidden: first the touch keyboard, then the bars.
 */
internal class BarsReturn {
    // A tap asked for the touch keyboard, which hasn't shown since.
    private var asked = false

    /** Whether the touch keyboard shows. */
    var keyboardShown = false
        set(shown) {
            field = shown
            if (shown) asked = false
        }

    /**
     * Whether a tap brings back the bars. One on a pane that didn't have the [focus] only gives it that and the
     * keyboard. With a [hardwareKeyboard] there is none to wait for, and one that was asked for but didn't show
     * must not keep the bars away.
     */
    fun tap(focus: Boolean, hardwareKeyboard: Boolean): Boolean {
        if (!focus) return false
        val bars = hardwareKeyboard || keyboardShown || asked
        asked = !bars
        return bars
    }
}
