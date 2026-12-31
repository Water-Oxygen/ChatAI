package com.chatai.app.ui

import com.chatai.app.util.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data class ListBlock(val ordered: Boolean, val items: List<String>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Divider : MdBlock
}

private val listRegex = Regex("^\\s*([-*+•]|\\d+[.)])\\s+(.*)$")
private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")

fun parseMarkdown(text: String): List<MdBlock> {
    val lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.isEmpty() -> i++
            trimmed.startsWith("```") -> {
                var lang = trimmed.removePrefix("```").trim()
                // 忽略 ``` 后多余的参数
                lang = lang.substringBefore(' ').substringBefore(',').trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i])
                    i++
                }
                if (i < lines.size) i++ // 跳过结束标记
                blocks.add(MdBlock.Code(lang, code.toString()))
            }
            headingRegex.matches(line) -> {
                val m = headingRegex.find(line)!!
                blocks.add(MdBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim()))
                i++
            }
            trimmed.startsWith(">") -> {
                val quote = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quote.add(lines[i].trim().removePrefix(">").trimStart())
                    i++
                }
                blocks.add(MdBlock.Quote(quote.joinToString("\n")))
            }
            trimmed.all { it == '-' || it == '*' || it == '_' } && trimmed.length >= 3 -> {
                blocks.add(MdBlock.Divider)
                i++
            }
            listRegex.matches(line) -> {
                val ordered = line.trimStart().first().isDigit()
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val m = listRegex.find(lines[i])
                    if (m == null || lines[i].trimStart().first().isDigit() != ordered) break
                    items.add(m.groupValues[2])
                    i++
                }
                blocks.add(MdBlock.ListBlock(ordered, items))
            }
            else -> {
                val para = mutableListOf<String>()
                while (i < lines.size) {
                    val l = lines[i]
                    val t = l.trim()
                    if (t.isEmpty() || t.startsWith("```") || headingRegex.matches(l) ||
                        listRegex.matches(l) || t.startsWith(">") ||
                        (t.length >= 3 && t.all { it == '-' || it == '*' || it == '_' })
                    ) break
                    para.add(l)
                    i++
                }
                if (para.isNotEmpty()) blocks.add(MdBlock.Paragraph(para.joinToString("\n")))
            }
        }
    }
    return blocks
}

private fun appendInline(
    b: AnnotatedString.Builder,
    text: String,
    linkColor: Color,
    codeBg: Color,
    codeFg: Color,
    baseWeight: FontWeight
) {
    var i = 0
    val n = text.length
    while (i < n) {
        val c = text[i]
        when {
            c == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    b.withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBg,
                            color = codeFg,
                            fontSize = 14.sp
                        )
                    ) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else {
                    b.append(c); i++
                }
            }
            text.startsWith("**", i) || text.startsWith("__", i) -> {
                val marker = text.substring(i, i + 2)
                val end = text.indexOf(marker, i + 2)
                if (end > i + 2) {
                    b.withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        appendInline(b, text.substring(i + 2, end), linkColor, codeBg, codeFg, FontWeight.Bold)
                    }
                    i = end + 2
                } else {
                    b.append(c); i++
                }
            }
            text.startsWith("~~", i) -> {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    b.withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        appendInline(b, text.substring(i + 2, end), linkColor, codeBg, codeFg, baseWeight)
                    }
                    i = end + 2
                } else {
                    b.append(c); i++
                }
            }
            (c == '*' || c == '_') && i + 1 < n && text[i + 1] != ' ' && text[i + 1] != c -> {
                val end = text.indexOf(c, i + 1)
                if (end > i + 1 && text[end - 1] != ' ') {
                    b.withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendInline(b, text.substring(i + 1, end), linkColor, codeBg, codeFg, baseWeight)
                    }
                    i = end + 1
                } else {
                    b.append(c); i++
                }
            }
            c == '[' -> {
                val close = text.indexOf("](", i + 1)
                val endUrl = if (close > 0) text.indexOf(')', close + 2) else -1
                if (close > 0 && endUrl > close + 2) {
                    val label = text.substring(i + 1, close)
                    val url = text.substring(close + 2, endUrl).trim()
                    b.withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)))) {
                        appendInline(b, label.ifBlank { url }, linkColor, codeBg, codeFg, baseWeight)
                    }
                    i = endUrl + 1
                } else {
                    b.append(c); i++
                }
            }
            else -> {
                b.append(c); i++
            }
        }
    }
}

@Composable
fun inlineAnnotated(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    linkColor: Color = MaterialTheme.colorScheme.primary,
    codeBg: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    codeFg: Color = MaterialTheme.colorScheme.onSurface,
    baseWeight: FontWeight = FontWeight.Normal
): AnnotatedString = remember(text, color, linkColor, codeBg, codeFg, baseWeight) {
    buildAnnotatedString {
        appendInline(this, text, linkColor, codeBg, codeFg, baseWeight)
    }
}

