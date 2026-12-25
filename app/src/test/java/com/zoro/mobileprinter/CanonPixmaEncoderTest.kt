package com.zoro.mobileprinter

import com.zoro.mobileprinter.core.driver.CanonPixmaEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CanonPixmaEncoderTest {

    /** Gutenprint 5.3 MG2400/MG2500 300dpi A4 普通纸参考输出的初始化段（191 字节）。 */
    private val gutenprintInit = hex(
        "1B5B4B0200000F1B28620100011B28710100011B28640400012C012C1B28742A008000010100020100020100020100020000000000000000000000000000000000000000000000000000001B28630300" +
            "3000011B28702E0002AA000001E00000000000000258000000530000004B000012B700001AA000000000000000000000135E00001B681B285009000000000001000100001B285403000304041B286C03" +
            "003400001B28760100001B28490100011B284A0100081B284C0400434D594B",
    )

    private fun hex(s: String): ByteArray =
        ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test
    fun initCommands_matchesGutenprintMg2400ReferenceByteForByte() {
        val init = CanonPixmaEncoder.INIT_COMMANDS
        assertEquals("初始化命令长度与 Gutenprint 300dpi 参考流不一致", gutenprintInit.size, init.size)
        val firstDiff = gutenprintInit.indices.firstOrNull { init[it] != gutenprintInit[it] }
        if (firstDiff != null) {
            System.err.println("FIRST DIFF at $firstDiff: mine=${init[firstDiff].toInt() and 0xFF} ref=${gutenprintInit[firstDiff].toInt() and 0xFF}")
            System.err.println("MINE: ${init.joinToString("") { "%02X".format(it) }}")
            System.err.println("REF : ${gutenprintInit.joinToString("") { "%02X".format(it) }}")
        }
        assertTrue("初始化命令与 Gutenprint 参考流存在字节差异", firstDiff == null)
        val text = init.toString(Charsets.US_ASCII)
        assertTrue("MG2400/2500 不发 BJLSTART 控制串", !text.contains("BJLSTART"))
    }

    @Test
    fun packBits_roundTrip_allZeros() {
        val input = ByteArray(300)
        val packed = CanonPixmaEncoder.packBits(input)
        assertEquals(6, packed.size)
        assertEquals((257 - 128).toByte(), packed[0])
        assertEquals(0.toByte(), packed[1])
        assertEquals((257 - 128).toByte(), packed[2])
        assertEquals(0.toByte(), packed[3])
        assertEquals((257 - 44).toByte(), packed[4])
        assertEquals(0.toByte(), packed[5])
        assertTrue(input.contentEquals(unpackPackBits(packed, input.size)))
    }

    @Test
    fun packBits_neverEmitsTerminator() {
        val patterns = listOf(
            ByteArray(300) { if (it % 7 == 0) 0xFF.toByte() else 0 },
            ByteArray(300) { it.toByte() },
            ByteArray(300) { if (it < 150) 0xAA.toByte() else 0x55.toByte() },
        )
        patterns.forEach { input ->
            val packed = CanonPixmaEncoder.packBits(input)
            assertTrue(input.contentEquals(unpackPackBits(packed, input.size)))
        }
    }

    @Test
    fun geometry_matchesGutenprint300Dpi() {
        assertEquals(2400, CanonPixmaEncoder.PRINT_WIDTH)
        assertEquals(3400, CanonPixmaEncoder.PRINT_HEIGHT)
        val end = CanonPixmaEncoder.endCommands()
        assertEquals(0x0C.toByte(), end[0])
        assertEquals(7, end.size)
    }

    @Test
    fun fitToPage_keepsAspectRatioAndCenters() {
        // 正方形图片（如用户打印的 320x320 透明 PNG）必须仍是正方形，不能拉成 A4 比例
        val square = CanonPixmaEncoder.fitToPage(320, 320)
        assertEquals(2400, square.width)
        assertEquals(2400, square.height)
        assertEquals(0, square.left)
        assertEquals(500, square.top)

        // 宽图 / 竖图都只按较小比例缩放并居中，不裁切
        val wide = CanonPixmaEncoder.fitToPage(2000, 1000)
        assertEquals(2400, wide.width)
        assertEquals(1200, wide.height)
        assertEquals(0, wide.left)
        assertEquals(1100, wide.top)

        val tall = CanonPixmaEncoder.fitToPage(1000, 2000)
        assertEquals(1700, tall.width)
        assertEquals(3400, tall.height)
        assertEquals(350, tall.left)
        assertEquals(0, tall.top)
    }

    @Test
    fun ivecXmlJobHeaderAndFooter() {
        assertEquals(680, CanonPixmaEncoder.PREXML.toByteArray(Charsets.US_ASCII).size)
        assertEquals(263, CanonPixmaEncoder.POSTXML.toByteArray(Charsets.US_ASCII).size)
        assertTrue(CanonPixmaEncoder.PREXML.contains("<ivec:operation>StartJob</ivec:operation>"))
        assertTrue(CanonPixmaEncoder.PREXML.contains("<vcn:ijoperation>ModeShift</vcn:ijoperation>"))
        assertTrue(CanonPixmaEncoder.POSTXML.contains("<ivec:operation>EndJob</ivec:operation>"))
        val footer = CanonPixmaEncoder.jobEndCommands()
        assertEquals(0x1B.toByte(), footer[0])
        assertEquals(0x40.toByte(), footer[1])
        assertEquals(0x3C.toByte(), footer[2]) // ESC@ 仅 2 字节，紧跟 '<?xml'
        assertTrue(footer.toString(Charsets.US_ASCII).contains("EndJob"))
    }

    private fun unpackPackBits(packed: ByteArray, expected: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < packed.size) {
            val n = packed[i++].toInt() and 0xFF
            if (n <= 127) {
                val len = n + 1
                out.write(packed, i, len)
                i += len
            } else if (n >= 129) {
                val count = 257 - n
                val b = packed[i++]
                repeat(count) { out.write(b.toInt()) }
            } else {
                throw AssertionError("非法 PackBits 控制字节 0x80")
            }
        }
        val result = out.toByteArray()
        assertEquals(expected, result.size)
        return result
    }
}
