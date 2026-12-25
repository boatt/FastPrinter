package com.zoro.mobileprinter

import com.zoro.mobileprinter.core.render.parsePageRange
import org.junit.Assert.assertEquals
import org.junit.Test

class PageRangeTest {
    @Test
    fun parsesRangesAndSinglePages() {
        assertEquals(listOf(0, 1, 2, 4, 7), parsePageRange("1-3,5,8", 10))
    }

    @Test
    fun blankMeansAllPages() {
        assertEquals(listOf(0, 1, 2), parsePageRange("", 3))
    }

    @Test
    fun openEndedRangeAndClamping() {
        assertEquals(listOf(2, 3, 4), parsePageRange("3-", 5))
        assertEquals(listOf(0, 1, 2, 3, 4), parsePageRange("1-99", 5))
    }
}
