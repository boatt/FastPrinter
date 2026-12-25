package com.zoro.mobileprinter

import com.zoro.mobileprinter.core.driver.CompatiblePrinters
import com.zoro.mobileprinter.core.driver.DriverRegistry
import com.zoro.mobileprinter.core.driver.ProtocolResolver
import com.zoro.mobileprinter.core.driver.api.CompatibleLevel
import com.zoro.mobileprinter.core.driver.api.DitherKind
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.GrayBitmap
import com.zoro.mobileprinter.core.driver.api.ResolutionConfidence
import com.zoro.mobileprinter.core.driver.catalog.PrinterCatalog
import com.zoro.mobileprinter.core.driver.encoders.DplEncoder
import com.zoro.mobileprinter.core.driver.encoders.EscP2Encoder
import com.zoro.mobileprinter.core.driver.encoders.EncoderFactory
import com.zoro.mobileprinter.core.driver.encoders.PclEncoder
import com.zoro.mobileprinter.core.driver.ditherToMono
import com.zoro.mobileprinter.core.driver.packMonoRows
import com.zoro.mobileprinter.core.driver.raster.DitherEngines
import com.zoro.mobileprinter.core.model.PaperSize
import com.zoro.mobileprinter.core.model.PrinterProtocol
import com.zoro.mobileprinter.core.model.UsbDeviceInfo
import com.zoro.mobileprinter.core.model.UsbInterfaceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DriverArchitectureTest {

    private val catalog: PrinterCatalog by lazy {
        val file = File("src/main/assets/gutenprint_catalog.tsv")
        assertTrue("机型库资源缺失：${file.absolutePath}", file.exists())
        PrinterCatalog.fromLines(file.readLines(Charsets.UTF_8))
    }

    private fun device(vid: Int, pid: Int, product: String, manufacturer: String = ""): UsbDeviceInfo =
        UsbDeviceInfo(
            name = "usb-test",
            vendorId = vid,
            productId = pid,
            manufacturer = manufacturer,
            product = product,
            serial = "",
            hasPermission = true,
            interfaces = listOf(UsbInterfaceInfo(0, 0, 0xFF, 0, 0, emptyList())),
        )

    @Test
    fun catalogLoadsCompleteGutenprintModelDatabase() {
        assertEquals(3566, catalog.totalModels)
        assertEquals(8, catalog.familySummaries.size)
        assertEquals(1606, catalog.entriesOf("pcl").size)
        assertEquals(1187, catalog.entriesOf("canon").size)
        assertEquals(589, catalog.entriesOf("escp2").size)
        assertEquals(30, catalog.entriesOf("dpl").size)
    }

    @Test
    fun catalogSearchAndUsbProductMatching() {
        assertTrue(catalog.search("MG2500").any { it.name.contains("MG2500") })
        assertTrue(catalog.search("LaserJet 1010").any { it.name.contains("LaserJet 1010") })
        assertTrue(catalog.search("XP-240").any { it.name.contains("XP-240") })

        val mg = catalog.matchUsbProduct("Canon MG2500 series", "Canon")
        assertNotNull(mg)
        assertEquals(CompatibleLevel.VERIFIED, catalog.levelOf(mg!!))
        assertEquals(DriverFamily.CANON_BJL, mg.driverFamily)

        val hp = catalog.matchUsbProduct("HP LaserJet 1010", "HP")
        assertNotNull(hp)
        assertEquals(DriverFamily.PCL, hp!!.driverFamily)

        // Canon 私有家族不虚报：仅 MG2500 真机验证、MG24/25/29 同能力表为同系列相近
        assertEquals(CompatibleLevel.VERIFIED, catalog.levelOf(catalog.search("MG2500").first()))
        assertEquals(CompatibleLevel.FAMILY, catalog.levelOf(catalog.search("MG2510").first()))
        assertEquals(CompatibleLevel.CATALOG, catalog.levelOf(catalog.search("Canon BJ-30").first()))
        assertEquals(CompatibleLevel.STANDARD, catalog.levelOf(catalog.search("HP LaserJet 1010").first()))
    }

    @Test
    fun resolverUsesExactVidPidThenCatalogThenUsbClass() {
        val mg = ProtocolResolver.resolve(device(0x04A9, 0x176D, "Canon MG2500"), catalog)
        assertEquals(PrinterProtocol.CANON_PIXMA, mg.protocol)
        assertEquals(ResolutionConfidence.EXACT_VID_PID, mg.confidence)
        assertEquals(CompatibleLevel.VERIFIED, mg.compatibilityLevel)

        val epson = ProtocolResolver.resolve(device(0x04B8, 0x11AF, "EPSON XP-240 Series", "EPSON"), catalog)
        assertEquals(PrinterProtocol.ESC_P2, epson.protocol)
        assertEquals(DriverFamily.ESC_P2, epson.family)

        val hp = ProtocolResolver.resolve(device(0x03F0, 0x002A, "HP LaserJet 1010", "HP"), catalog)
        assertEquals(PrinterProtocol.PCL, hp.protocol)
        assertEquals(DriverFamily.PCL, hp.family)

        assertEquals(DriverRegistry.familyOf(PrinterProtocol.DPL), DriverFamily.DPL)
        assertEquals(DriverRegistry.familyOf(PrinterProtocol.ESC_P2), DriverFamily.ESC_P2)
    }

    @Test
    fun factoryCoversEveryAvailableFamilyOnly() {
        DriverFamily.values().forEach { family ->
            assertEquals(family.encoderAvailable, EncoderFactory.create(family) != null)
        }
    }

    @Test
    fun ditherEnginesPreserveExtremesAndBayer4MatchesReference() {
        val bayer4 = DitherEngines.bayerMatrix(2)
        assertEquals(
            listOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5),
            bayer4.toList(),
        )
        val white = ByteArray(16) { 255.toByte() }
        val black = ByteArray(16) { 0.toByte() }
        DitherKind.values().forEach { kind ->
            val engine = DitherEngines.of(kind)
            assertTrue("纯白不应出墨点：$kind", engine.toMono(white, 4, 4).all { it == 0.toByte() })
            assertTrue("纯黑应全出墨点：$kind", engine.toMono(black, 4, 4).all { it == 1.toByte() })
        }
        val gradient = ByteArray(256) { it.toByte() }
        val evenTone = DitherEngines.of(DitherKind.EVEN_TONE).toMono(gradient, 16, 16)
        assertTrue("误差扩散应产生墨点", evenTone.any { it == 1.toByte() })
        assertTrue("误差扩散应保留高光留白", evenTone.any { it == 0.toByte() })
    }

    @Test
    fun escP2EncoderEmitsUnitPlaneAndFormFeed() {
        val white = GrayBitmap(8, 8) { _, _ -> 255 }
        val bytes = EscP2Encoder.encodePage(white, PaperSize.A4)
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.contains("\u001B@"))
        assertTrue(text.contains("\u001B(U\u0003\u0000\u0003\u0000\u0001"))
        assertTrue(text.contains("\u001B(i\u0003\u0000\u0003\u0000\u0000"))
        assertTrue(text.contains("\u001B(."))
        assertEquals(0x0C.toByte(), bytes.last())
    }

    @Test
    fun dplEncoderEmitsLabelHeaderBitmapAndPrint() {
        val black = GrayBitmap(8, 8) { _, _ -> 0 }
        val bytes = DplEncoder.encodePage(black, PaperSize.LABEL_50X30)
        val text = String(bytes, Charsets.US_ASCII)
        assertTrue(text.startsWith("! 0 200 200 "))
        assertTrue(text.contains("R 0 0 "))
        assertTrue(text.contains("FF"))
        assertTrue(text.trimEnd().endsWith("PRINT"))
    }

    @Test
    fun pclDeltaRowCompressionReducesPayload() {
        val image = GrayBitmap(64, 64) { x, y -> if ((x + y) % 4 == 0) 0 else 255 }
        val raw = PclEncoder.encodePage(image, PaperSize.A4)
        val compressed = PclEncoder.encodePageCompressed(image, PaperSize.A4)
        val compressedText = String(compressed, Charsets.ISO_8859_1)
        assertTrue(compressedText.contains("\u001B*b2M"))
        assertTrue("Delta Row 压缩应比未压缩更小", compressed.size < raw.size)
        assertEquals(0x0C.toByte(), compressed.last())
    }

    @Test
    fun compatibleGroupsFromCatalogKeepHonestLevels() {
        val groups = CompatiblePrinters.fromCatalog(catalog)
        assertEquals(8, groups.size)
        assertEquals(catalog.totalModels, groups.sumOf { it.catalogCount })
        assertTrue(
            groups.flatMap { it.models }.any {
                it.name.contains("MG2500") && it.level == CompatibleLevel.VERIFIED
            },
        )
        val dyeSub = groups.first { it.titleRes == com.zoro.mobileprinter.R.string.group_dyesub_title }
        assertEquals(CompatibleLevel.CATALOG, catalog.levelOf(dyeSub.models.first().let { e ->
            catalog.search(e.name).first { it.driverFamily == DriverFamily.DYESUB }
        }))
    }

    @Test
    fun ditheringAndRowPackingStayConsistent() {
        val mono = ByteArray(16) { if (it % 2 == 0) 1 else 0 }
        val packed = mono.packMonoRows(8, 2)
        assertEquals(0xAA.toByte(), packed[0])
        assertEquals(0xAA.toByte(), packed[1])
        val gray = ByteArray(16) { 0 }
        val dithered = gray.ditherToMono(4, 4, DitherEngines.of(DitherKind.BAYER_4))
        assertTrue(dithered.all { it == 1.toByte() })
    }
}
