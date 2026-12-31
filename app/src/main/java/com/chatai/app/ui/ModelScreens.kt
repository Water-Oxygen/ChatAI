@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.chatai.app.ui

import com.chatai.app.util.tr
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
        SubpageTopBar(title = tr("model.title"), onBack = onBack) {
            AppIconButton(
                icon = AppIcons.Add,
                contentDescription = tr("overlay.add_model"),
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
                        tr("model.intro"),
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
                    Text(tr("model.empty"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("model.empty_hint"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = onAdd, shape = RoundedCornerShape(50)) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("overlay.add_model"))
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
                            state.toast(tr("toast.switched_to", model.name.ifBlank { model.modelId }))
                        },
                        onEdit = { onEdit(model) },
                        onDelete = { deleteTarget = model }
                    )
                }
            }

            Text(
                tr("model.protocol_hint"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
    }

    deleteTarget?.let { model ->
        ConfirmDialog(
            title = tr("chat.delete_model_title"),
            text = tr("chat.delete_model_msg", model.name.ifBlank { model.modelId }),
            confirmText = tr("common.delete"),
            destructive = true,
            onConfirm = {
                state.deleteModel(model.id)
                deleteTarget = null
                state.toast(tr("chat.model_deleted"))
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
                                    text = tr("model.in_use"),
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
                        text = tr("model.model_id", model.modelId),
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
                        Text(tr("model.set_current"))
                    }
                } else {
                    Text(
                        tr("model.current_desc"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                AppIconButton(
                    icon = AppIcons.Edit,
                    contentDescription = tr("model.edit"),
                    onClick = onEdit,
                    size = 38.dp,
                    iconSize = 18.dp,
                    tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppIconButton(
                    icon = AppIcons.Delete,
                    contentDescription = tr("model.cd_delete"),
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
        SubpageTopBar(title = if (isNew) tr("overlay.add_model") else tr("model.edit"), onBack = onBack) {
            TextButton(
                onClick = {
                    val draft = buildDraft()
                    if (draft == null) {
                        state.toast(tr("toast.fill_base_model"))
                    } else {
                        state.saveModel(draft)
                        state.toast(if (isNew) tr("toast.model_added") else tr("toast.model_saved"))
                        onSaved()
                    }
                },
                enabled = baseUrl.isNotBlank() && modelId.isNotBlank()
            ) {
                Text(tr("common.save"), fontWeight = FontWeight.SemiBold)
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
                        tr("model.section_connection"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(tr("model.name_label")) },
                        placeholder = { Text(tr("model.name_placeholder")) },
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
                        supportingText = { Text(tr("model.url_support")) },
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
                                Text(if (showKey) tr("model.hide") else tr("model.show"), style = MaterialTheme.typography.labelSmall)
                            }
                        },
                        supportingText = { Text(tr("model.key_support")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text(tr("model.modelid_label")) },
                        placeholder = { Text(tr("model.modelid_placeholder")) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        supportingText = {
                            if (fetchedModels.isNotEmpty()) {
                                Text(tr("model.fetched_models", fetchedModels.size))
                            } else {
                                Text(tr("model.blank_hint"))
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
                                    state.toast(tr("toast.fill_base"))
                                    return@OutlinedButton
                                }
                                fetching = true
                                fetchMessage = null
                                scope.launch {
                                    state.fetchModelIds(draft).fold(
                                        onSuccess = { list ->
                                            if (list.isNotEmpty()) fetchedModels = list
                                            fetchMessage = if (list.isEmpty()) tr("toast.empty_model_list") else tr("toast.fetched_models", list.size)
                                        },
                                        onFailure = { e ->
                                            fetchMessage = e.message ?: tr("toast.fetch_failed")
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
                                Text(tr("model.fetching"))
                            } else {
                                Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("model.fetch_list"))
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
                        tr("model.section_advanced"),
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
                                tr("model.thinking"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                tr("model.thinking_desc"),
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
                                tr("attach.search_title"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                tr("model.search_desc"),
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
                            tr("model.temperature"),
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
                        tr("model.temperature_desc"),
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
                        label = { Text(tr("model.max_tokens")) },
                        placeholder = { Text(tr("model.max_tokens_placeholder")) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = contextWindow,
                        onValueChange = { v -> contextWindow = v.filter { it.isDigit() }.take(7) },
                        label = { Text(tr("model.context_window")) },
                        placeholder = { Text(tr("model.context_placeholder")) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = { Text(tr("model.context_support")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = systemPrompt,
                        onValueChange = { systemPrompt = it },
                        label = { Text(tr("model.system_prompt")) },
                        placeholder = { Text(tr("model.system_placeholder")) },
                        minLines = 3,
                        maxLines = 8,
                        shape = RoundedCornerShape(16.dp),
                        supportingText = { Text(tr("model.system_support")) },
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
                                    state.toast(tr("toast.fill_base_model"))
                                    return@Button
                                }
                                testing = true
                                testResult = null
                                scope.launch {
                                    val res = state.testConnection(draft)
                                    testResult = res.fold(
                                        onSuccess = { ms -> true to tr("test.success", ms) },
                                        onFailure = { e -> false to (e.message ?: tr("test.fail")) }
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
                                Text(tr("test.testing"))
                            } else {
                                Icon(AppIcons.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("test.test_connection"))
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
                        tr("test.hint"),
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
                    Text(tr("model.delete_this"), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
