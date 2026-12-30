@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.chatai.app.ui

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
        }.getOrNull().orEmpty().ifBlank { "未知" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        SubpageTopBar(title = "设置", onBack = onBack)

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
            SettingsSection("主题与外观") {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Text(
                        "主题模式",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    val modes = listOf("跟随系统" to "system", "浅色" to "light", "深色" to "dark")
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
                            "主题色",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (settings.dynamicColor) {
                            Text(
                                "已启用动态取色",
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
                                    contentDescription = "自定义主题色",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    AppIcons.Check,
                                    contentDescription = "自定义主题色",
                                    tint = if (currentColor.luminance() > 0.5f) Color.Black else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "点击色块即时生效，也可以点最后一个圆形输入自定义色值。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SectionDivider()
                    SettingsSwitchRow(
                        title = "系统动态取色",
                        subtitle = "使用系统壁纸提取的配色（Android 12 及以上）",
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
                            "字体大小",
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
                        "预览：你好，我是 ChatAI，很高兴认识你。",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                    )
                    Text(
                        "消息正文的字号会随此设置缩放。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SectionDivider()

                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Text(
                        "背景",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BackgroundChoice(
                            label = "纯白默认",
                            selected = settings.bgMode != "custom",
                            onClick = { state.clearBackground() },
                            modifier = Modifier.weight(1f)
                        )
                        BackgroundChoice(
                            label = "自定义图片",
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
                            ) { Text("更换图片") }
                            TextButton(onClick = { state.clearBackground() }) { Text("恢复纯白") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "自定义背景会加一层半透明遮罩，保证消息清晰可读。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SectionDivider()

                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "生成动画",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "模型生成文字、思考与搜索时显示的动画样式",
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
                                        option.label,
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
                        GenAnimOptions.firstOrNull { it.id == settings.generationAnim }?.desc.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "动画速度",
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
            }

            // ---------- 对话 ----------
            SettingsSection("对话") {
                SettingsSwitchRow(
                    title = "自动压缩长对话",
                    subtitle = "上下文超过模型窗口约 60% 时，自动把较早消息摘要成一段文字，省 Token 也不丢关键信息",
                    checked = settings.autoCompress,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(autoCompress = on) }
                        state.toast(if (on) "已开启自动压缩" else "已关闭自动压缩")
                    }
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = "自动记忆",
                    subtitle = "每轮回答后自动提取关于你的长期信息；记忆会在对话时提供给模型",
                    checked = settings.autoMemory,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(autoMemory = on) }
                        state.toast(if (on) "已开启自动记忆" else "已关闭自动记忆")
                    }
                )
                SectionDivider()
                SettingsClickRow(
                    icon = AppIcons.Bookmark,
                    title = "记忆管理",
                    subtitle = "${state.memories.size} 条记忆 · 可查看、添加、编辑、删除",
                    onClick = onOpenMemory
                )
            }

            // ---------- 数据 ----------
            SettingsSection("数据") {
                SettingsClickRow(
                    icon = AppIcons.Delete,
                    title = "清空所有对话",
                    subtitle = "${state.conversations.size} 个历史对话（不影响模型与记忆）",
                    onClick = { confirmAction = DataAction.ClearConversations }
                )
                SectionDivider()
                SettingsClickRow(
                    icon = AppIcons.Palette,
                    title = "恢复默认外观",
                    subtitle = "重置主题模式、主题色、字体、背景与生成动画",
                    onClick = { confirmAction = DataAction.ResetAppearance }
                )
                SectionDivider()
                SettingsClickRow(
                    icon = AppIcons.Delete,
                    title = "清除全部数据",
                    subtitle = "删除所有模型、对话、记忆与设置",
                    tint = MaterialTheme.colorScheme.error,
                    onClick = { confirmAction = DataAction.WipeAll }
                )
            }

            // ---------- 开发人员选项 ----------
            SettingsSection("开发人员选项") {
                SettingsSwitchRow(
                    title = "显示 AI 搜索了什么",
                    subtitle = "在聊天中显示搜索过程、关键词、参考网页与是否打开网页；关闭后隐藏这些提示",
                    checked = settings.showSearchInfo,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(showSearchInfo = on) }
                        state.toast(if (on) "已开启搜索详情显示" else "已关闭搜索详情显示")
                    }
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = "记录诊断日志",
                    subtitle = "记录联网搜索、网页抓取与接口错误，便于排查问题；日志只保存在本机，不含 API Key",
                    checked = settings.devLogging,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(devLogging = on) }
                        state.toast(if (on) "已开启诊断日志" else "已关闭诊断日志")
                    }
                )
                SectionDivider()
                SettingsClickRow(
                    icon = AppIcons.Download,
                    title = "导出日志",
                    subtitle = "查看、分享或保存诊断日志，排查搜索与接口问题",
                    onClick = { logSheetOpen = true }
                )
            }

            // ---------- 关于 ----------
            SettingsSection("关于") {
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
                                "版本 $versionName",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "一个完全由你掌控的 AI 对话客户端。填入任意 OpenAI 兼容接口的地址、密钥与模型 ID 即可对话。\n\n所有模型配置、历史记录与记忆只保存在本机，请求仅发往你填写的接口地址。",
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
            title = "清空所有对话？",
            text = "将删除全部 ${state.conversations.size} 个历史对话，此操作无法撤销。",
            confirmText = "清空",
            destructive = true,
            onConfirm = {
                state.clearAllConversations()
                confirmAction = null
                state.toast("已清空所有对话")
            },
            onDismiss = { confirmAction = null }
        )
        DataAction.ResetAppearance -> ConfirmDialog(
            title = "恢复默认外观？",
            text = "主题模式、主题色、字体大小、背景图片与生成动画都会恢复为默认值。",
            confirmText = "恢复",
            onConfirm = {
                state.resetSettingsOnly()
                confirmAction = null
                state.toast("已恢复默认外观")
            },
            onDismiss = { confirmAction = null }
        )
        DataAction.WipeAll -> ConfirmDialog(
            title = "清除全部数据？",
            text = "所有模型配置（含 API Key）、历史对话、记忆和设置都会被永久删除，无法恢复。",
            confirmText = "全部清除",
            destructive = true,
            onConfirm = {
                state.resetEverything()
                confirmAction = null
                state.toast("已清除全部数据")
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
                contentDescription = "已选择",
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
            Image(bitmap = bmp, contentDescription = "背景预览", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text("背景预览", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        title = { Text("自定义主题色", style = MaterialTheme.typography.titleLarge) },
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
                        label = { Text("十六进制色值") },
                        placeholder = { Text("#5B5BD6") },
                        singleLine = true,
                        isError = value.isNotEmpty() && !valid,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "输入 6 位十六进制颜色，例如 #5B5BD6、#D95B43",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm("#$normalized") },
                enabled = valid
            ) { Text("应用", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        SubpageTopBar(title = "记忆管理", onBack = onBack) {
            AppIconButton(
                icon = AppIcons.Add,
                contentDescription = "添加记忆",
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
                        "自动记忆",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "回答结束后自动记录你的长期信息",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.settings.autoMemory,
                    onCheckedChange = { on ->
                        state.updateSettings { it.copy(autoMemory = on) }
                        state.toast(if (on) "已开启自动记忆" else "已关闭自动记忆")
                    }
                )
            }

            Text(
                "记忆会在每次对话时一起提供给模型，让回答更贴合你。最多保留 150 条，可随时增删改。",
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
                    Text("还没有记忆", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "聊天时会自动记录你的偏好与信息，\n也可以点击右上角手动添加。",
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
                    Text("清空全部记忆", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (addOpen) {
        InputDialog(
            title = "添加记忆",
            label = "例如：我住在杭州，使用一台安卓手机",
            initial = "",
            confirmText = "添加",
            singleLine = false,
            minLines = 3,
            onConfirm = {
                state.addMemory(it)
                state.toast("已添加记忆")
                addOpen = false
            },
            onDismiss = { addOpen = false }
        )
    }
    editTarget?.let { item ->
        InputDialog(
            title = "编辑记忆",
            label = "记忆内容",
            initial = item.content,
            confirmText = "保存",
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
            title = "删除这条记忆？",
            text = "删除后模型将不再知道这条信息。",
            confirmText = "删除",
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
            title = "清空全部记忆？",
            text = "共 ${state.memories.size} 条记忆将被永久删除。",
            confirmText = "清空",
            destructive = true,
            onConfirm = {
                state.clearMemories()
                clearConfirm = false
                state.toast("已清空记忆")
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
                    color = if (item.source == "自动") MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = item.source,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.source == "自动") MaterialTheme.colorScheme.onTertiaryContainer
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
                    contentDescription = "编辑记忆",
                    onClick = onEdit,
                    size = 34.dp,
                    iconSize = 16.dp,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppIconButton(
                    icon = AppIcons.Delete,
                    contentDescription = "删除记忆",
                    onClick = onDelete,
                    size = 34.dp,
                    iconSize = 16.dp,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
