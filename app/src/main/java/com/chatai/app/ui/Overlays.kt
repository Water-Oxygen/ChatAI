@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.chatai.app.ui

import com.chatai.app.util.tr
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chatai.app.AppState
import com.chatai.app.data.ModelProfile
import com.chatai.app.data.normalizeBaseUrl
import kotlinx.coroutines.launch

private fun hostOf(baseUrl: String): String {
    val noScheme = baseUrl.trim().removePrefix("https://").removePrefix("http://")
    return noScheme.substringBefore('/').ifBlank { tr("overlay.no_url") }
}

@Composable
fun ModelPickerSheet(
    state: AppState,
    onDismiss: () -> Unit,
    onManageModels: () -> Unit,
    onAddModel: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var refreshingKey by remember { mutableStateOf<String?>(null) }
    // 每次打开面板默认折叠“其他模型”；点击标题或刷新按钮可展开
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }

    fun closeThen(action: () -> Unit) {
        scope.launch {
            sheetState.hide()
            onDismiss()
            action()
        }
    }

    fun close() {
        scope.launch {
            sheetState.hide()
            onDismiss()
        }
    }

    val groups = remember(state.models, state.providerModels) {
        state.models.groupBy { normalizeBaseUrl(it.baseUrl) }.toList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("drawer.switch_model"), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        tr("overlay.model_switch_sub"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { closeThen(onManageModels) }) {
                    Icon(AppIcons.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(tr("overlay.manage_models"))
                }
            }
            Spacer(Modifier.height(12.dp))

            if (state.models.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        AppIcons.Sparkle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(42.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(tr("overlay.no_models"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr("overlay.no_models_hint"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { closeThen(onAddModel) },
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("overlay.add_model"))
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 470.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(groups, key = { it.first }) { (key, profiles) ->
                        ProviderGroup(
                            baseUrl = profiles.first().baseUrl,
                            profiles = profiles,
                            cached = state.cachedModelsFor(profiles.first().baseUrl),
                            currentModelId = state.currentModel?.id,
                            refreshing = refreshingKey == key,
                            expanded = expandedGroups[key] == true,
                            onToggleExpanded = { expandedGroups[key] = expandedGroups[key] != true },
                            onSelectProfile = { m ->
                                if (m.id != state.currentModel?.id) {
                                    state.setCurrentModel(m.id)
                                    state.toast(tr("toast.switched_to", m.name.ifBlank { m.modelId }))
                                }
                                close()
                            },
                            onSelectCached = { modelId ->
                                state.activateAddressModel(profiles.first(), modelId)
                                close()
                            },
                            onRefresh = {
                                if (refreshingKey == null) {
                                    refreshingKey = key
                                    expandedGroups[key] = true
                                    scope.launch {
                                        state.fetchModelIds(profiles.first()).fold(
                                            onSuccess = { list ->
                                                state.toast(if (list.isEmpty()) tr("toast.empty_model_list") else tr("toast.models_updated", list.size))
                                            },
                                            onFailure = { e ->
                                                state.toast(e.message ?: tr("toast.fetch_models_failed"))
                                            }
                                        )
                                        refreshingKey = null
                                    }
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    tr("overlay.models_hint"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProviderGroup(
    baseUrl: String,
    profiles: List<ModelProfile>,
    cached: List<String>,
    currentModelId: String?,
    refreshing: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSelectProfile: (ModelProfile) -> Unit,
    onSelectCached: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val savedIds = profiles.map { it.modelId }.toSet()
    val extras = cached.filter { it !in savedIds }
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.Sparkle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hostOf(baseUrl),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = baseUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (refreshing) {
                    Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        ExpressiveLoading(dotSize = 5.dp)
                    }
                } else {
                    AppIconButton(
                        icon = AppIcons.Refresh,
                        contentDescription = tr("overlay.cd_refresh"),
                        onClick = onRefresh,
                        size = 36.dp,
                        iconSize = 17.dp,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                profiles.forEach { m ->
                    val active = m.id == currentModelId
                    val interaction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .clickable(interactionSource = interaction, indication = null) { onSelectProfile(m) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModelAvatar(name = m.name.ifBlank { m.modelId }, size = 36.dp, active = active)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = m.name.ifBlank { m.modelId },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = m.modelId,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        AnimatedVisibility(
                            visible = active,
                            enter = fadeIn(tween(180)),
                            exit = fadeOut(tween(120))
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    AppIcons.Check,
                                    contentDescription = tr("overlay.current_using"),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (extras.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                val toggleInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(interactionSource = toggleInteraction, indication = null) { onToggleExpanded() }
                        .padding(horizontal = 4.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr("overlay.other_models", extras.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (expanded) tr("overlay.collapse") else tr("overlay.expand"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        if (expanded) AppIcons.ChevronDown else AppIcons.ChevronRight,
                        contentDescription = if (expanded) tr("overlay.cd_collapse_others") else tr("overlay.cd_expand_others"),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
                ) {
                    Column {
                        Text(
                            tr("overlay.tap_to_switch"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            extras.forEach { id ->
                                val interaction = remember(id) { MutableInteractionSource() }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable(interactionSource = interaction, indication = null) { onSelectCached(id) }
                                            .padding(horizontal = 11.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = id,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 210.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (cached.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    tr("overlay.refresh_hint"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
fun QuickFunctionsSheet(
    state: AppState,
    onDismiss: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenExport: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }

    fun closeThen(action: () -> Unit) {
        scope.launch {
            sheetState.hide()
            onDismiss()
            action()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
        ) {
            Text(tr("drawer.quick"), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                tr("overlay.quick_sub"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 14.dp)
            )

            val palette = rememberQuickTilePalette()
            val primary = palette[0]
            val secondary = palette[1]
            val accent = palette[2]
            val warm = palette[3]
            val neutral = MaterialTheme.colorScheme.surfaceContainerHigh

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(
                        icon = AppIcons.Clock,
                        title = tr("drawer.temp_chat"),
                        subtitle = tr("overlay.temp_sub"),
                        container = secondary,
                        modifier = Modifier.weight(1f)
                    ) {
                        closeThen { state.newTempChat() }
                    }
                    QuickTile(
                        icon = AppIcons.Delete,
                        title = tr("overlay.clear_chat"),
                        subtitle = tr("overlay.clear_chat_sub"),
                        container = neutral,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (state.messages.isEmpty()) {
                            state.toast(tr("toast.no_chat_content"))
                        } else {
                            confirmClear = true
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(
                        icon = AppIcons.Sparkle,
                        title = tr("drawer.switch_model"),
                        subtitle = tr("overlay.switch_model_sub"),
                        container = primary,
                        modifier = Modifier.weight(1f)
                    ) { closeThen(onOpenModelPicker) }
                    QuickTile(
                        icon = AppIcons.Tune,
                        title = tr("overlay.manage_models"),
                        subtitle = tr("overlay.manage_models_sub"),
                        container = accent,
                        modifier = Modifier.weight(1f)
                    ) { closeThen(onOpenModels) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(
                        icon = AppIcons.Bookmark,
                        title = tr("overlay.memory_title"),
                        subtitle = tr("overlay.memory_sub", state.memories.size),
                        container = warm,
                        modifier = Modifier.weight(1f)
                    ) { closeThen(onOpenMemory) }
                    QuickTile(
                        icon = AppIcons.Settings,
                        title = tr("drawer.settings"),
                        subtitle = tr("overlay.settings_sub"),
                        container = neutral,
                        modifier = Modifier.weight(1f)
                    ) { closeThen(onOpenSettings) }
                }

                Spacer(Modifier.height(2.dp))
                val exportInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bouncePress(exportInteraction, 0.97f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(interactionSource = exportInteraction, indication = null) {
                            if (state.messages.isEmpty()) {
                                state.toast(tr("toast.no_export_chat"))
                            } else {
                                closeThen(onOpenExport)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette[4]),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            AppIcons.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("export.title"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            tr("overlay.export_sub"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = tr("overlay.clear_confirm_title"),
            text = if (state.tempMode) tr("overlay.clear_confirm_temp") else tr("overlay.clear_confirm_normal"),
            confirmText = tr("overlay.clear_confirm_btn"),
            destructive = true,
            onConfirm = {
                state.clearCurrentConversation()
                confirmClear = false
                scope.launch {
                    sheetState.hide()
                    onDismiss()
                }
            },
            onDismiss = { confirmClear = false }
        )
    }
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    container: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .bouncePress(interaction, 0.95f)
            .clip(RoundedCornerShape(24.dp))
            .background(container)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
