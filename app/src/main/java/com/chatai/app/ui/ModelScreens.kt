@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.chatai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chatai.app.AppState
import com.chatai.app.data.ModelProfile
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ModelsPage(
    state: AppState,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (ModelProfile) -> Unit
) {
    var deleteTarget by remember { mutableStateOf<ModelProfile?>(null) }
    val models = state.models

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        SubpageTopBar(title = "模型管理", onBack = onBack) {
            AppIconButton(
                icon = AppIcons.Add,
                contentDescription = "添加模型",
                onClick = onAdd
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        AppIcons.Sparkle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "模型完全由你定义，不预置任何模型。填入 Base URL、API Key 后获取模型列表，即可直接切换该接口下的任意模型。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            if (models.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            AppIcons.Sparkle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("还没有添加模型", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "添加你的第一个模型，开始对话。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = onAdd, shape = RoundedCornerShape(50)) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("添加模型")
                    }
                }
            } else {
                models.forEach { model ->
                    val active = model.id == state.currentModel?.id
                    ModelCard(
                        model = model,
                        active = active,
                        onSetCurrent = {
                            state.setCurrentModel(model.id)
                            state.toast("已切换到 ${model.name.ifBlank { model.modelId }}")
                        },
                        onEdit = { onEdit(model) },
                        onDelete = { deleteTarget = model }
                    )
                }
            }

            Text(
                "支持任何兼容 OpenAI /chat/completions 协议的服务，包括云端接口与本地部署的模型。\n模型配置与 API Key 仅保存在本机。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
    }

    deleteTarget?.let { model ->
        ConfirmDialog(
            title = "删除这个模型？",
            text = "「${model.name.ifBlank { model.modelId }}」的地址、密钥与设置将被永久删除。历史对话不受影响。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                state.deleteModel(model.id)
                deleteTarget = null
                state.toast("模型已删除")
            },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun ModelCard(
    model: ModelProfile,
    active: Boolean,
    onSetCurrent: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .clickable(interactionSource = interaction, indication = null) {
                if (!active) onSetCurrent()
            }
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 14.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModelAvatar(
                    name = model.name.ifBlank { model.modelId },
                    size = 44.dp,
                    active = active
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = model.name.ifBlank { model.modelId },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (active) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = "使用中",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = model.baseUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "模型 ID：${model.modelId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!active) {
                    TextButton(onClick = onSetCurrent) {
                        Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("设为当前")
                    }
                } else {
                    Text(
                        "当前对话使用此模型",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                AppIconButton(
                    icon = AppIcons.Edit,
                    contentDescription = "编辑模型",
                    onClick = onEdit,
                    size = 38.dp,
                    iconSize = 18.dp,
                    tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppIconButton(
                    icon = AppIcons.Delete,
                    contentDescription = "删除模型",
                    onClick = onDelete,
                    size = 38.dp,
                    iconSize = 18.dp,
                    tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ModelEditPage(
    state: AppState,
    profile: ModelProfile,
    isNew: Boolean,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDelete: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(profile.name) }
    var baseUrl by remember { mutableStateOf(profile.baseUrl) }
    var apiKey by remember { mutableStateOf(profile.apiKey) }
    var modelId by remember { mutableStateOf(profile.modelId) }
    var temperature by remember { mutableStateOf(profile.temperature) }
    var maxTokens by remember { mutableStateOf(if (profile.maxTokens > 0) profile.maxTokens.toString() else "") }
    var contextWindow by remember { mutableStateOf(if (profile.contextWindow > 0) profile.contextWindow.toString() else "") }
    var systemPrompt by remember { mutableStateOf(profile.systemPrompt) }
    var thinkingEnabled by remember { mutableStateOf(profile.thinkingEnabled) }
    var searchEnabled by remember { mutableStateOf(profile.searchEnabled) }
    var showKey by remember { mutableStateOf(false) }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var fetching by remember { mutableStateOf(false) }
    var fetchMessage by remember { mutableStateOf<String?>(null) }
    var fetchedModels by remember { mutableStateOf(state.cachedModelsFor(profile.baseUrl)) }

    fun buildDraft(requireModel: Boolean = true): ModelProfile? {
        val url = baseUrl.trim().trimEnd('/')
        val mid = modelId.trim()
        if (url.isBlank()) return null
        if (requireModel && mid.isBlank()) return null
        return profile.copy(
            name = name.trim().ifBlank { mid },
            baseUrl = url,
            apiKey = apiKey.trim(),
            modelId = mid,
            temperature = temperature,
            maxTokens = maxTokens.toIntOrNull() ?: 0,
            systemPrompt = systemPrompt,
            contextWindow = contextWindow.toIntOrNull() ?: 0,
            thinkingEnabled = thinkingEnabled,
            searchEnabled = searchEnabled
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        SubpageTopBar(title = if (isNew) "添加模型" else "编辑模型", onBack = onBack) {
            TextButton(
                onClick = {
                    val draft = buildDraft()
                    if (draft == null) {
                        state.toast("请填写 Base URL 与模型 ID")
                    } else {
                        state.saveModel(draft)
                        state.toast(if (isNew) "模型已添加" else "模型已保存")
                        onSaved()
                    }
                },
                enabled = baseUrl.isNotBlank() && modelId.isNotBlank()
            ) {
                Text("保存", fontWeight = FontWeight.SemiBold)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "接口信息",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("名称（备注）") },
                        placeholder = { Text("例如：我的 DeepSeek") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = {
                            baseUrl = it
                            fetchedModels = state.cachedModelsFor(it)
                            fetchMessage = null
                        },
                        label = { Text("Base URL") },
                        placeholder = { Text("https://api.example.com/v1") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        supportingText = { Text("需兼容 OpenAI 接口格式，通常以 /v1 结尾") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key") },
                        placeholder = { Text("sk-...") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showKey = !showKey }) {
                                Text(if (showKey) "隐藏" else "显示", style = MaterialTheme.typography.labelSmall)
                            }
                        },
                        supportingText = { Text("仅保存在本机；本地模型（如 Ollama）可留空") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text("模型 ID") },
                        placeholder = { Text("例如：deepseek-chat") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        supportingText = {
                            if (fetchedModels.isNotEmpty()) {
                                Text("已缓存该地址的 ${fetchedModels.size} 个模型，可直接点选切换")
                            } else {
                                Text("留空时可以先点下方「获取模型列表」再选择")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val draft = buildDraft(requireModel = false) ?: run {
                                    state.toast("请先填写 Base URL")
                                    return@OutlinedButton
                                }
                                fetching = true
                                fetchMessage = null
                                scope.launch {
                                    state.fetchModelIds(draft).fold(
                                        onSuccess = { list ->
                                            if (list.isNotEmpty()) fetchedModels = list
                                            fetchMessage = if (list.isEmpty()) "接口返回了空列表" else "获取到 ${list.size} 个模型，点击选择"
                                        },
                                        onFailure = { e ->
                                            fetchMessage = e.message ?: "获取失败"
                                        }
                                    )
                                    fetching = false
                                }
                            },
                            enabled = !fetching && baseUrl.isNotBlank(),
                            shape = RoundedCornerShape(50)
                        ) {
                            if (fetching) {
                                ExpressiveLoading(dotSize = 6.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("获取中…")
                            } else {
                                Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("获取模型列表")
                            }
                        }
                        fetchMessage?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (fetchedModels.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (fetchedModels.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 200.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(6.dp)
                            ) {
                                fetchedModels.forEach { id ->
                                    val selected = id == modelId
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                                else Color.Transparent
                                            )
                                            .clickable {
                                                modelId = id
                                                if (name.isBlank()) name = id
                                            }
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = id,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (selected) {
                                            Icon(
                                                AppIcons.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        "高级设置（可选）",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "思考模式",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "开启后请求模型深度思考并展示思考过程，需接口支持 enable_thinking 参数；关闭则不发送该参数",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = thinkingEnabled,
                            onCheckedChange = { thinkingEnabled = it }
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "联网搜索",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "发送前自动用必应搜索网页，并把结果提供给模型参考；无需额外密钥",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = searchEnabled,
                            onCheckedChange = { searchEnabled = it }
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "温度",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            String.format(Locale.CHINA, "%.1f", temperature),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        "越低越严谨，越高越有创造性（0 - 2）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = temperature,
                        onValueChange = { temperature = Math.round(it * 10f) / 10f },
                        valueRange = 0f..2f,
                        steps = 19
                    )

                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = maxTokens,
                        onValueChange = { v -> maxTokens = v.filter { it.isDigit() }.take(6) },
                        label = { Text("最大输出 Token") },
                        placeholder = { Text("留空使用接口默认值") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = contextWindow,
                        onValueChange = { v -> contextWindow = v.filter { it.isDigit() }.take(7) },
                        label = { Text("上下文长度（Token，可选）") },
                        placeholder = { Text("留空默认 32768") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = { Text("用于判断长对话何时自动压缩较早消息；不确定可留空") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = systemPrompt,
                        onValueChange = { systemPrompt = it },
                        label = { Text("系统提示词") },
                        placeholder = { Text("例如：你是一个严谨、简洁的中文助手…") },
                        minLines = 3,
                        maxLines = 8,
                        shape = RoundedCornerShape(16.dp),
                        supportingText = { Text("仅对此模型生效；记忆与当前日期会自动附加在后面") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = {
                                val draft = buildDraft() ?: run {
                                    state.toast("请先填写 Base URL 与模型 ID")
                                    return@Button
                                }
                                testing = true
                                testResult = null
                                scope.launch {
                                    val res = state.testConnection(draft)
                                    testResult = res.fold(
                                        onSuccess = { ms -> true to "连接成功 · ${ms}ms" },
                                        onFailure = { e -> false to (e.message ?: "连接失败") }
                                    )
                                    testing = false
                                }
                            },
                            enabled = !testing && baseUrl.isNotBlank() && modelId.isNotBlank(),
                            shape = RoundedCornerShape(50)
                        ) {
                            if (testing) {
                                ExpressiveLoading(color = MaterialTheme.colorScheme.onPrimary, dotSize = 6.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("测试中…")
                            } else {
                                Icon(AppIcons.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("测试连接")
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        testResult?.let { (ok, msg) ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "会真实发送一次最小请求，验证地址、密钥与模型 ID 是否可用。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!isNew) {
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Icon(
                        AppIcons.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("删除此模型", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
