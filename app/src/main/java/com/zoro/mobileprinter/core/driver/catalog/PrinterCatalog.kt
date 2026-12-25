package com.zoro.mobileprinter.core.driver.catalog

import android.content.res.AssetManager
import com.zoro.mobileprinter.core.driver.api.CompatibleLevel
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.model.PrinterProtocol

/**
 * 机型事实库：数据提取自 Gutenprint 5.3.3 官方公开机型 XML（GPL-2.0+）。
 * 仅使用「型号名称 / 厂商 / 驱动家族 / IEEE1284 设备描述」等事实性数据，
 * 不含其 GPL 代码；上线前请保留本出处说明并做合规评估。
 *
 * 目录覆盖 3566 条机型记录，但「收录」不等于「已验证」，兼容等级由 [levelOf] 如实标注。
 */
data class CatalogEntry(
    val family: String,
    val manufacturer: String,
    val name: String,
    val driver: String,
    val model: String,
    val deviceId: String = "",
    val experimental: Boolean = false,
) {
    val driverFamily: DriverFamily? get() = FAMILY_MAP[family]

    /** IEEE1284 CMD 字段中的协议关键字（如 PCL5、ESCPL2、BJL、DPL）。 */
    val commandHints: List<String> get() {
        val cmd = deviceId.split(';').firstOrNull { it.startsWith("CMD:", ignoreCase = true) }
            ?: return emptyList()
        return cmd.removePrefix("CMD:").split(',').map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }
    }

    /** 去掉厂商前缀后的型号名，如 "Canon PIXMA MG2500 series" → "PIXMA MG2500 series"。 */
    val modelName: String get() =
        if (manufacturer.isNotBlank() && name.startsWith(manufacturer, ignoreCase = true)) {
            name.removePrefix(manufacturer).trim().removePrefix("PIXMA").trim()
        } else name

    companion object {
        val FAMILY_MAP: Map<String, DriverFamily> = mapOf(
            "canon" to DriverFamily.CANON_BJL,
            "pcl" to DriverFamily.PCL,
            "escp2" to DriverFamily.ESC_P2,
            "dpl" to DriverFamily.DPL,
            "dyesub" to DriverFamily.DYESUB,
            "lexmark" to DriverFamily.LEXMARK,
            "ps" to DriverFamily.POSTSCRIPT,
            "raw" to DriverFamily.PDF_DIRECT,
        )
    }
}

