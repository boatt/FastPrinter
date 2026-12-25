package com.zoro.mobileprinter.ui.screen

import androidx.annotation.StringRes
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zoro.mobileprinter.R
import com.zoro.mobileprinter.core.driver.CompatibleModel
import com.zoro.mobileprinter.core.driver.CompatiblePrinterGroup
import com.zoro.mobileprinter.core.driver.CompatiblePrinters
import com.zoro.mobileprinter.core.driver.api.CompatibleLevel
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.DriverResolution
import com.zoro.mobileprinter.core.driver.api.ResolutionConfidence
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

@StringRes
private fun familyLabel(family: DriverFamily?): Int = when (family) {
    DriverFamily.CANON_BJL -> R.string.family_canon_bjl
    DriverFamily.PCL -> R.string.family_pcl
    DriverFamily.ESC_POS -> R.string.family_esc_pos
    DriverFamily.ESC_P2 -> R.string.family_esc_p2
    DriverFamily.DPL -> R.string.family_dpl
    DriverFamily.PDF_DIRECT -> R.string.family_pdf_direct
    DriverFamily.DYESUB -> R.string.family_dyesub
    DriverFamily.LEXMARK -> R.string.family_lexmark
    DriverFamily.POSTSCRIPT -> R.string.family_postscript
    null -> R.string.family_unknown
}

@StringRes
private fun confidenceLabel(confidence: ResolutionConfidence): Int = when (confidence) {
    ResolutionConfidence.EXACT_VID_PID -> R.string.conf_exact
    ResolutionConfidence.DEVICE_ID -> R.string.conf_device_id
    ResolutionConfidence.USB_CLASS -> R.string.conf_usb_class
    ResolutionConfidence.VENDOR_HINT -> R.string.conf_vendor_hint
    ResolutionConfidence.FALLBACK -> R.string.conf_fallback
}

@StringRes
private fun levelLabel(level: CompatibleLevel): Int = when (level) {
    CompatibleLevel.VERIFIED -> R.string.diag_verified
    CompatibleLevel.STANDARD -> R.string.diag_standard
    CompatibleLevel.FAMILY -> R.string.diag_family
    CompatibleLevel.CATALOG -> R.string.diag_catalog_only
}

@Composable
private fun reasonText(resolution: DriverResolution): String {
    val args = resolution.reasonArgs.map { arg ->
        val family = runCatching { DriverFamily.valueOf(arg) }.getOrNull()
        if (family != null) stringResource(familyLabel(family)) else arg
    }
    val resId = when (resolution.reasonKey) {
        "diag_reason_exact" -> R.string.diag_reason_exact
        "diag_reason_catalog" -> R.string.diag_reason_catalog
        "diag_reason_catalog_locked" -> R.string.diag_reason_catalog_locked
        "diag_reason_hint" -> R.string.diag_reason_hint
        "diag_reason_usb_pcl" -> R.string.diag_reason_usb_pcl
        "diag_reason_usb_ps" -> R.string.diag_reason_usb_ps
        "diag_reason_usb_pdf" -> R.string.diag_reason_usb_pdf
        "diag_reason_usb_ipp" -> R.string.diag_reason_usb_ipp
        "diag_reason_canon_vendor" -> R.string.diag_reason_canon_vendor
        "diag_reason_escpos" -> R.string.diag_reason_escpos
        else -> R.string.diag_reason_fallback
    }
    return if (args.isEmpty()) stringResource(resId) else stringResource(resId, *args.toTypedArray())
}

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
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.diag_title), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = DiagInk)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onRecheck) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = DiagGreen)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.diag_recheck), fontSize = 14.sp, color = DiagGreen)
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
                        if (connected) stringResource(R.string.diag_printer_connected) else stringResource(R.string.diag_waiting),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DiagInk,
                    )
                }
                Spacer(Modifier.height(10.dp))
                diagLine(stringResource(R.string.diag_current), deviceName ?: stringResource(R.string.diag_none))
                if (vendorId != null && productId != null) {
                    diagLine(stringResource(R.string.diag_usb_id), "VID 0x%04X · PID 0x%04X".format(vendorId, productId))
                }
                resolution?.let { r ->
                    diagLine(stringResource(R.string.diag_match), stringResource(familyLabel(r.family)))
                    diagLine(stringResource(R.string.diag_detect), stringResource(confidenceLabel(r.confidence)))
                    diagLine(stringResource(R.string.diag_compat), stringResource(levelLabel(r.compatibilityLevel)))
                    Spacer(Modifier.height(6.dp))
                    Text(reasonText(r), fontSize = 12.sp, color = DiagMuted, lineHeight = 18.sp)
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.diag_catalog), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DiagInk)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.diag_groups, groups.size, catalog.totalModels),
            fontSize = 13.sp,
            color = DiagMuted,
        )
        Spacer(Modifier.height(12.dp))

        TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.diag_search), fontSize = 13.sp, color = DiagMuted) },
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
                        Text(stringResource(R.string.diag_no_result, keyword), fontSize = 14.sp, color = DiagMuted, modifier = Modifier.padding(vertical = 20.dp))
                    }
                } else {
                    items(searchResults, key = { it.driver + it.name }) { entry ->
                        CatalogModelRow(entry, catalog.levelOf(entry))
                    }
                    item {
                        Text(
                            stringResource(R.string.diag_max_results),
                            fontSize = 12.sp,
                            color = DiagMuted,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                    }
                }
            } else {
                items(groups, key = { it.titleRes }) { group ->
                    CompatibleGroupCard(group)
                    Spacer(Modifier.height(12.dp))
                }
                item {
                    Text(
                        stringResource(R.string.diag_license) + "\n" +
                            stringResource(R.string.diag_note1) +
                            stringResource(R.string.diag_note2),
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
private fun CompatibleGroupCard(group: CompatiblePrinterGroup) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = DiagWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(group.titleRes), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = DiagInk, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                LevelBadge(stringResource(R.string.diag_collected, group.catalogCount), DiagBlue, Color(0xFFE6F0FF))
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(group.summaryRes), fontSize = 12.sp, color = DiagMuted, lineHeight = 18.sp)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(DiagLine))
            group.models.forEach { model ->
                Spacer(Modifier.height(10.dp))
                CompatibleModelRow(model)
            }
            if (group.catalogCount > group.models.size) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.diag_search_more, group.catalogCount), fontSize = 11.sp, color = DiagMuted)
            }
        }
    }
}

@Composable
private fun CompatibleModelRow(model: CompatibleModel) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(6.dp)
                .padding(top = 7.dp)
                .clip(CircleShape)
                .background(levelColor(model.level)),
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(model.name, fontSize = 14.sp, color = DiagInk, lineHeight = 20.sp)
            if (model.noteRes != 0) {
                Text(stringResource(model.noteRes), fontSize = 12.sp, color = DiagMuted, lineHeight = 17.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        LevelBadge(stringResource(levelLabel(model.level)), levelColor(model.level), levelBg(model.level))
    }
}

@Composable
private fun CatalogModelRow(entry: CatalogEntry, level: CompatibleLevel) {
    val subtitle = buildList {
        if (entry.manufacturer.isNotBlank()) add(entry.manufacturer)
        add(stringResource(familyLabel(entry.driverFamily)))
        if (entry.experimental) add(stringResource(R.string.diag_experimental))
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
                LevelBadge(stringResource(levelLabel(level)), levelColor(level), levelBg(level))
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
