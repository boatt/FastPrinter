package com.zoro.mobileprinter.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zoro.mobileprinter.core.driver.CompatiblePrinters
import com.zoro.mobileprinter.core.driver.api.CompatibleLevel
import com.zoro.mobileprinter.core.driver.api.DriverResolution
import com.zoro.mobileprinter.core.driver.catalog.CatalogEntry
import com.zoro.mobileprinter.core.driver.catalog.PrinterCatalog

private val DiagBg = Color(0xFFF4F8F7)
private val DiagGreen = Color(0xFF1F9D6B)
private val DiagInk = Color(0xFF132A24)
private val DiagMuted = Color(0xFF6B817A)
private val DiagWhite = Color(0xFFFFFFFF)
private val DiagLine = Color(0xFFE8EFED)
private val DiagBlue = Color(0xFF3B82C4)
private val DiagAmber = Color(0xFFD98A2B)

/** 设备诊断二级页：顶部诊断状态，下方内置 Gutenprint 完整机型库检索与兼容清单。 */
@Composable
fun DiagnoseScreen(
    connected: Boolean,
    deviceName: String?,
    vendorId: Int?,
    productId: Int?,
    resolution: DriverResolution?,
    catalog: PrinterCatalog,
    onBack: () -> Unit,
    onRecheck: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val keyword = query.trim()
    val groups = remember(catalog) { CompatiblePrinters.fromCatalog(catalog) }

    val searchResults: List<CatalogEntry> = remember(keyword, catalog) {
        if (keyword.isEmpty()) emptyList() else catalog.search(keyword, limit = 120)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(DiagBg)
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "返回", onBack)
            Spacer(Modifier.width(12.dp))
            Text("设备诊断", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = DiagInk)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onRecheck) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = DiagGreen)
                Spacer(Modifier.width(4.dp))
                Text("重新检查", fontSize = 14.sp, color = DiagGreen)
            }
        }

        Spacer(Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = DiagWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (connected) DiagGreen else DiagAmber),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (connected) "打印机已连接" else "等待连接打印机",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DiagInk,
                    )
                }
                Spacer(Modifier.height(10.dp))
                diagLine("当前设备", deviceName ?: "未检测到 USB 打印机")
                if (vendorId != null && productId != null) {
                    diagLine("USB 标识", "VID 0x%04X · PID 0x%04X".format(vendorId, productId))
                }
                resolution?.let { r ->
                    diagLine("匹配驱动", r.family?.label ?: r.protocol.label)
                    diagLine("识别方式", r.confidence.label)
                    diagLine("兼容等级", r.compatibilityLevel.label)
                    Spacer(Modifier.height(6.dp))
                    Text(r.reason, fontSize = 12.sp, color = DiagMuted, lineHeight = 18.sp)
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("已兼容打印机", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DiagInk)
        Spacer(Modifier.height(4.dp))
        Text(
            "${groups.size} 类驱动 · 机型库收录 ${catalog.totalModels} 款",
            fontSize = 13.sp,
            color = DiagMuted,
        )
        Spacer(Modifier.height(12.dp))

        TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("搜索品牌或型号，如 MG2500 / LaserJet / XP-240", fontSize = 13.sp, color = DiagMuted) },
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DiagMuted, modifier = Modifier.size(18.dp)) },
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(DiagWhite),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = DiagWhite,
                unfocusedContainerColor = DiagWhite,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )

        Spacer(Modifier.height(12.dp))

        LazyColumn {
            if (keyword.isNotEmpty()) {
                if (searchResults.isEmpty()) {
                    item {
                        Text("机型库中没有找到「$keyword」", fontSize = 14.sp, color = DiagMuted, modifier = Modifier.padding(vertical = 20.dp))
                    }
                } else {
                    items(searchResults, key = { it.driver + it.name }) { entry ->
                        CatalogModelRow(entry, catalog.levelOf(entry))
                    }
                    item {
                        Text(
                            "最多显示 120 条结果，可输入更完整的型号缩小范围。",
                            fontSize = 12.sp,
                            color = DiagMuted,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                    }
                }
            } else {
                items(groups, key = { it.title }) { group ->
                    CompatibleGroupCard(group)
                    Spacer(Modifier.height(12.dp))
                }
                item {
                    Text(
                        "说明：机型数据取自 Gutenprint 公开机型库（GPL-2.0+），仅收录事实性型号信息。\n" +
                            "「真机已验证」= 已实际出纸；「标准协议通用」= 按公开标准实现，未逐台实测；" +
                            "「同系列相近」= 与已验证机型共用驱动家族；「机型库收录」= 驱动尚未开放或待验证。",
                        fontSize = 12.sp,
                        color = DiagMuted,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(bottom = 24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun diagLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = DiagMuted)
        Spacer(Modifier.width(12.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = DiagInk, modifier = Modifier.weight(1f))
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun CompatibleGroupCard(group: com.zoro.mobileprinter.core.driver.CompatiblePrinterGroup) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = DiagWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(group.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = DiagInk, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                LevelBadge("收录 ${group.catalogCount} 款", DiagBlue, Color(0xFFE6F0FF))
            }
            Spacer(Modifier.height(4.dp))
            Text(group.summary, fontSize = 12.sp, color = DiagMuted, lineHeight = 18.sp)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(DiagLine))
            group.models.forEach { model ->
                Spacer(Modifier.height(10.dp))
                CompatibleModelRow(model.name, model.level, model.note)
            }
            if (group.catalogCount > group.models.size) {
                Spacer(Modifier.height(8.dp))
                Text("搜索型号可查看本类全部 ${group.catalogCount} 款机型", fontSize = 11.sp, color = DiagMuted)
            }
        }
    }
}

@Composable
private fun CompatibleModelRow(name: String, level: CompatibleLevel, note: String = "") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(6.dp)
                .padding(top = 7.dp)
                .clip(CircleShape)
                .background(levelColor(level)),
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 14.sp, color = DiagInk, lineHeight = 20.sp)
            if (note.isNotBlank()) {
                Text(note, fontSize = 12.sp, color = DiagMuted, lineHeight = 17.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        LevelBadge(level.label, levelColor(level), levelBg(level))
    }
}

@Composable
private fun CatalogModelRow(entry: CatalogEntry, level: CompatibleLevel) {
    val subtitle = buildList {
        if (entry.manufacturer.isNotBlank()) add(entry.manufacturer)
        add(entry.driverFamily?.label ?: entry.family)
        if (entry.experimental) add("Gutenprint 标注实验性")
    }.joinToString(" · ")
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = DiagWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = DiagInk, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                LevelBadge(level.label, levelColor(level), levelBg(level))
            }
            Spacer(Modifier.height(3.dp))
            Text(subtitle, fontSize = 11.sp, color = DiagMuted)
        }
    }
}

private fun levelColor(level: CompatibleLevel): Color = when (level) {
    CompatibleLevel.VERIFIED -> DiagGreen
    CompatibleLevel.STANDARD -> DiagBlue
    CompatibleLevel.FAMILY -> DiagAmber
    CompatibleLevel.CATALOG -> DiagMuted
}

private fun levelBg(level: CompatibleLevel): Color = when (level) {
    CompatibleLevel.VERIFIED -> Color(0xFFE6F7F0)
    CompatibleLevel.STANDARD -> Color(0xFFE6F0FF)
    CompatibleLevel.FAMILY -> Color(0xFFFFEFD9)
    CompatibleLevel.CATALOG -> Color(0xFFEEF1F0)
}

@Composable
private fun LevelBadge(text: String, fg: Color, bg: Color) {
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
