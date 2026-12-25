package com.zoro.mobileprinter

import com.zoro.mobileprinter.core.model.DocumentType
import com.zoro.mobileprinter.core.share.SharedFileImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedFileImporterTest {

    @Test
    fun detectType_byExtensionFirst() {
        assertEquals(DocumentType.PDF, SharedFileImporter.detectType("合同.PDF", "application/octet-stream"))
        assertEquals(DocumentType.IMAGE, SharedFileImporter.detectType("photo.jpeg", "application/octet-stream"))
        assertEquals(DocumentType.TEXT, SharedFileImporter.detectType("笔记.md", null))
        assertEquals(DocumentType.IMAGE, SharedFileImporter.detectType("webp_img", "image/webp"))
        assertEquals(DocumentType.PDF, SharedFileImporter.detectType("unnamed", "application/pdf"))
    }

    @Test
    fun detectType_rejectsUnsupportedFormats() {
        assertNull(SharedFileImporter.detectType("文档.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
        assertNull(SharedFileImporter.detectType("表格.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        assertNull(SharedFileImporter.detectType("archive.zip", "application/zip"))
    }

    @Test
    fun sanitizeFileName_removesPathSeparatorsAndInvalidChars() {
        val cleaned = SharedFileImporter.sanitizeFileName("微信文件:2026/../x")
        org.junit.Assert.assertFalse(cleaned.contains('/'))
        org.junit.Assert.assertFalse(cleaned.contains('\\'))
        org.junit.Assert.assertFalse(cleaned.contains(':'))
        org.junit.Assert.assertFalse(cleaned.contains(".."))
        org.junit.Assert.assertTrue(cleaned.startsWith("微信文件_2026"))
        assertEquals("a_b_c_d", SharedFileImporter.sanitizeFileName("a\\b/c?d"))
    }
}