/** 一批同时到达的字符的入场动画，各批次独立计时、并行播放 */
private class CharAnimBatch(
    val start: Int,
    val count: Int,
    val startNanos: Long,
    val durationNanos: Long
)

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    streaming: Boolean = false,
    animStyle: String = "dots",
    animSpeed: Float = 1f,
    textAnimModes: Set<String> = setOf("fade"),
    textAnimAmplitude: Float = 1f,
    textAnimSpeed: Float = 1f
) {
    val blocks = remember(text) { parseMarkdown(text) }
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val codeFg = MaterialTheme.colorScheme.onSurface

    // 每批新到达的字单独记录起始时间，所有批次并行播放；播完自动移除
    val batches = remember { mutableStateListOf<CharAnimBatch>() }
    var clockNanos by remember { mutableLongStateOf(0L) }
    var prevLastText by remember { mutableStateOf("") }
    var prevLastKind by remember { mutableStateOf("") }
    val amp = textAnimAmplitude.coerceIn(0.2f, 2f)
    val speed = textAnimSpeed.coerceIn(0.4f, 2f)

    // 流式输出期间逐帧推进时钟；没有动画批次时不写状态，不会触发重组
    LaunchedEffect(streaming, textAnimModes, speed) {
        if (!streaming || textAnimModes.isEmpty()) {
            batches.clear()
            return@LaunchedEffect
        }
        while (isActive) {
            withFrameNanos { now ->
                if (batches.isNotEmpty()) {
                    batches.removeAll { now - it.startNanos >= it.durationNanos }
                    clockNanos = now
                }
            }
        }
    }

    // 文本变化时只把新增字符登记成新批次，不打断还在播放的旧批次
    LaunchedEffect(text, streaming, textAnimModes, speed) {
        if (!streaming) {
            prevLastText = ""
            prevLastKind = ""
            batches.clear()
            return@LaunchedEffect
        }
        // 与帧时钟对齐，避免时间基准不一致导致进度错乱
        val now = withFrameNanos { it }
        val lastBlock = blocks.lastOrNull()
        val lastText = when (lastBlock) {
            is MdBlock.Heading -> lastBlock.text
            is MdBlock.Paragraph -> lastBlock.text
            is MdBlock.ListBlock -> lastBlock.items.lastOrNull() ?: ""
            is MdBlock.Quote -> lastBlock.text
            else -> ""
        }
        val kind = lastBlock?.let { it::class.simpleName } ?: ""
        val prev = prevLastText
        val sameKind = kind == prevLastKind
        var startIdx = -1
        var added = 0
        when {
            lastText.isEmpty() -> {}
            prev.isNotEmpty() && sameKind && lastText.startsWith(prev) -> {
                added = lastText.length - prev.length
                startIdx = prev.length
            }
            lastText != prev || !sameKind -> {
                // 新段落/标题/列表项出现时，只给末尾几个字做入场动画
                added = minOf(lastText.length, 8)
                startIdx = lastText.length - added
                if (!sameKind) batches.clear()
            }
        }
        prevLastText = lastText
        prevLastKind = kind
        if (textAnimModes.isEmpty() || added <= 0 || startIdx < 0) return@LaunchedEffect
        // 一次到达的字过多时只保留最后 12 个，避免单帧塞入过多样式导致卡顿
        if (added > 12) {
            startIdx = lastText.length - 12
            added = 12
        }
        val durationNanos = (380f / speed).toInt().coerceIn(90, 1600) * 1_000_000L
        batches.add(CharAnimBatch(startIdx, added, now, durationNanos))
        // 快速生成时可能同时存在很多批次，只保留最近 32 批
        batches.removeAll { now - it.startNanos >= it.durationNanos }
        while (batches.size > 32) batches.removeAt(0)
    }

    fun animated(annotated: AnnotatedString, baseColor: Color, baseSize: TextUnit): AnnotatedString =
        if (streaming && batches.isNotEmpty()) {
            annotated.withCharAnims(baseColor, baseSize, batches, clockNanos, textAnimModes, amp)
        } else {
            annotated
        }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { blockIndex, block ->
            val isLastBlock = blockIndex == blocks.lastIndex
            val animateTail = streaming && isLastBlock
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        3 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    val annotated = inlineAnnotated(block.text, color = color, linkColor = linkColor, codeBg = codeBg, codeFg = codeFg, baseWeight = FontWeight.Bold)
                    Text(
                        text = if (animateTail) animated(annotated, color, style.fontSize) else annotated,
                        style = style.copy(color = color, fontWeight = FontWeight.Bold),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is MdBlock.Paragraph -> {
                    val style = MaterialTheme.typography.bodyLarge
                    val annotated = inlineAnnotated(block.text, color = color, linkColor = linkColor, codeBg = codeBg, codeFg = codeFg)
                    Text(
                        text = if (animateTail) animated(annotated, color, style.fontSize) else annotated,
                        style = style.copy(color = color),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is MdBlock.Code -> CodeBlock(block.lang, block.code)
                is MdBlock.ListBlock -> {
                    val style = MaterialTheme.typography.bodyLarge
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEachIndexed { idx, item ->
                            Row(verticalAlignment = Alignment.Top) {
                                Text(
                                    text = if (block.ordered) "${idx + 1}." else "•",
                                    style = style.copy(
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    modifier = Modifier.width(22.dp)
                                )
                                val annotated = inlineAnnotated(item, color = color, linkColor = linkColor, codeBg = codeBg, codeFg = codeFg)
                                val lastItem = idx == block.items.lastIndex
                                Text(
                                    text = if (animateTail && lastItem) animated(annotated, color, style.fontSize) else annotated,
                                    style = style.copy(color = color),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                is MdBlock.Quote -> {
                    val style = MaterialTheme.typography.bodyLarge
                    val quoteColor = MaterialTheme.colorScheme.onSurfaceVariant
                    val annotated = inlineAnnotated(block.text, color = quoteColor, linkColor = linkColor, codeBg = codeBg, codeFg = codeFg)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(24.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (animateTail) animated(annotated, quoteColor, style.fontSize) else annotated,
                            style = style.copy(color = quoteColor),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                MdBlock.Divider -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        if (streaming) {
            // 文字生成过程中，在末尾显示用户选择的生成动画
            GenerationAnimation(
                styleId = animStyle,
                speed = animSpeed,
                size = 18.dp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 2.dp, top = 1.dp)
            )
        }
    }
}

private fun easeOutCubic(t: Float): Float {
    val x = 1f - t
    return 1f - x * x * x
}

/** 轻微过冲的缓出曲线，用于“从下往上”时末尾略微弹一下 */
private fun easeOutBack(t: Float): Float {
    val c1 = 1.4f
    val c3 = c1 + 1f
    val x = t - 1f
    return 1f + c3 * x * x * x + c1 * x * x
}

/**
 * 给所有仍在播放动画的字符叠加用户选择的入场效果（可多选）。
 * 仅通过 SpanStyle 的颜色/字号/基线偏移实现，不影响 Markdown 排版与换行。
 */
private fun AnnotatedString.withCharAnims(
    baseColor: Color,
    baseSize: TextUnit,
    batches: List<CharAnimBatch>,
    nowNanos: Long,
    modes: Set<String>,
    amplitude: Float
): AnnotatedString {
    if (modes.isEmpty() || batches.isEmpty() || length == 0) return this
    val fade = "fade" in modes
    val rise = "rise" in modes
    val pop = "pop" in modes
    val bounce = "bounce" in modes
    val stagger = 0.45f
    val span = 1f - stagger
    return buildAnnotatedString {
        append(this@withCharAnims)
        for (batch in batches) {
            val elapsed = nowNanos - batch.startNanos
            if (elapsed >= batch.durationNanos || elapsed < 0L) continue
            val globalProgress = (elapsed.toFloat() / batch.durationNanos).coerceIn(0f, 1f)
            for (j in 0 until batch.count) {
                val idx = batch.start + j
                if (idx < 0 || idx >= length) continue
                val delay = if (batch.count <= 1) 0f else stagger * j / (batch.count - 1)
                val t = ((globalProgress - delay) / span).coerceIn(0f, 1f)
                val eased = easeOutCubic(t)
                var shiftEm = 0f
                if (rise) {
                    shiftEm += (easeOutBack(t) - 1f) * 0.32f * amplitude
                }
                if (bounce) {
                    shiftEm += kotlin.math.sin(Math.PI.toFloat() * t) * 0.22f * amplitude
                }
                val style = SpanStyle(
                    color = if (fade) baseColor.copy(alpha = baseColor.alpha * eased) else Color.Unspecified,
                    fontSize = if (pop) baseSize * (1f + 0.38f * amplitude * (1f - eased)) else TextUnit.Unspecified,
                    baselineShift = if (shiftEm != 0f) BaselineShift(shiftEm) else null
                )
                if ((fade && eased < 0.999f) || pop || shiftEm != 0f) {
                    addStyle(style, idx, idx + 1)
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(lang: String, code: String) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    val bg = MaterialTheme.colorScheme.surfaceContainerHigh
    val headerBg = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg)
                .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = lang.ifBlank { tr("markdown.code") },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                    scope.launch {
                        delay(1500)
                        copied = false
                    }
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    if (copied) AppIcons.Check else AppIcons.Copy,
                    contentDescription = if (copied) tr("markdown.copied") else tr("markdown.copy_code"),
                    tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        SelectionContainer {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text(
                    text = code.ifBlank { " " },
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        }
    }
}
