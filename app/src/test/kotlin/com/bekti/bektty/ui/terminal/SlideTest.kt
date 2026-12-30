package com.bekti.bektty.ui.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

class SlideTest {
    @Test
    fun staysPutWithoutKeyboard() = assertEquals(0, slide(shown = 1000, covered = 0, top = 900, bottom = 1000))

    @Test
    fun showsTheLastLineOfAFullScreen() = assertEquals(400, slide(shown = 600, covered = 400, top = 950, bottom = 1000))

    @Test
    fun staysPutWhenTheTextFits() = assertEquals(0, slide(shown = 600, covered = 400, top = 100, bottom = 120))

    @Test
    fun slidesOnlyAsFarAsTheTextGoes() = assertEquals(100, slide(shown = 600, covered = 400, top = 680, bottom = 700))

    @Test
    fun showsAMatchAtEitherEnd() {
        assertEquals(0, slide(shown = 600, covered = 400, top = 0, bottom = 20))
        assertEquals(400, slide(shown = 600, covered = 400, top = 980, bottom = 1000))
    }

    @Test
    fun keepsTheCursorInView() = assertEquals(50, slide(shown = 600, covered = 400, top = 50, bottom = 1000))
}
