@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.chatai.app.ui

import com.chatai.app.util.tr
import com.chatai.app.AppState
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

@Composable
fun AttachmentSheet(
    state: AppState,
    onDismiss: () -> Unit,
    onCamera: () -> Unit,
    onPhotos: () -> Unit,
    onSketch: () -> Unit,
    onFile: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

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
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val container = MaterialTheme.colorScheme.secondaryContainer
                AttachTile(
                    icon = AppIcons.Camera,
                    label = tr("attach.camera"),
                    container = container,
                    modifier = Modifier.weight(1f)
                ) { closeThen(onCamera) }
                AttachTile(
                    icon = AppIcons.Photo,
                    label = tr("attach.photos"),
                    container = container,
                    modifier = Modifier.weight(1f)
                ) { closeThen(onPhotos) }
                AttachTile(
                    icon = AppIcons.Brush,
                    label = tr("attach.sketch"),
                    container = container,
                    modifier = Modifier.weight(1f)
                ) { closeThen(onSketch) }
                AttachTile(
                    icon = AppIcons.UploadFile,
                    label = tr("attach.upload"),
                    container = container,
                    modifier = Modifier.weight(1f)
                ) { closeThen(onFile) }
            }

            val model = state.currentModel
            val hasModel = model != null
            AttachToggleRow(
                icon = AppIcons.Search,
                title = tr("attach.search_title"),
                subtitle = when {
                    !hasModel -> tr("attach.no_model")
                    model?.searchEnabled == true -> tr("attach.search_on")
                    else -> tr("attach.search_off")
                },
                checked = model?.searchEnabled == true,
                enabled = hasModel,
                onClickDisabled = { state.toast(tr("toast.add_model_first")) },
                onCheckedChange = { on ->
                    val m = state.currentModel
                    if (m != null) state.setSearchEnabled(m.id, on)
                }
            )
            AttachToggleRow(
                icon = AppIcons.Sparkle,
                title = tr("attach.thinking_title"),
                subtitle = when {
                    !hasModel -> tr("attach.no_model")
                    model?.thinkingEnabled == true -> tr("attach.thinking_on")
                    else -> tr("attach.thinking_off")
                },
                checked = model?.thinkingEnabled == true,
                enabled = hasModel,
                onClickDisabled = { state.toast(tr("toast.add_model_first")) },
                onCheckedChange = { on ->
                    val m = state.currentModel
                    if (m != null) state.setThinkingEnabled(m.id, on)
                }
            )
        }
    }
}

@Composable
private fun AttachToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClickDisabled: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bouncePress(interaction, 0.98f)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(interactionSource = interaction, indication = null) {
                if (enabled) onCheckedChange(!checked) else onClickDisabled()
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (checked) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (checked) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        // 整行可点击切换，开关只负责展示状态，避免重复触发
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled
        )
    }
}

@Composable
private fun AttachTile(
    icon: ImageVector,
    label: String,
    container: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .height(98.dp)
            .bouncePress(interaction, 0.94f)
            .clip(RoundedCornerShape(24.dp))
            .background(container)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(26.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1
        )
    }
}

/** 手绘草图并转成图片附件 */
@Composable
fun SketchDialog(
    onDismiss: () -> Unit,
    onDone: (String) -> Unit
) {
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val strokeWidthPx = with(density) { 5.dp.toPx() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(modifier = Modifier.padding(18.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr("sketch.title"),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        tr("sketch.hint"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val canvasHeight = minOf(maxWidth * 1.15f, maxHeight * 0.62f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(canvasHeight)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White)
                            .onSizeChanged { canvasSize = it }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { offset -> current = listOf(offset) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        current = current + change.position
                                    },
                                    onDragEnd = {
                                        if (current.isNotEmpty()) {
                                            strokes = strokes + listOf(current)
                                            current = emptyList()
                                        }
                                    },
                                    onDragCancel = {
                                        if (current.isNotEmpty()) {
                                            strokes = strokes + listOf(current)
                                            current = emptyList()
                                        }
                                    }
                                )
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val all = if (current.isEmpty()) strokes else strokes + listOf(current)
                            all.forEach { pts ->
                                if (pts.size == 1) {
                                    drawCircle(Color(0xFF1A1A1A), radius = strokeWidthPx / 2f, center = pts[0])
                                } else {
                                    val path = Path().apply {
                                        moveTo(pts[0].x, pts[0].y)
                                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                    }
                                    drawPath(
                                        path = path,
                                        color = Color(0xFF1A1A1A),
                                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { if (strokes.isNotEmpty()) strokes = strokes.dropLast(1) },
                        enabled = strokes.isNotEmpty()
                    ) { Text(tr("sketch.undo")) }
                    TextButton(
                        onClick = {
                            strokes = emptyList()
                            current = emptyList()
                        },
                        enabled = strokes.isNotEmpty() || current.isNotEmpty()
                    ) { Text(tr("sketch.clear")) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(tr("common.cancel")) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = {
                            val w = canvasSize.width
                            val h = canvasSize.height
                            if (w <= 0 || h <= 0 || strokes.isEmpty()) return@Button
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            val canvas = AndroidCanvas(bmp)
                            canvas.drawColor(android.graphics.Color.WHITE)
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.rgb(26, 26, 26)
                                style = Paint.Style.STROKE
                                strokeWidth = strokeWidthPx.coerceAtLeast(3f)
                                strokeCap = Paint.Cap.ROUND
                                strokeJoin = Paint.Join.ROUND
                            }
                            strokes.forEach { pts ->
                                if (pts.size == 1) {
                                    canvas.drawCircle(pts[0].x, pts[0].y, strokeWidthPx / 2f, Paint(paint).apply { style = Paint.Style.FILL })
                                } else {
                                    val p = AndroidPath().apply {
                                        moveTo(pts[0].x, pts[0].y)
                                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                    }
                                    canvas.drawPath(p, paint)
                                }
                            }
                            val out = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                            bmp.recycle()
                            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            onDone("data:image/jpeg;base64,$b64")
                        },
                        enabled = strokes.isNotEmpty(),
                        shape = RoundedCornerShape(50)
                    ) { Text(tr("sketch.done")) }
                }
            }
        }
    }
}

@Composable
private fun DialogSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        content()
    }
}
