package com.zoro.mobileprinter

import com.zoro.mobileprinter.core.model.DocumentType
import com.zoro.mobileprinter.core.peer.PeerDecision
import com.zoro.mobileprinter.core.peer.PeerHttp
import com.zoro.mobileprinter.core.peer.PeerIncomingRequest
import com.zoro.mobileprinter.core.peer.PeerTransferBus
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PeerTransferTest {

    @Test
    fun multipart_roundTrip_keepsChineseFileNameAndBinaryData() {
        val fileBytes = ByteArray(512) { (it * 31 + 7).toByte() }
        val body = PeerHttp.buildMultipart(
            fields = mapOf("fromName" to "vivo V2464A", "color" to "color", "copies" to "2"),
            fileField = "file",
            fileName = "照片 测试.png",
            fileBytes = fileBytes,
            fileContentType = "image/png",
        )
        val boundary = PeerHttp.parseBoundary(body.contentType)
        assertEquals(true, boundary != null)
        val parts = PeerHttp.parseMultipart(body.bytes, boundary!!)
        assertEquals(4, parts.size)
        assertEquals("vivo V2464A", parts.first { it.name == "fromName" }.text())
        assertEquals("color", parts.first { it.name == "color" }.text())
        assertEquals("2", parts.first { it.name == "copies" }.text())
        val filePart = parts.first { it.name == "file" }
        assertEquals("照片 测试.png", filePart.fileName)
        assertEquals("image/png", filePart.contentType)
        assertTrue(filePart.data.contentEquals(fileBytes))
        assertEquals(DocumentType.IMAGE, PeerHttp.detectDocumentType(filePart.fileName!!, filePart.contentType))
    }

    @Test
    fun sanitizeFileName_andTypes() {
        assertEquals("a_b.pdf", PeerHttp.sanitizeFileName("../../a:b.pdf"))
        assertEquals(DocumentType.PDF, PeerHttp.detectDocumentType("合同.PDF", null))
        assertEquals(DocumentType.TEXT, PeerHttp.detectDocumentType("note.txt", null))
        assertNull(PeerHttp.detectDocumentType("a.docx", "application/msword"))
    }

    @Test
    fun bus_autoAcceptsAfterTimeout() = runBlocking {
        val bus = PeerTransferBus()
        val request = PeerIncomingRequest(
            id = 1L,
            fromName = "OPPO",
            fileName = "test.png",
            fileSize = 128L,
            color = false,
            copies = 1,
            savedFile = File("/tmp/test.png"),
            autoAcceptMs = 200L,
        )
        assertEquals(PeerDecision.ACCEPT, bus.awaitDecision(request))
        assertNull(bus.incoming.value)
    }

    @Test
    fun bus_manualReject_andBusyGuard() = runBlocking {
        val bus = PeerTransferBus()
        val req1 = PeerIncomingRequest(1L, "A", "1.png", 10L, true, 1, File("/tmp/1.png"), autoAcceptMs = 20_000L)
        val req2 = PeerIncomingRequest(2L, "A", "2.png", 10L, true, 1, File("/tmp/2.png"), autoAcceptMs = 20_000L)
        val first = async { bus.awaitDecision(req1) }
        // 让出事件循环，使第一个请求进入待确认状态
        delay(50)
        assertEquals(PeerDecision.REJECT, bus.awaitDecision(req2))
        bus.decide(PeerDecision.REJECT)
        assertEquals(PeerDecision.REJECT, first.await())
        assertNull(bus.incoming.value)
    }
}
