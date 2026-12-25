package com.zoro.mobileprinter.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.zoro.mobileprinter.core.i18n.AppLanguage

private val SettingsBg = Color(0xFFF4F8F7)
private val SettingsGreen = Color(0xFF1F9D6B)
private val SettingsInk = Color(0xFF132A24)
private val SettingsMuted = Color(0xFF6B817A)
private val SettingsWhite = Color(0xFFFFFFFF)
private val SettingsLine = Color(0xFFE8EFED)
private val SettingsSoft = Color(0xFFEAF6F0)

/** 独立的设置页：语言、颜色、份数与打印预览开关，偏好即时持久化。 */
@Composable
fun SettingsPage(
    monochrome: Boolean,
    copies: Int,
    printPreview: Boolean,
    languageTag: String,
    onMonochromeChange: (Boolean) -> Unit,
    onCopiesChange: (Int) -> Unit,
    onPrintPreviewChange: (Boolean) -> Unit,
    onLanguageChange: (String) -> Unit,
    onBack: () -> Unit,
) {
    var showLanguagePicker by remember { mutableStateOf(false) }
    val currentLanguage = AppLanguage.fromTag(languageTag)

    Column(
        Modifier
            .fillMaxSize()
            .background(SettingsBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.settings_title), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = SettingsInk)
        }

        Spacer(Modifier.height(22.dp))
        Text(stringResource(R.string.settings_general), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SettingsMuted)
        Spacer(Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = SettingsWhite),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { showLanguagePicker = true }
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFE6F0FF)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = Color(0xFF3B82C4), modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_language), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = SettingsInk)
                    Text(stringResource(R.string.settings_language_hint), fontSize = 12.sp, color = SettingsMuted)
                }
                Spacer(Modifier.width(8.dp))
                Text(currentLanguage.displayName, fontSize = 14.sp, color = SettingsMuted)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = SettingsMuted, modifier = Modifier.size(18.dp))
            }
        }

        Spacer(Modifier.height(22.dp))
        Text(stringResource(R.string.settings_print_options), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SettingsMuted)
        Spacer(Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = SettingsWhite),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text(stringResource(R.string.web_color), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = SettingsMuted)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsChoiceChip(stringResource(R.string.web_mono), monochrome, Modifier.weight(1f)) { onMonochromeChange(true) }
                    SettingsChoiceChip(stringResource(R.string.web_colored), !monochrome, Modifier.weight(1f)) { onMonochromeChange(false) }
                }
                Spacer(Modifier.height(18.dp))
                Text(stringResource(R.string.settings_copies), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = SettingsMuted)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(1, 2, 3).forEach { n ->
                        SettingsChoiceChip(stringResource(R.string.settings_copies_n, n), copies == n, Modifier.weight(1f)) { onCopiesChange(n) }
                    }
                }
                Spacer(Modifier.height(18.dp))
                // 打印预览行加浅浅色块，与上方选项区分开，视觉更柔和
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SettingsSoft)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.settings_preview),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = SettingsInk,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = printPreview,
                        onCheckedChange = onPrintPreviewChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SettingsWhite,
                            checkedTrackColor = SettingsGreen,
                            uncheckedThumbColor = SettingsWhite,
                            uncheckedTrackColor = Color(0xFFCFDCD7),
                        ),
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showLanguagePicker) {
        AlertDialog(
            onDismissRequest = { showLanguagePicker = false },
            title = { Text(stringResource(R.string.settings_language), fontWeight = FontWeight.Bold, color = SettingsInk, fontSize = 20.sp) },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    AppLanguage.entries.forEach { lang ->
                        val selected = lang == currentLanguage
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) SettingsSoft else Color.Transparent)
                                .clickable {
                                    showLanguagePicker = false
                                    if (lang != currentLanguage) onLanguageChange(lang.tag)
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(lang.displayName, fontSize = 15.sp, color = SettingsInk, modifier = Modifier.weight(1f))
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = SettingsGreen, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguagePicker = false }) {
                    Text(stringResource(R.string.close), color = SettingsGreen)
                }
            },
        )
    }
}

@Composable
private fun SettingsChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) SettingsGreen else SettingsLine)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (selected) SettingsWhite else SettingsInk)
    }
}