class PrinterCatalog private constructor(
    val entries: List<CatalogEntry>,
) {
    private val byFamily: Map<String, List<CatalogEntry>> = entries.groupBy { it.family }
    private val byNormalizedName: Map<String, CatalogEntry> =
        entries.associateBy { normalize(it.name) }

    /** 按家族统计，供诊断页分组展示。 */
    val familySummaries: List<FamilySummary> = FAMILY_ORDER
        .mapNotNull { family ->
            val items = byFamily[family]
            if (items.isNullOrEmpty()) null else FamilySummary(
                family = family,
                driverFamily = CatalogEntry.FAMILY_MAP[family],
                count = items.size,
                manufacturers = items.map { it.manufacturer }.distinct().size,
            )
        }

    val totalModels: Int get() = entries.size

    fun entriesOf(family: String): List<CatalogEntry> = byFamily[family].orEmpty()

    fun entriesOf(family: DriverFamily): List<CatalogEntry> =
        entries.filter { it.driverFamily == family }

    /** 搜索型号、厂商、驱动名或 IEEE1284 描述。 */
    fun search(keyword: String, limit: Int = 120): List<CatalogEntry> {
        val q = keyword.trim()
        if (q.isEmpty()) return entries.take(limit)
        val nq = normalize(q)
        return entries.asSequence()
            .filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.manufacturer.contains(q, ignoreCase = true) ||
                    it.driver.contains(q, ignoreCase = true) ||
                    normalize(it.name).contains(nq) ||
                    (nq.length >= 4 && it.deviceId.contains(q, ignoreCase = true))
            }
            .take(limit)
            .toList()
    }

    /**
     * 依据 USB 产品名 / 厂商名匹配机型库中最接近的条目。
     * 只做保守匹配，避免把不同型号误判为精确命中。
     */
    fun matchUsbProduct(product: String, manufacturer: String): CatalogEntry? {
        val p = normalize(product)
        val m = normalize(manufacturer)
        if (p.length < 3) return null
        val exact = byNormalizedName[p] ?: byNormalizedName[m + p]
        if (exact != null) return exact

        // 型号 token 匹配：如 "MG2500"、"HL-1118"、"TM-T20"、"XP-240"
        val token = MODEL_TOKEN.find(product)?.value?.let { normalize(it) }
        if (token != null && token.length >= 4) {
            entries.firstOrNull { normalize(it.name).contains(token) }?.let { return it }
        }

        // 名称包含匹配（至少 5 个有效字符），按长度最接近优先
        val candidates = entries.asSequence().filter { entry ->
            val ne = normalize(entry.name)
            (ne.contains(p) || p.contains(ne)) && minOf(ne.length, p.length) >= 5
        }.toList()
        return candidates.minByOrNull { kotlin.math.abs(normalize(it.name).length - p.length) }
    }

    /** 依据 IEEE1284 CMD 字段推断驱动家族，用于 USB 描述符信息不足时兜底。 */
    fun familyFromCommandHints(deviceId: String?): DriverFamily? {
        if (deviceId.isNullOrBlank()) return null
        val cmds = deviceId.split(';').firstOrNull { it.startsWith("CMD:", ignoreCase = true) }
            ?.removePrefix("CMD:").orEmpty().uppercase()
        return when {
            "DPL" in cmds -> DriverFamily.DPL
            "ESCPL2" in cmds || "ESCPR7" in cmds || "ESC/P2" in cmds -> DriverFamily.ESC_P2
            "PCL5" in cmds || "PCLXL" in cmds || "PCL4" in cmds -> DriverFamily.PCL
            "BJL" in cmds || "BJRaster" in cmds -> DriverFamily.CANON_BJL
            "ESCPOS" in cmds || "ESC/POS" in cmds -> DriverFamily.ESC_POS
            "PDF" in cmds -> DriverFamily.PDF_DIRECT
            else -> null
        }
    }

    /**
     * 如实标注兼容等级：仅 MG2500 为真机验证；
     * Canon BJL 为私有家族，只有与 MG2400 同能力表（model 8002400）的机型才标同系列相近，
     * 其余 Canon 机型标「机型库收录」，不冒充已支持。
     */
    fun levelOf(entry: CatalogEntry): CompatibleLevel = when {
        entry.driverFamily == DriverFamily.CANON_BJL -> when {
            entry.name.contains("MG2500", ignoreCase = true) -> CompatibleLevel.VERIFIED
            entry.model == "8002400" || CANON_MG_FAMILY.containsMatchIn(entry.name) -> CompatibleLevel.FAMILY
            else -> CompatibleLevel.CATALOG
        }
        entry.driverFamily?.encoderAvailable == true -> CompatibleLevel.STANDARD
        else -> CompatibleLevel.CATALOG
    }

    fun levelOf(family: DriverFamily): CompatibleLevel = when (family) {
        DriverFamily.CANON_BJL -> CompatibleLevel.FAMILY
        DriverFamily.PCL, DriverFamily.ESC_POS, DriverFamily.ESC_P2,
        DriverFamily.DPL, DriverFamily.PDF_DIRECT -> CompatibleLevel.STANDARD
        DriverFamily.DYESUB, DriverFamily.LEXMARK, DriverFamily.POSTSCRIPT -> CompatibleLevel.CATALOG
    }

    /** 该家族对应的主协议（PDF_DIRECT 统一使用 PDF 直发驱动）。 */
    fun protocolOf(family: DriverFamily): PrinterProtocol = when (family) {
        DriverFamily.PDF_DIRECT -> PrinterProtocol.PDF
        else -> family.protocol
    }

    data class FamilySummary(
        val family: String,
        val driverFamily: DriverFamily?,
        val count: Int,
        val manufacturers: Int,
    )

    companion object {
        private val FAMILY_ORDER = listOf(
            "canon", "pcl", "escp2", "dyesub", "dpl", "lexmark", "ps", "raw",
        )
        private val MODEL_TOKEN = Regex("[A-Z]{1,4}[- ]?[0-9]{3,5}[A-Z0-9]*", RegexOption.IGNORE_CASE)
        private val CANON_MG_FAMILY = Regex("MG2[4-9][0-9]{2}", RegexOption.IGNORE_CASE)
        private const val ASSET_PATH = "gutenprint_catalog.tsv"

        fun fromAssets(assets: AssetManager): PrinterCatalog =
            fromLines(assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).useLines { it.toList() })

        /** 纯函数解析，便于单元测试。 */
        fun fromLines(lines: List<String>): PrinterCatalog {
            val entries = ArrayList<CatalogEntry>(3600)
            for (line in lines) {
                if (line.isBlank() || line.startsWith("#")) continue
                val f = line.split('\t')
                if (f.size < 5) continue
                entries.add(
                    CatalogEntry(
                        family = f[0],
                        manufacturer = f[1],
                        name = f[2],
                        driver = f[3],
                        model = f[4],
                        deviceId = f.getOrNull(5).orEmpty(),
                        experimental = f.getOrNull(6) == "E",
                    ),
                )
            }
            return PrinterCatalog(entries)
        }

        fun normalize(s: String): String = s.lowercase().replace(Regex("[^a-z0-9]"), "")
    }
}
