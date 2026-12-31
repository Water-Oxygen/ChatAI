@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.chatai.app.ui

import com.chatai.app.util.tr
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import android.net.Uri
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.chatai.app.AppState
import com.chatai.app.data.ChatMessage
import com.chatai.app.data.SearchTrace
import com.chatai.app.util.Images
import com.chatai.app.util.TextFiles
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    state: AppState,
    onOpenDrawer: () -> Unit,
    onOpenQuick: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onOpenAddModel: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    // 输入草稿随会话切换而重置
    var input by remember(state.activeConversationId, state.tempMode) { mutableStateOf("") }
    var previewImage by remember { mutableStateOf<String?>(null) }
    var previewFile by remember { mutableStateOf<TextFiles.FilePart?>(null) }
    var deleteTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var editTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var versionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var traceTarget by remember { mutableStateOf<SearchTrace?>(null) }
    var attachmentOpen by remember { mutableStateOf(false) }
    var sketchOpen by remember { mutableStateOf(false) }
    var personaOpen by remember { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch { state.attachImage(uri) }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) {
            scope.launch { state.attachImage(uri) }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch { state.attachFile(uri) }
        }
    }

    fun launchCamera() {
        runCatching {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            state.toast(tr("toast.camera_failed"))
        }
    }

    val messages = state.messages
    val listState = rememberLazyListState()
    val activeConv = if (state.tempMode) null else state.activeConversation
    val summary = activeConv?.summary.orEmpty()
    val summaryCount = activeConv?.summaryCount ?: 0
    val showSummary = summary.isNotBlank()
    val headerOffset = if (showSummary) 1 else 0
    val showSearchingBanner = state.searching && !state.streaming && state.settings.showSearchInfo && state.settings.showSearchProgress

    // 是否自动跟随流式输出的底部：用户手动滑动时立即暂停，
    // 只有重新滑回底部才恢复，避免生成过程中把用户“拽回去”
    var followBottom by remember(state.activeConversationId, state.tempMode) { mutableStateOf(true) }

    // 新消息、切换会话或摘要出现时滚动到底部
    LaunchedEffect(messages.size, state.activeConversationId, state.tempMode, showSummary) {
        if (messages.isNotEmpty()) {
            followBottom = true
            listState.animateScrollToItem(messages.lastIndex + headerOffset)
        }
    }
    // 开始搜索时把搜索状态条滚入视野
    LaunchedEffect(showSearchingBanner) {
        if (showSearchingBanner && followBottom) {
            listState.animateScrollToItem(messages.size + headerOffset)
        }
    }
    // 监听用户拖拽：开始拖动立即停止跟随，松手后只有回到底部才恢复
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> followBottom = false
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    snapshotFlow { listState.isScrollInProgress }.first { !it }
                    val info = listState.layoutInfo
                    val last = info.visibleItemsInfo.lastOrNull()
                    val atBottom = last != null &&
                        last.index == info.totalItemsCount - 1 &&
                        last.offset + last.size <= info.viewportEndOffset + 24
                    if (atBottom) followBottom = true
                }
            }
        }
    }
    // 流式输出时平滑跟随底部：每帧按指数缓动补滚一部分超出视口的高度，
    // 而不是一次 scrollBy 瞬移过去，文字增长时页面会连续顺滑地下滑
    val lastMessageId = messages.lastOrNull()?.id
    LaunchedEffect(state.streaming, followBottom, lastMessageId) {
        if (!followBottom || messages.isEmpty()) return@LaunchedEffect
        val streaming = state.streaming
        while (true) {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            val overflow = if (last != null && last.index == info.totalItemsCount - 1) {
                (last.offset + last.size) - info.viewportEndOffset
            } else 0
            if (overflow > 0 && !listState.isScrollInProgress) {
                // 每帧向底部逼近 25%，并至少推进 1px；不会超过实际溢出量
                val step = minOf(overflow.toFloat(), maxOf(1f, overflow * 0.25f))
                listState.scrollBy(step)
            }
            // 生成中持续跟随；生成结束后只把残余溢出补平就退出，避免漏掉最后几行
            if (!streaming && (overflow <= 0 || listState.isScrollInProgress)) break
            withFrameNanos { }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
    ) {
        HomeTopBar(
            state = state,
            onOpenDrawer = onOpenDrawer,
            onOpenQuick = onOpenQuick,
            onOpenModelPicker = onOpenModelPicker
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty() && !showSearchingBanner) {
                EmptyState(
                    state = state,
                    onOpenModelPicker = onOpenModelPicker,
                    onOpenAddModel = onOpenAddModel,
                    onEditPersona = { personaOpen = true }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    if (showSummary) {
                        item(key = "summary_${state.activeConversationId}") {
                            SummaryCard(summary = summary, count = summaryCount)
                        }
                    }
                    itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                        MessageItem(
                            msg = msg,
                            isStreaming = state.streaming && msg.id == state.streamingMessageId,
                            isLast = index == messages.lastIndex,
                            anyStreaming = state.streaming || state.compressing || state.searching,
                            canRegenerate = state.currentModel != null,
                            animStyle = state.settings.generationAnim,
                            animSpeed = state.settings.generationAnimSpeed,
                            textAnimModes = state.settings.textAnims,
                            textAnimAmplitude = state.settings.textAnimAmplitude,
                            textAnimSpeed = state.settings.textAnimSpeed,
                            modifier = Modifier.animateItem(),
                            onCopy = {
                                clipboard.setText(AnnotatedString(msg.content))
                                state.toast(tr("common.copied"))
                            },
                            onEdit = { editTarget = msg },
                            onRegenerate = { state.regenerate() },
                            onDelete = { deleteTarget = msg },
                            onVersions = { versionTarget = msg },
                            onPreview = { previewImage = it },
                            onPreviewFile = { previewFile = it },
                            showSearchInfo = state.settings.showSearchInfo,
                            onShowSearch = { traceTarget = it }
                        )
                    }
                    if (showSearchingBanner) {
                        item {
                            SearchStatusBanner(state = state)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.compressing,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveLoading(dotSize = 5.dp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        tr("home.compressing"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        Composer(
            state = state,
            input = input,
            onInputChange = { input = it },
            onAttachClick = { attachmentOpen = true },
            onEditPersona = { personaOpen = true },
            onSend = {
                if (state.currentModel == null) {
                    state.toast(tr("toast.add_select_model"))
                    onOpenModelPicker()
                } else {
                    state.sendMessage(input)
                    input = ""
                }
            }
        )
    }

    traceTarget?.let { trace ->
        SearchTraceDialog(trace = trace, onDismiss = { traceTarget = null })
    }

    // 图片大图预览
    previewImage?.let { url ->
        Dialog(
            onDismissRequest = { previewImage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
                    .clickable { previewImage = null },
                contentAlignment = Alignment.Center
            ) {
                val bmp = remember(url) { Images.dataUrlToImageBitmap(url) }
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = tr("home.image_preview"),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                    )
                }
            }
        }
    }

    // 文本文件预览
    previewFile?.let { file ->
        Dialog(
            onDismissRequest = { previewFile = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                AppIcons.AttachFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr("home.text_file_info", file.content.length),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                    ) {
                        Text(
                            text = file.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(
                            onClick = { previewFile = null },
                            shape = RoundedCornerShape(50)
                        ) { Text(tr("common.close")) }
                    }
                }
            }
        }
    }

    editTarget?.let { target ->
        InputDialog(
            title = tr("home.edit_title"),
            label = tr("home.edit_label"),
            initial = target.content,
            confirmText = tr("home.resend"),
            singleLine = false,
            minLines = 4,
            onConfirm = { text ->
                state.editAndResend(target.id, text)
                editTarget = null
            },
            onDismiss = { editTarget = null }
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = tr("home.delete_msg_title"),
            text = tr("home.delete_msg_text"),
            confirmText = tr("common.delete"),
            destructive = true,
            onConfirm = {
                state.deleteMessage(target.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }

    versionTarget?.let { target ->
        val live = messages.firstOrNull { it.id == target.id } ?: target
        if (live.role == "assistant" && live.history.isNotEmpty()) {
            VersionDialog(
                message = live,
                onSelect = { versionId ->
                    state.switchMessageVersion(live.id, versionId)
                    versionTarget = null
                },
                onDismiss = { versionTarget = null }
            )
        }
    }

    if (attachmentOpen) {
        AttachmentSheet(
            state = state,
            onDismiss = { attachmentOpen = false },
            onCamera = { launchCamera() },
            onPhotos = {
                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onSketch = { sketchOpen = true },
            onFile = { filePicker.launch(arrayOf("*/*")) }
        )
    }

    if (sketchOpen) {
        SketchDialog(
            onDismiss = { sketchOpen = false },
            onDone = { dataUrl ->
                state.addPendingImage(dataUrl)
                sketchOpen = false
            }
        )
    }

    if (personaOpen) {
        InputDialog(
            title = tr("home.persona_title"),
            label = tr("home.persona_label"),
            initial = state.currentPersona,
            confirmText = tr("common.save"),
            singleLine = false,
            minLines = 3,
            onConfirm = { text ->
                state.setPersona(text)
                state.toast(tr("toast.persona_saved"))
                personaOpen = false
            },
            onDismiss = { personaOpen = false }
        )
    }
}

@Composable
private fun HomeTopBar(
    state: AppState,
    onOpenDrawer: () -> Unit,
    onOpenQuick: () -> Unit,
    onOpenModelPicker: () -> Unit
) {
    val titleInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(62.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconButton(AppIcons.Menu, tr("home.cd_menu"), onOpenDrawer)

        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .clickable(interactionSource = titleInteraction, indication = null) { onOpenModelPicker() }
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "ChatAI",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                AnimatedVisibility(
                    visible = state.tempMode,
                    enter = fadeIn(tween(200)) + expandHorizontally(spring(dampingRatio = 0.7f, stiffness = 400f)),
                    exit = fadeOut(tween(150)) + shrinkHorizontally(tween(180))
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text(
                            text = tr("home.temp_tag"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            val subtitle = when {
                state.searching -> when {
                    !state.settings.showSearchInfo || !state.settings.showSearchProgress -> tr("home.subtitle_replying")
                    state.openingPages -> tr("home.subtitle_opening")
                    else -> tr("home.subtitle_searching_web")
                }
                state.streaming -> tr("home.subtitle_replying")
                state.currentModel != null -> {
                    val m = state.currentModel!!
                    tr("home.subtitle_model", m.name.ifBlank { m.modelId })
                }
                else -> tr("home.subtitle_no_model")
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        AppIconButton(AppIcons.MoreHoriz, tr("home.cd_more"), onOpenQuick)
    }
}

@Composable
private fun ExpressiveOrb(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbPulse"
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(18000, easing = androidx.compose.animation.core.LinearEasing)),
        label = "orbRotate"
    )
    Box(modifier = modifier.size(188.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(176.dp)
                .graphicsLayer {
                    scaleX = pulse
                    scaleY = pulse
                }
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(84.dp)
                .graphicsLayer {
                    scaleX = pulse
                    scaleY = pulse
                    rotationZ = rotation
                }
                .clip(RoundedCornerShape(30.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .gravityRespectingSparkle(rotation)
                    .size(40.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.Sparkle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp)
                )
            }
        }
    }
}

private fun Modifier.gravityRespectingSparkle(rotation: Float): Modifier = this.graphicsLayer {
    rotationZ = -rotation
}

@Composable
private fun EmptyState(
    state: AppState,
    onOpenModelPicker: () -> Unit,
    onOpenAddModel: () -> Unit,
    onEditPersona: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ExpressiveOrb()
            Spacer(Modifier.height(10.dp))
            Text(
                text = "ChatAI",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = tr("home.empty_title"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = tr("home.empty_text"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(30.dp))
            if (state.currentModel == null) {
                Button(
                    onClick = onOpenAddModel,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)
                ) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("overlay.add_model"), style = MaterialTheme.typography.labelLarge)
                }
            } else {
                val m = state.currentModel!!
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onOpenModelPicker() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModelAvatar(name = m.name.ifBlank { m.modelId }, size = 26.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = m.name.ifBlank { m.modelId },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            AppIcons.ChevronDown,
                            contentDescription = tr("drawer.switch_model"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = tr("home.empty_input"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(14.dp))
            val persona = state.currentPersona
            Surface(
                shape = RoundedCornerShape(50),
                color = if (persona.isNotBlank()) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { onEditPersona() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        AppIcons.Sparkle,
                        contentDescription = null,
                        tint = if (persona.isNotBlank()) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (persona.isNotBlank()) tr("home.persona_prefix", persona.lines().firstOrNull().orEmpty().take(18)) else tr("home.persona_add"),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (persona.isNotBlank()) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 220.dp)
                    )
                    if (persona.isNotBlank()) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            AppIcons.ChevronRight,
                            contentDescription = tr("home.cd_edit_persona"),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/** 搜索进行中的状态条：显示在消息列表末尾（模型即将回复的位置） */
@Composable
private fun SearchStatusBanner(state: AppState, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GenerationAnimation(
                styleId = state.settings.generationAnim,
                speed = state.settings.generationAnimSpeed,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                size = 16.dp
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = when {
                    state.openingPages -> tr("home.search_opening")
                    state.searchingQuery.isBlank() -> tr("home.search_judging")
                    else -> tr("home.searching_query", state.searchingQuery.take(16))
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 助手消息下方的搜索摘要条：点击查看 AI 搜索了什么 */
@Composable
private fun SearchTraceChip(trace: SearchTrace, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val summary = when {
        trace.note.isNotBlank() -> tr("home.trace_failed")
        trace.hits.isEmpty() -> tr("home.trace_empty")
        else -> buildString {
            append(tr("home.trace_summary", trace.hits.size))
            if (trace.openedPages > 0) append(tr("home.trace_opened", trace.openedPages))
        }
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                AppIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val keywords = trace.queries.joinToString(" · ")
                if (keywords.isNotBlank()) {
                    Text(
                        text = tr("home.trace_keywords", keywords),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** 联网搜索详情：关键词、结果列表与是否打开正文 */
@Composable
private fun SearchTraceDialog(trace: SearchTrace, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            AppIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("home.trace_title"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = buildString {
                                append(tr("home.trace_meta_queries", trace.queries.size, trace.hits.size))
                                if (trace.openedPages > 0) append(tr("home.trace_meta_opened", trace.openedPages))
                                if (trace.elapsedMs > 0) append(tr("home.trace_meta_elapsed", formatElapsed(trace.elapsedMs)))
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AppIconButton(
                        icon = AppIcons.Close,
                        contentDescription = tr("common.close"),
                        onClick = onDismiss,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (trace.queries.isNotEmpty()) {
                        Text(
                            tr("home.search_keywords_label"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            trace.queries.forEach { q ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        q,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (trace.note.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    AppIcons.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    trace.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (trace.hits.isNotEmpty()) Spacer(Modifier.height(10.dp))
                    }
                    if (trace.hits.isNotEmpty()) {
                        Text(
                            tr("home.trace_pages_label"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            trace.hits.forEachIndexed { index, hit ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.Top) {
                                            Text(
                                                "${index + 1}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.width(20.dp)
                                            )
                                            Text(
                                                hit.title.ifBlank { tr("home.untitled_page") },
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (hit.opened) {
                                                Spacer(Modifier.width(6.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer
                                                ) {
                                                    Text(
                                                        tr("home.read_full"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (hit.snippet.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                hit.snippet,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            hit.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageItem(
    msg: ChatMessage,
    isStreaming: Boolean,
    isLast: Boolean,
    anyStreaming: Boolean,
    canRegenerate: Boolean,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onDelete: () -> Unit,
    onVersions: () -> Unit,
    onPreview: (String) -> Unit,
    onPreviewFile: (TextFiles.FilePart) -> Unit,
    modifier: Modifier = Modifier,
    animStyle: String = "dots",
    animSpeed: Float = 1f,
    textAnimModes: Set<String> = setOf("fade"),
    textAnimAmplitude: Float = 1f,
    textAnimSpeed: Float = 1f,
    showSearchInfo: Boolean = true,
    onShowSearch: (SearchTrace) -> Unit = {}
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val scale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.9f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 460f),
        label = "msgScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(200),
        label = "msgAlpha"
    )

    if (msg.role == "user") {
        val split = remember(msg.content) { TextFiles.splitAttachments(msg.content) }
        Column(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                    transformOrigin = TransformOrigin(1f, 0f)
                },
            horizontalAlignment = Alignment.End
        ) {
            if (msg.images.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = if (split.text.isBlank() && split.files.isEmpty()) 0.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    msg.images.forEach { url ->
                        val bmp = remember(url) { Images.dataUrlToImageBitmap(url) }
                        val single = msg.images.size == 1
                        Box(
                            modifier = Modifier
                                .size(if (single) 200.dp else 82.dp, if (single) 140.dp else 82.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { onPreview(url) }
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = tr("home.sent_image"),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
            if (split.files.isNotEmpty()) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = if (split.text.isBlank()) 0.dp else 8.dp)
                ) {
                    split.files.forEach { file ->
                        AttachedFileCard(
                            name = file.name,
                            chars = file.content.length,
                            onClick = { onPreviewFile(file) }
                        )
                    }
                }
            }
            if (split.text.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(
                        topStart = 24.dp,
                        topEnd = 24.dp,
                        bottomEnd = 8.dp,
                        bottomStart = 24.dp
                    ),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = split.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                    )
                }
            }
            if (!anyStreaming) {
                MessageActions(
                    alignEnd = true,
                    showEdit = true,
                    showRegenerate = false,
                    onCopy = onCopy,
                    onEdit = onEdit,
                    onRegenerate = onRegenerate,
                    onDelete = onDelete
                )
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                    transformOrigin = TransformOrigin(0f, 0f)
                }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.Sparkle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = msg.modelName.ifBlank { "AI" },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (msg.durationMs > 0 && !isStreaming) {
                    Text(
                        text = formatDuration(msg.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            val trace = msg.search
            if (showSearchInfo && trace != null) {
                SearchTraceChip(trace = trace, onClick = { onShowSearch(trace) })
                Spacer(Modifier.height(8.dp))
            }

            if (msg.reasoning.isNotBlank()) {
                ReasoningBlock(
                    reasoning = msg.reasoning,
                    streaming = isStreaming && msg.content.isBlank(),
                    animStyle = animStyle,
                    animSpeed = animSpeed
                )
                Spacer(Modifier.height(8.dp))
            }

            if (msg.content.isNotBlank()) {
                MarkdownText(
                    text = msg.content,
                    streaming = isStreaming,
                    animStyle = animStyle,
                    animSpeed = animSpeed,
                    textAnimModes = textAnimModes,
                    textAnimAmplitude = textAnimAmplitude,
                    textAnimSpeed = textAnimSpeed
                )
            } else if (isStreaming) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GenerationAnimation(
                        styleId = animStyle,
                        speed = animSpeed,
                        size = 26.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (msg.reasoning.isNotBlank()) tr("home.thinking") else tr("home.generating"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (msg.error != null) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            AppIcons.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = msg.error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            if (!isStreaming && !anyStreaming && msg.content.isNotBlank()) {
                MessageActions(
                    alignEnd = false,
                    showEdit = false,
                    showRegenerate = isLast && canRegenerate,
                    showVersions = msg.history.isNotEmpty(),
                    onCopy = onCopy,
                    onEdit = onEdit,
                    onRegenerate = onRegenerate,
                    onDelete = onDelete,
                    onVersions = onVersions
                )
            }
        }
    }
}

/** 用户消息里附带的文本文件卡片，点按可查看文件内容 */
@Composable
private fun AttachedFileCard(name: String, chars: Int, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.AttachFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.widthIn(max = 200.dp)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tr("home.text_file_info", chars),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MessageActions(
    alignEnd: Boolean,
    showEdit: Boolean,
    showRegenerate: Boolean,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onDelete: () -> Unit,
    showVersions: Boolean = false,
    onVersions: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconButton(
            icon = AppIcons.Copy,
            contentDescription = tr("common.copy"),
            onClick = onCopy,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            size = 34.dp,
            iconSize = 16.dp
        )
        if (showEdit) {
            AppIconButton(
                icon = AppIcons.Edit,
                contentDescription = tr("home.cd_edit_resend"),
                onClick = onEdit,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                size = 34.dp,
                iconSize = 16.dp
            )
        }
        if (showRegenerate) {
            AppIconButton(
                icon = AppIcons.Refresh,
                contentDescription = tr("home.cd_regen"),
                onClick = onRegenerate,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                size = 34.dp,
                iconSize = 17.dp
            )
        }
        if (showVersions) {
            AppIconButton(
                icon = AppIcons.Clock,
                contentDescription = tr("home.cd_versions"),
                onClick = onVersions,
                tint = MaterialTheme.colorScheme.primary,
                size = 34.dp,
                iconSize = 16.dp
            )
        }
        AppIconButton(
            icon = AppIcons.Delete,
            contentDescription = tr("common.delete"),
            onClick = onDelete,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            size = 34.dp,
            iconSize = 16.dp
        )
    }
}

@Composable
private fun VersionDialog(
    message: ChatMessage,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            AppIcons.Clock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("home.versions_title"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            tr("home.versions_meta", message.history.size + 1),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AppIconButton(
                        icon = AppIcons.Close,
                        contentDescription = tr("common.close"),
                        onClick = onDismiss,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VersionRow(
                        label = tr("home.current_version"),
                        time = formatVersionTime(message.createdAt),
                        model = message.modelName,
                        content = message.content,
                        reasoning = message.reasoning,
                        error = message.error,
                        current = true,
                        onClick = null
                    )
                    message.history.sortedByDescending { it.createdAt }.forEach { version ->
                        VersionRow(
                            label = tr("home.old_version"),
                            time = formatVersionTime(version.createdAt),
                            model = version.modelName,
                            content = version.content,
                            reasoning = version.reasoning,
                            error = version.error,
                            current = false,
                            onClick = { onSelect(version.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionRow(
    label: String,
    time: String,
    model: String,
    content: String,
    reasoning: String,
    error: String?,
    current: Boolean,
    onClick: (() -> Unit)?
) {
    val base = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
    val rowModifier = if (onClick != null) base.clickable(onClick = onClick) else base
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = rowModifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (current) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    time,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (current) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (current) {
                    Icon(
                        AppIcons.Check,
                        contentDescription = tr("home.cd_current_shown"),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Text(
                        tr("home.switch"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (model.isNotBlank()) {
                Text(
                    model,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (current) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            val preview = content.trim()
                .ifBlank { reasoning.trim() }
                .ifBlank { error.orEmpty() }
                .ifBlank { tr("home.no_content") }
            Text(
                preview,
                style = MaterialTheme.typography.bodySmall,
                color = if (current) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

private fun formatVersionTime(ts: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(Date(ts))

@Composable
private fun SummaryCard(summary: String, count: Int) {
    var expanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "summaryChevron"
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    AppIcons.Sparkle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tr("home.summary_title", count),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    AppIcons.ChevronDown,
                    contentDescription = if (expanded) tr("home.cd_collapse_summary") else tr("home.cd_expand_summary"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronRotation)
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(220)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
            ) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ReasoningBlock(
    reasoning: String,
    streaming: Boolean,
    animStyle: String = "dots",
    animSpeed: Float = 1f
) {
    var expanded by remember { mutableStateOf(true) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "reasonChevron"
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (streaming) {
                    GenerationAnimation(
                        styleId = animStyle,
                        speed = animSpeed,
                        size = 16.dp
                    )
                    Spacer(Modifier.width(6.dp))
                } else {
                    Icon(
                        AppIcons.Sparkle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = if (streaming) tr("home.reasoning_streaming") else tr("home.reasoning_done"),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    AppIcons.ChevronDown,
                    contentDescription = if (expanded) tr("overlay.collapse") else tr("overlay.expand"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronRotation)
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(220)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
            ) {
                Text(
                    text = reasoning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun Composer(
    state: AppState,
    input: String,
    onInputChange: (String) -> Unit,
    onAttachClick: () -> Unit,
    onEditPersona: () -> Unit,
    onSend: () -> Unit
) {
    val canSend = input.isNotBlank() || state.pendingImages.isNotEmpty() || state.pendingFiles.isNotEmpty()
    val active = state.streaming || state.compressing || state.searching
    val buttonShape by animateDpAsState(
        targetValue = if (canSend || active) 22.dp else 15.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "sendCorner"
    )
    val buttonBg by animateColorAsState(
        targetValue = if (canSend || active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        animationSpec = tween(220),
        label = "sendBg"
    )
    val buttonTint by animateColorAsState(
        targetValue = if (canSend || active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(220),
        label = "sendTint"
    )
    val interaction = remember { MutableInteractionSource() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)) {
            val persona = state.currentPersona
            if (persona.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable { onEditPersona() }
                                .padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                AppIcons.Sparkle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tr("home.persona_prefix", persona),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .clickable { state.setPersona("") },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    AppIcons.Close,
                                    contentDescription = tr("home.cd_clear_persona"),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (state.pendingFiles.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.pendingFiles.forEachIndexed { index, f ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    AppIcons.UploadFile,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.widthIn(max = 130.dp)) {
                                    Text(
                                        text = f.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = tr("home.file_chars", f.content.length),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(2.dp))
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .clickable { state.removePendingFile(index) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        AppIcons.Close,
                                        contentDescription = tr("home.cd_remove_file"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.pendingImages.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.pendingImages.forEachIndexed { index, url ->
                        val bmp = remember(url) { Images.dataUrlToImageBitmap(url) }
                        Box(modifier = Modifier.size(62.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = tr("home.cd_pending_image"),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
                                    .clickable { state.removePendingImage(index) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    AppIcons.Close,
                                    contentDescription = tr("home.cd_remove_image"),
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.Bottom) {
                AppIconButton(
                    icon = AppIcons.AttachFile,
                    contentDescription = tr("home.cd_attach"),
                    onClick = onAttachClick,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 42.dp,
                    iconSize = 21.dp,
                    container = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.padding(start = 2.dp, bottom = 1.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .heightIn(min = 42.dp, max = 128.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = onInputChange,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            Box {
                                if (input.isEmpty()) {
                                    Text(
                                        text = tr("home.input_placeholder"),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .bouncePress(interaction)
                        .size(42.dp)
                        .clip(RoundedCornerShape(buttonShape))
                        .background(buttonBg)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            enabled = canSend || active
                        ) {
                            if (active) state.stopStreaming() else onSend()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = active,
                        transitionSpec = {
                            (fadeIn(tween(160)) + slideInVertically { it / 2 }) togetherWith
                                (fadeOut(tween(120)) + slideOutVertically { -it / 2 })
                        },
                        label = "sendIcon"
                    ) { isActive ->
                        Icon(
                            imageVector = if (isActive) AppIcons.Stop else AppIcons.Send,
                            contentDescription = if (isActive) tr("home.cd_stop") else tr("home.cd_send"),
                            tint = buttonTint,
                            modifier = Modifier.size(if (isActive) 18.dp else 20.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatElapsed(ms: Long): String =
    if (ms < 1000) tr("home.elapsed_ms", ms)
    else formatSeconds(ms / 1000f)

private fun formatSeconds(seconds: Float): String {
    val fmt = if (com.chatai.app.util.I18n.language() == "zh") "%.1f 秒" else "%.1f s"
    return String.format(Locale.ROOT, fmt, seconds)
}

private fun formatDuration(ms: Long): String = when {
    ms < 1000 -> tr("home.elapsed_ms", ms)
    ms < 60_000 -> formatSeconds(ms / 1000f)
    else -> tr("home.elapsed_min_sec", ms / 60_000, (ms % 60_000) / 1000)
}
