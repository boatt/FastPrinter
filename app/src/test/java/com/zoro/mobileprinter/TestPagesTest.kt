package com.zoro.mobileprinter

import com.zoro.mobileprinter.core.usb.TestPages
import org.junit.Assert.assertTrue
import org.junit.Test

class TestPagesTest {

    @Test
    fun pdfIsStructurallyValid() {
        val pdf = String(TestPages.pdf(), Charsets.US_ASCII)
        assertTrue(pdf.startsWith("%PDF-1.4"))
        assertTrue(pdf.contains("startxref"))
        assertTrue(pdf.trimEnd().endsWith("%%EOF"))
        val xrefOffset = pdf.substringAfter("startxref\n").substringBefore('\n').toInt()
        assertTrue(pdf.substring(xrefOffset).startsWith("xref"))
    }
}
