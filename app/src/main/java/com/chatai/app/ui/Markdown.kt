package com.chatai.app.ui

import com.chatai.app.util.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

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

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    streaming: Boolean = false,
    animStyle: String = "dots",
    animSpeed: Float = 1f
) {
    val blocks = remember(text) { parseMarkdown(text) }
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val codeFg = MaterialTheme.colorScheme.onSurface

    // 每次有新字到达，都让末尾的几个字重新淡入一次，形成逐字浮现的效果
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(if (streaming) text else "") {
        if (streaming) {
            reveal.snapTo(0f)
            reveal.animateTo(1f, animationSpec = tween(durationMillis = 260, easing = LinearOutSlowInEasing))
        } else {
            reveal.snapTo(1f)
        }
    }
    val progress = reveal.value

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
                        text = if (animateTail) annotated.withTailReveal(progress, color) else annotated,
                        style = style.copy(color = color, fontWeight = FontWeight.Bold),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is MdBlock.Paragraph -> {
                    val annotated = inlineAnnotated(block.text, color = color, linkColor = linkColor, codeBg = codeBg, codeFg = codeFg)
                    Text(
                        text = if (animateTail) annotated.withTailReveal(progress, color) else annotated,
                        style = MaterialTheme.typography.bodyLarge.copy(color = color),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is MdBlock.Code -> CodeBlock(block.lang, block.code)
                is MdBlock.ListBlock -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEachIndexed { idx, item ->
                            Row(verticalAlignment = Alignment.Top) {
                                Text(
                                    text = if (block.ordered) "${idx + 1}." else "•",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    modifier = Modifier.width(22.dp)
                                )
                                val annotated = inlineAnnotated(item, color = color, linkColor = linkColor, codeBg = codeBg, codeFg = codeFg)
                                val lastItem = idx == block.items.lastIndex
                                Text(
                                    text = if (animateTail && lastItem) annotated.withTailReveal(progress, color) else annotated,
                                    style = MaterialTheme.typography.bodyLarge.copy(color = color),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                is MdBlock.Quote -> {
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
                            text = if (animateTail) annotated.withTailReveal(progress, quoteColor) else annotated,
                            style = MaterialTheme.typography.bodyLarge.copy(color = quoteColor),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                MdBlock.Divider -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        if (streaming) {
            // 闪烁的白色方块光标
            val blink = rememberInfiniteTransition(label = "streamCursor")
            val cursorAlpha by blink.animateFloat(
                initialValue = 1f,
                targetValue = 0.15f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = (500f / animSpeed.coerceIn(0.5f, 1.6f)).toInt().coerceAtLeast(160),
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "cursorAlpha"
            )
            Box(
                modifier = Modifier
                    .padding(start = 2.dp, top = 1.dp)
                    .width(9.dp)
                    .height(18.dp)
                    .graphicsLayer { alpha = cursorAlpha }
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
            )
        }
    }
}

/** 把字符串末尾的若干字符按进度逐渐显现，progress 从 0 到 1 时末尾文字由淡变实 */
private fun AnnotatedString.withTailReveal(progress: Float, baseColor: Color): AnnotatedString {
    if (progress >= 0.995f || length == 0) return this
    val count = minOf(length, 8)
    val start = length - count
    return buildAnnotatedString {
        append(this@withTailReveal)
        for (i in 0 until count) {
            val f = (i + 1f) / count
            val alpha = (1f - (1f - progress) * 0.75f * f).coerceIn(0f, 1f)
            if (alpha < 0.995f) {
                addStyle(SpanStyle(color = baseColor.copy(alpha = alpha)), start + i, start + i + 1)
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
