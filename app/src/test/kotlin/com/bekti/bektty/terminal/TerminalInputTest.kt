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

    private fun prefixed(sequence: String, prefix: String? = "C-b"): Pair<List<String>, List<Char>> {
        val sent = mutableListOf<String>()
        val commands = mutableListOf<Char>()
        val pane = TerminalPane("p", columns = 20, rows = 3) { sent += it.decodeToString() }
        val input = TerminalInput { pane }
        input.prefix.key = prefix?.let { KeySequence.parse(it).steps.single() }
        input.prefix.onCommand = { key -> (key.toChar() in "cnp").also { if (it) commands += key.toChar() } }
        runBlocking { input.play(KeySequence.parse(sequence)) }
        return sent to commands
    }

    @Test
    fun `commands after the prefix key don't reach the program`() {
        assertEquals(emptyList<String>() to listOf('n', 'c'), prefixed("C-b, n, C-b, text:c"))
        assertEquals(listOf("n") to listOf('p'), prefixed("C-b, p, n"))
        assertEquals(emptyList<String>() to listOf('n'), prefixed("C-Space, n", prefix = "C-Space"))
        assertEquals(emptyList<String>() to listOf('n'), prefixed("F5, n", prefix = "F5"))
    }

    @Test
    fun `other keys after the prefix key reach the program with it`() {
        assertEquals(listOf("\u0002", "x") to emptyList<Char>(), prefixed("C-b, x"))
        assertEquals(listOf("\u0002", "\u000e") to emptyList<Char>(), prefixed("C-b, C-n"))
        assertEquals(listOf("\u0002", "now") to emptyList<Char>(), prefixed("C-b, text:now"))
        assertEquals(listOf("\u0002", "n") to emptyList<Char>(), prefixed("C-b, C-b, n"))
        assertEquals(listOf("\u0002", "n") to emptyList<Char>(), prefixed("C-b, n", prefix = null))
        assertEquals(listOf("n") to emptyList<Char>(), prefixed("n, n", prefix = "n"))
    }

    @Test
    fun `a waiting prefix key goes to the pane it was pressed in`() {
        val sent = mutableListOf<String>()
        val panes = listOf("a", "b").map { id ->
            TerminalPane(id, columns = 20, rows = 3) { sent += id + it.decodeToString() }
        }
        var focused = panes[0]
        val input = TerminalInput { focused }
        input.prefix.key = KeySequence.parse("C-b").steps.single()
        input.prefix.onCommand = { true }
        runBlocking {
            input.play(KeySequence.parse("C-b"))
            focused = panes[1]
            input.play(KeySequence.parse("c"))
        }
        assertEquals(listOf("a\u0002", "bc"), sent)
        runBlocking { input.play(KeySequence.parse("C-b")) }
        input.prefix.key = null
        assertEquals("b\u0002", sent.last())
    }
}
