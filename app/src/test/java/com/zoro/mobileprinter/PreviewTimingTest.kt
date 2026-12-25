package com.zoro.mobileprinter

import com.zoro.mobileprinter.core.preview.PreviewRequest
import com.zoro.mobileprinter.core.preview.PreviewTiming
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewTimingTest {

    @Test
    fun autoPrintDelayIsEightSeconds() {
        assertEquals(8_000L, PreviewTiming.AUTO_PRINT_DELAY_MS)
    }

    @Test
    fun remainingMillisCountsDownAndClampsAtZero() {
        val deadline = 100_000L
        assertEquals(8_000L, PreviewTiming.remainingMillis(deadline, 92_000L))
        assertEquals(3_500L, PreviewTiming.remainingMillis(deadline, 96_500L))
        assertEquals(0L, PreviewTiming.remainingMillis(deadline, 100_000L))
        assertEquals(0L, PreviewTiming.remainingMillis(deadline, 108_000L))
    }

    @Test
    fun optionTextReflectsColorAndCopies() {
        val monochrome = PreviewRequest(1, "a.pdf", null, true, 2, 0L)
        val color = PreviewRequest(2, "b.png", null, false, 3, 0L)
        assertEquals("黑白 · 2 份", monochrome.optionText)
        assertEquals("彩色 · 3 份", color.optionText)
    }
}
