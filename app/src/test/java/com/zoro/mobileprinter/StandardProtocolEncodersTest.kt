package com.zoro.mobileprinter

import com.zoro.mobileprinter.core.driver.ProtocolResolver
import com.zoro.mobileprinter.core.driver.encoders.EscPosEncoder
import com.zoro.mobileprinter.core.driver.encoders.PclEncoder
import com.zoro.mobileprinter.core.driver.GrayBitmap
import com.zoro.mobileprinter.core.driver.fitToCanvas
import com.zoro.mobileprinter.core.driver.packMonoRows
import com.zoro.mobileprinter.core.model.PaperSize
import com.zoro.mobileprinter.core.model.PrinterProtocol
import com.zoro.mobileprinter.core.model.UsbDeviceInfo
import com.zoro.mobileprinter.core.model.UsbInterfaceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StandardProtocolEncodersTest {

    private fun device(vid: Int, pid: Int, usbClass: Int, subClass: Int, protocol: Int = 0): UsbDeviceInfo =
        UsbDeviceInfo(
            name = "test-dev",
            vendorId = vid,
            productId = pid,
            manufacturer = "Test",
            product = "Test Printer",
            serial = "",
            hasPermission = true,
            interfaces = listOf(UsbInterfaceInfo(0, 0, usbClass, subClass, protocol, emptyList())),
        )

    @Test
    fun fitToCanvasKeepsWhiteAndCentersContent() {
        val white = GrayBitmap(4, 4) { _, _ -> 255 }
        val out = white.fitToCanvas(8, 8)
        assertTrue(out.all { it.toInt() and 0xFF == 255 })

        val black = GrayBitmap(2, 2) { _, _ -> 0 }
        val centered = black.fitToCanvas(8, 4)
        assertEquals(0, centered[1 * 8 + 2].toInt() and 0xFF)
        assertEquals(255, centered[0].toInt() and 0xFF)
    }

    @Test
    fun packMonoRowsUsesMsbFirst() {
        val mono = ByteArray(8)
        mono[0] = 1
        mono[7] = 1
        val packed = mono.packMonoRows(8, 1)
        assertEquals(1, packed.size)
        assertEquals(0x81, packed[0].toInt() and 0xFF)
    }

    @Test
    fun escPosContainsGsv0RasterHeaderAndFeed() {
        val black = GrayBitmap(8, 8) { _, _ -> 0 }
        val bytes = EscPosEncoder.encodePage(black, PaperSize.THERMAL_80MM)
        assertEquals(0x1B.toByte(), bytes[0])
        assertEquals('@'.code.toByte(), bytes[1])
        val header = byteArrayOf(0x1D, 0x76, 0x30, 0x00, 72, 0x00, 0x00, 0x01)
        assertTrue(containsSubsequence(bytes, header))
        assertEquals(0x1B.toByte(), bytes[bytes.size - 3])
        assertEquals('d'.code.toByte(), bytes[bytes.size - 2])
        assertEquals(0x03.toByte(), bytes[bytes.size - 1])
    }

    @Test
    fun escPosSplitsLongRasterIntoBlocks() {
        val image = GrayBitmap(8, 8) { _, _ -> 255 }
        val bytes = EscPosEncoder.encodePage(image, PaperSize.THERMAL_58MM)
        val marker = byteArrayOf(0x1D, 0x76, 0x30, 0x00, 48, 0x00)
        assertEquals(2, countSubsequence(bytes, marker))
    }

    @Test
    fun pclContains300DpiRasterAndFormFeed() {
        val white = GrayBitmap(10, 10) { _, _ -> 255 }
        val bytes = PclEncoder.encodePage(white, PaperSize.A4)
        assertEquals(0x1B.toByte(), bytes[0])
        assertEquals('E'.code.toByte(), bytes[1])
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.contains("\u001B*p300Y"))
        assertTrue(text.contains("\u001B*b310W"))
        assertTrue(text.contains("\u001B*r3508T"))
        assertEquals(0x0C.toByte(), bytes[bytes.size - 1])
    }

    @Test
    fun protocolPolicyRecognizesStandardAndFallsBackSafely() {
        assertEquals(
            PrinterProtocol.CANON_PIXMA,
            ProtocolResolver.protocolOf(device(0x04A9, 0x176D, 0xFF, 0x00)),
        )
        assertEquals(
            PrinterProtocol.ESC_POS,
            ProtocolResolver.protocolOf(device(0x04B8, 0x0201, 0xFF, 0x00)),
        )
        assertEquals(
            PrinterProtocol.PCL,
            ProtocolResolver.protocolOf(device(0x03F0, 0x002A, 7, 0x01)),
        )
        assertEquals(
            PrinterProtocol.PDF,
            ProtocolResolver.protocolOf(device(0x03F0, 0x003B, 7, 0x03)),
        )
        // 未实现驱动的协议与无设备时统一回退到已验证的 Canon 光栅驱动
        assertEquals(
            PrinterProtocol.CANON_PIXMA,
            ProtocolResolver.protocolOf(device(0x1234, 0x5678, 7, 0x02)),
        )
        assertEquals(PrinterProtocol.CANON_PIXMA, ProtocolResolver.protocolOf(null))
    }

    private fun containsSubsequence(haystack: ByteArray, needle: ByteArray): Boolean =
        countSubsequence(haystack, needle) > 0

    private fun countSubsequence(haystack: ByteArray, needle: ByteArray): Int {
        var count = 0
        for (i in 0..haystack.size - needle.size) {
            var match = true
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) {
                    match = false
                    break
                }
            }
            if (match) count++
        }
        return count
    }
}
