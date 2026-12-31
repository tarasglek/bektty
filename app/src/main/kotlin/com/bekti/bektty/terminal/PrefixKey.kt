package com.bekti.bektty.terminal

import android.view.KeyEvent

/**
 * tmux's prefix key for the tabs here. In control mode, tmux gets keys for its programs only, and its own
 * bindings never see them. So the prefix waits here for the next key, which [onCommand] may take. Otherwise
 * both go to the program. The prefix twice goes there once, as in tmux.
 */
class PrefixKey {
    /** The prefix, or null to leave it to the program. */
    var key: KeySequence.Step? = null
        set(value) {
            if (value != field) release()
            field = value
        }

    /** Called with the character after the prefix. Returns whether it was a command. */
    var onCommand: (Int) -> Boolean = { false }

    /** A prefix that waits for the next key: [send] sends it to the [pane] it was pressed in. */
    private class Held(val pane: TerminalPane, val send: () -> Unit)

    private var held: Held? = null

    /**
     * Offers a key before it goes to [pane]: the character it types, or 0, its Android key code, or 0 for text,
     * and its [Ghostty.Mods] [modifiers]. Returns true when the program doesn't get it now. [send] then sends it
     * later, if need be.
     */
    fun take(pane: TerminalPane, codePoint: Int, keyCode: Int, modifiers: Int, send: () -> Unit): Boolean {
        // Another pane may have the focus since.
        if (held?.pane !== pane) release()
        val prefix = matches(codePoint, keyCode, modifiers)
        if (held == null) {
            if (prefix) held = Held(pane, send)
            return prefix
        }
        val plain = modifiers and Ghostty.Mods.SHIFT.inv() == 0
        if (!prefix && plain && codePoint != 0 && onCommand(codePoint)) {
            held = null
            return true
        }
        release()
        return prefix
    }

    /** Sends a prefix that waits for its next key, ahead of input that isn't a key. */
    fun release() {
        val waiting = held
        held = null
        waiting?.send?.invoke()
    }

    // A character's own case or symbol already tells whether Shift was down.
    private fun matches(codePoint: Int, keyCode: Int, modifiers: Int): Boolean = when (val key = key) {
        is KeySequence.Step.Char ->
            codePoint == key.codePoint && modifiers and Ghostty.Mods.SHIFT.inv() == key.modifiers

        is KeySequence.Step.Key ->
            modifiers == key.modifiers &&
                (keyCode == key.keyCode || (codePoint == ' '.code && key.keyCode == KeyEvent.KEYCODE_SPACE))

        else -> false
    }
}
