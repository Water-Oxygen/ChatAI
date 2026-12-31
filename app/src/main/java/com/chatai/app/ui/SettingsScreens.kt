@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.chatai.app.ui

import com.chatai.app.util.tr
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chatai.app.AppState
import com.chatai.app.data.MemoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import android.graphics.BitmapFactory

@Composable
fun SettingsPage(
    state: AppState,
    onBack: () -> Unit,
    onOpenMemory: () -> Unit
) {
    var confirmAction by remember { mutableStateOf<DataAction?>(null) }
    var customColorOpen by remember { mutableStateOf(false) }
    var logSheetOpen by remember { mutableStateOf(false) }

    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) state.pickBackground(uri)
    }

    val settings = state.settings
    val context = LocalContext.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { tr("common.unknown") }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        SubpageTopBar(title = tr("drawer.settings"), onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ---------- 主题与外观 ----------
            SettingsSection(tr("settings.section_appearance")) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Text(
                        tr("settings.theme_mode"),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    val modes = listOf(tr("settings.theme_system") to "system", tr("settings.theme_light") to "light", tr("settings.theme_dark") to "dark")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modes.forEachIndexed { index, (label, mode) ->
                            SegmentedButton(
                                selected = settings.themeMode == mode,
                                onClick = { state.updateSettings { it.copy(themeMode = mode) } },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                                label = { Text(label, maxLines = 1) }
                            )
                        }
                    }
                }

                SectionDivider()

                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr("settings.theme_color"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (settings.dynamicColor) {
                            Text(
                                tr("settings.dynamic_on"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val currentColor = Color(settings.themeColor)
                    val isPreset = ThemePresets.any { it.second == settings.themeColor }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ThemePresets.forEach { (name, value) ->
                            ColorDot(
                                color = Color(value),
                                selected = !settings.dynamicColor && settings.themeColor == value,
                                onClick = {
                                    state.updateSettings { it.copy(themeColor = value, dynamicColor = false) }
                                }
                            )
                        }
                        // 自定义颜色
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (!isPreset) currentColor else MaterialTheme.colorScheme.surfaceContainerHighest)
                                .border(
                                    width = 2.dp,
                                    color = if (!settings.dynamicColor && !isPreset) MaterialTheme.colorScheme.primary
                                    else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { customColorOpen = true },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isPreset) {
                                Icon(
                                    AppIcons.Palette,
                                    contentDescription = tr("settings.custom_color_title"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    AppIcons.Check,
                                    contentDescription = tr("settings.custom_color_title"),
                                    tint = if (currentColor.luminance() > 0.5f) Color.Black else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("settings.color_hint"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SectionDivider()
                    SettingsSwitchRow(
                        title = tr("settings.dynamic_title"),
                        subtitle = tr("settings.dynamic_sub"),
                        checked = settings.dynamicColor,
                        onCheckedChange = { on ->
                            state.updateSettings { it.copy(dynamicColor = on) }
                        }
                    )
                }

                SectionDivider()

                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr("settings.font_size"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${(settings.fontScale * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.fontScale,
                        onValueChange = { v ->
                            val rounded = (Math.round(v * 20f) / 20f)
                            state.updateSettings { it.copy(fontScale = rounded) }
                        },
                        valueRange = 0.85f..1.25f,
                        steps = 7,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                    Text(
                        tr("settings.font_preview"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                    )
                    Text(
                        tr("settings.font_hint"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SectionDivider()

                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Text(
                        tr("settings.background"),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BackgroundChoice(
                            label = tr("settings.bg_plain"),
                            selected = settings.bgMode != "custom",
                            onClick = { state.clearBackground() },
                            modifier = Modifier.weight(1f)
                        )
                        BackgroundChoice(
                            label = tr("settings.bg_custom"),
                            selected = settings.bgMode == "custom",
                            onClick = {
                                bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (settings.bgMode == "custom" && settings.bgImage.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        LocalFileImage(
                            path = settings.bgImage,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .clip(RoundedCornerShape(18.dp))
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                shape = RoundedCornerShape(50)
                            ) { Text(tr("settings.change_image")) }
                            TextButton(onClick = { state.clearBackground() }) { Text(tr("settings.restore_plain")) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("settings.bg_hint"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SectionDivider()

                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("settings.gen_anim"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                tr("settings.gen_anim_sub"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            GenerationAnimation(
                                styleId = settings.generationAnim,
                                speed = settings.generationAnimSpeed,
                                size = 24.dp
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GenAnimOptions.forEach { option ->
                            val selected = settings.generationAnim == option.id
                            val interaction = remember(option.id) { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable(interactionSource = interaction, indication = null) {
                                        state.updateSettings { it.copy(generationAnim = option.id) }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GenerationAnimation(
                                        styleId = option.id,
                                        speed = settings.generationAnimSpeed,
                                        size = 16.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        tr(option.label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        GenAnimOptions.firstOrNull { it.id == settings.generationAnim }?.desc?.let { tr(it) }.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr("settings.anim_speed"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${String.format(java.util.Locale.CHINA, "%.1f", settings.generationAnimSpeed)}×",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.generationAnimSpeed,
                        onValueChange = { v ->
                            val rounded = (Math.round(v * 10f) / 10f)
                            state.updateSettings { it.copy(generationAnimSpeed = rounded) }
                        },
                        valueRange = 0.6f..1.6f,
                        steps = 4,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }

                SectionDivider()

                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Text(
                        tr("settings.text_anim"),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        tr("settings.text_anim_sub"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextAnimOptions.forEach { option ->
                            val selected = option.id in settings.textAnims
                            val interaction = remember(option.id) { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable(interactionSource = interaction, indication = null) {
                                        state.updateSettings { s ->
                                            val next = if (option.id in s.textAnims) {
                                                s.textAnims - option.id
                                            } else {
                                                s.textAnims + option.id
                                            }
                                            s.copy(textAnims = next)
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (selected) {
                                        Icon(
                                            AppIcons.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        tr(option.label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (settings.textAnims.isEmpty()) tr("settings.text_anim_none")
                        else tr("settings.text_anim_hint"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr("settings.text_anim_amplitude"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${String.format(java.util.Locale.CHINA, "%.1f", settings.textAnimAmplitude)}×",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.textAnimAmplitude,
                        onValueChange = { v ->
                            val rounded = (Math.round(v * 10f) / 10f)
                            state.updateSettings { it.copy(textAnimAmplitude = rounded) }
                        },
                        valueRange = 0.2f..2.0f,
                        steps = 17,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr("settings.text_anim_speed"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${String.format(java.util.Locale.CHINA, "%.1f", settings.textAnimSpeed)}×",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.textAnimSpeed,
                        onValueChange = { v ->
                            val rounded = (Math.round(v * 10f) / 10f)
                            state.updateSettings { it.copy(textAnimSpeed = rounded) }
                        },
                        valueRange = 0.4f..2.0f,
                        steps = 15,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }

            // ---------- 语言 ----------
            SettingsSection(tr("settings.section_language")) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    val langs = listOf(
                        tr("settings.lang_system") to "system",
                        tr("settings.lang_zh") to "zh",
                        "English" to "en"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        langs.forEachIndexed { index, (label, code) ->
                            SegmentedButton(
                                selected = settings.language == code,
                                onClick = { state.updateSettings { it.copy(language = code) } },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = langs.size),
                                label = { Text(label, maxLines = 1) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("settings.lang_note"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---------- 对话 ----------
            SettingsSection(tr("settings.section_chat")) {
                SettingsSwitchRow(
                    title = tr("settings.auto_compress"),
                    subtitle = tr("settings.auto_compress_sub"),
                    checked = settings.autoCompress,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(autoCompress = on) }
                        state.toast(if (on) tr("toast.auto_compress_on") else tr("toast.auto_compress_off"))
                    }
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = tr("settings.auto_memory"),
                    subtitle = tr("settings.auto_memory_sub"),
                    checked = settings.autoMemory,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(autoMemory = on) }
                        state.toast(if (on) tr("toast.auto_memory_on") else tr("toast.auto_memory_off"))
                    }
                )
                SectionDivider()
                SettingsClickRow(
                    icon = AppIcons.Bookmark,
                    title = tr("overlay.memory_title"),
                    subtitle = tr("settings.memory_sub", state.memories.size),
                    onClick = onOpenMemory
                )
            }

            // ---------- 数据 ----------
            SettingsSection(tr("settings.section_data")) {
                SettingsClickRow(
                    icon = AppIcons.Delete,
                    title = tr("settings.clear_chats"),
                    subtitle = tr("settings.clear_chats_sub", state.conversations.size),
                    onClick = { confirmAction = DataAction.ClearConversations }
                )
                SectionDivider()
                SettingsClickRow(
                    icon = AppIcons.Palette,
                    title = tr("settings.reset_appearance"),
                    subtitle = tr("settings.reset_appearance_sub"),
                    onClick = { confirmAction = DataAction.ResetAppearance }
                )
                SectionDivider()
                SettingsClickRow(
                    icon = AppIcons.Delete,
                    title = tr("settings.wipe_all"),
                    subtitle = tr("settings.wipe_all_sub"),
                    tint = MaterialTheme.colorScheme.error,
                    onClick = { confirmAction = DataAction.WipeAll }
                )
            }

            // ---------- 开发人员选项 ----------
            SettingsSection(tr("settings.section_dev")) {
                SettingsSwitchRow(
                    title = tr("settings.show_search_info"),
                    subtitle = tr("settings.show_search_info_sub"),
                    checked = settings.showSearchInfo,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(showSearchInfo = on) }
                        state.toast(if (on) tr("toast.search_info_on") else tr("toast.search_info_off"))
                    }
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = tr("settings.show_search_progress"),
                    subtitle = tr("settings.show_search_progress_sub"),
                    checked = settings.showSearchProgress,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(showSearchProgress = on) }
                        state.toast(if (on) tr("toast.search_progress_on") else tr("toast.search_progress_off"))
                    }
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = tr("settings.dev_logging"),
                    subtitle = tr("settings.dev_logging_sub"),
                    checked = settings.devLogging,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(devLogging = on) }
                        state.toast(if (on) tr("toast.diag_on") else tr("toast.diag_off"))
                    }
                )
                SectionDivider()
                SettingsClickRow(
                    icon = AppIcons.Download,
                    title = tr("settings.export_log"),
                    subtitle = tr("settings.export_log_sub"),
                    onClick = { logSheetOpen = true }
                )
            }

            // ---------- 关于 ----------
            SettingsSection(tr("settings.section_about")) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                AppIcons.Sparkle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                "ChatAI",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                tr("settings.version", versionName),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        tr("settings.about_text"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    // 数据操作确认
    when (confirmAction) {
        DataAction.ClearConversations -> ConfirmDialog(
            title = tr("settings.clear_chats_title"),
            text = tr("settings.clear_chats_text", state.conversations.size),
            confirmText = tr("overlay.clear_confirm_btn"),
            destructive = true,
            onConfirm = {
                state.clearAllConversations()
                confirmAction = null
                state.toast(tr("toast.chats_cleared"))
            },
            onDismiss = { confirmAction = null }
        )
        DataAction.ResetAppearance -> ConfirmDialog(
            title = tr("settings.reset_appearance_title"),
            text = tr("settings.reset_appearance_text"),
            confirmText = tr("settings.reset_appearance_btn"),
            onConfirm = {
                state.resetSettingsOnly()
                confirmAction = null
                state.toast(tr("toast.appearance_reset"))
            },
            onDismiss = { confirmAction = null }
        )
        DataAction.WipeAll -> ConfirmDialog(
            title = tr("settings.wipe_title"),
            text = tr("settings.wipe_text"),
            confirmText = tr("settings.wipe_btn"),
            destructive = true,
            onConfirm = {
                state.resetEverything()
                confirmAction = null
                state.toast(tr("toast.wiped"))
                onBack()
            },
            onDismiss = { confirmAction = null }
        )
        null -> Unit
    }

    if (logSheetOpen) {
        DiagLogSheet(state = state, onDismiss = { logSheetOpen = false })
    }

    if (customColorOpen) {
        CustomColorDialog(
            initial = String.format("#%06X", 0xFFFFFF and state.settings.themeColor.toInt()),
            onConfirm = { hex ->
                val parsed = android.graphics.Color.parseColor(hex)
                val argb = 0xFF000000L or (parsed.toLong() and 0xFFFFFFL)
                state.updateSettings { it.copy(themeColor = argb, dynamicColor = false) }
                customColorOpen = false
            },
            onDismiss = { customColorOpen = false }
        )
    }
}

private enum class DataAction { ClearConversations, ResetAppearance, WipeAll }

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            content = content
        )
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsClickRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            AppIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.5.dp else 0.dp,
                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                shape = CircleShape
            )
            .padding(4.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                AppIcons.Check,
                contentDescription = tr("settings.selected"),
                tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun BackgroundChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LocalFileImage(path: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                BitmapFactory.decodeFile(path)?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bitmap = bmp, contentDescription = tr("settings.bg_preview"), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(tr("settings.bg_preview"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CustomColorDialog(initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var value by remember(initial) { mutableStateOf(initial) }
    val normalized = value.trim().removePrefix("#")
    val valid = normalized.length == 6 && normalized.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
    val parsedColor = if (valid) runCatching { Color(android.graphics.Color.parseColor("#$normalized")) }.getOrNull() else null

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(tr("settings.custom_color_title"), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(parsedColor ?: MaterialTheme.colorScheme.surfaceContainerHighest)
                    )
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = { Text(tr("settings.hex_label")) },
                        placeholder = { Text("#5B5BD6") },
                        singleLine = true,
                        isError = value.isNotEmpty() && !valid,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    tr("settings.hex_hint"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm("#$normalized") },
                enabled = valid
            ) { Text(tr("settings.apply"), fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("common.cancel"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
fun MemoryPage(state: AppState, onBack: () -> Unit) {
    var addOpen by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<MemoryItem?>(null) }
    var deleteTarget by remember { mutableStateOf<MemoryItem?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    val list = remember(state.memories) { state.memories.sortedByDescending { it.createdAt } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        SubpageTopBar(title = tr("memory.title"), onBack = onBack) {
            AppIconButton(
                icon = AppIcons.Add,
                contentDescription = tr("memory.add_title"),
                onClick = { addOpen = true }
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("settings.auto_memory"),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        tr("memory.auto_sub"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.settings.autoMemory,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(autoMemory = on) }
                        state.toast(if (on) tr("toast.auto_memory_on") else tr("toast.auto_memory_off"))
                    }
                )
            }

            Text(
                tr("memory.info"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp)
            )

            if (list.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            AppIcons.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(tr("memory.empty"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("memory.empty_hint"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                list.forEach { item ->
                    MemoryCard(
                        item = item,
                        onEdit = { editTarget = item },
                        onDelete = { deleteTarget = item }
                    )
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { clearConfirm = true },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(tr("memory.clear_all"), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (addOpen) {
        InputDialog(
            title = tr("memory.add_title"),
            label = tr("memory.add_label"),
            initial = "",
            confirmText = tr("memory.add_btn"),
            singleLine = false,
            minLines = 3,
            onConfirm = {
                state.addMemory(it)
                state.toast(tr("toast.memory_added"))
                addOpen = false
            },
            onDismiss = { addOpen = false }
        )
    }
    editTarget?.let { item ->
        InputDialog(
            title = tr("memory.edit_title"),
            label = tr("memory.edit_label"),
            initial = item.content,
            confirmText = tr("common.save"),
            singleLine = false,
            minLines = 3,
            onConfirm = {
                state.updateMemory(item.id, it)
                editTarget = null
            },
            onDismiss = { editTarget = null }
        )
    }
    deleteTarget?.let { item ->
        ConfirmDialog(
            title = tr("memory.delete_title"),
            text = tr("memory.delete_text"),
            confirmText = tr("common.delete"),
            destructive = true,
            onConfirm = {
                state.deleteMemory(item.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }
    if (clearConfirm) {
        ConfirmDialog(
            title = tr("memory.clear_title"),
            text = tr("memory.clear_text", state.memories.size),
            confirmText = tr("overlay.clear_confirm_btn"),
            destructive = true,
            onConfirm = {
                state.clearMemories()
                clearConfirm = false
                state.toast(tr("toast.memory_cleared"))
            },
            onDismiss = { clearConfirm = false }
        )
    }
}

@Composable
private fun MemoryCard(item: MemoryItem, onEdit: () -> Unit, onDelete: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
            Text(
                text = item.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 6.dp)
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (item.source == "自动") MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = tr(if (item.source == "自动") "memory.source_auto" else "memory.source_manual"),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.source == "自动") MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatTime(item.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                AppIconButton(
                    icon = AppIcons.Edit,
                    contentDescription = tr("memory.edit_title"),
                    onClick = onEdit,
                    size = 34.dp,
                    iconSize = 16.dp,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppIconButton(
                    icon = AppIcons.Delete,
                    contentDescription = tr("memory.cd_delete"),
                    onClick = onDelete,
                    size = 34.dp,
                    iconSize = 16.dp,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
