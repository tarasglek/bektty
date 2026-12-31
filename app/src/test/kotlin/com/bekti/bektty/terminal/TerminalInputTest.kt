package com.bekti.bektty.terminal

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalInputTest {
    private fun bytes(sequence: String): List<String> {
        val sent = mutableListOf<String>()
        val pane = TerminalPane("p", columns = 20, rows = 3) { sent += it.decodeToString() }
        runBlocking { TerminalInput { pane }.play(KeySequence.parse(sequence)) }
        return sent
    }

    @Test fun playsKeySequences() {
        assertEquals(listOf("\u0002", "c"), bytes("C-b, c"))
        assertEquals(listOf("\u001b[Z"), bytes("S-Tab"))
        assertEquals(listOf("/compact", "\r"), bytes("text:/compact, Enter"))
        assertEquals(listOf("\u001b", "\u001b"), bytes("Esc, Esc"))
        assertEquals(listOf("\u001bp"), bytes("M-p"))
        assertEquals(listOf("a,b"), bytes("text:a\\,b"))
    }

    @Test(expected = KeySequence.Invalid::class)
    fun rejectsUnknownKeys() {
        KeySequence.parse("C-b, banana")
    }

    @Test fun ctrlMakesControlCharacters() {
        assertEquals("\u0003", typed('c'.code, Ghostty.Mods.CTRL))
        assertEquals("\u0003", typed('C'.code, Ghostty.Mods.CTRL))
        assertEquals("\u0000", typed(' '.code, Ghostty.Mods.CTRL))
    }

    @Test fun altSendsEscapeFirst() {
        assertEquals("\u001bb", typed('b'.code, Ghostty.Mods.ALT))
        assertEquals("\u001b\u0018", typed('x'.code, Ghostty.Mods.ALT or Ghostty.Mods.CTRL))
    }

    @Test fun stickyCtrlAppliesToTheNextCharacterOnly() {
        val sent = mutableListOf<String>()
        val pane = TerminalPane("p", columns = 20, rows = 3) { sent += it.decodeToString() }
        val input = TerminalInput { pane }
        input.modifiers.ctrl = StickyModifiers.State.Once
        runBlocking {
            input.play(KeySequence.parse("text:cd"))
            input.play(KeySequence.parse("x"))
        }
        assertEquals(listOf("\u0003d", "x"), sent)
    }

    @Test fun lockedCtrlStaysOn() {
        val sent = mutableListOf<String>()
        val pane = TerminalPane("p", columns = 20, rows = 3) { sent += it.decodeToString() }
        val input = TerminalInput { pane }
        input.modifiers.ctrl = StickyModifiers.State.Locked
        runBlocking { input.play(KeySequence.parse("c, d")) }
        assertEquals(listOf("\u0003", "\u0004"), sent)
        input.modifiers.clear()
        runBlocking { input.play(KeySequence.parse("c")) }
        assertEquals("c", sent.last())
    }

    @Test
    fun `text with line breaks from a keyboard is pasted, and Enter is typed`() {
        assertTrue(isPaste("ls\nrm file"))
        assertTrue(isPaste("ls\r\n"))
        assertFalse(isPaste("\n"))
        assertFalse(isPaste("\r\n"))
        assertFalse(isPaste("ls -la"))
        assertFalse(isPaste(""))
    }
}
