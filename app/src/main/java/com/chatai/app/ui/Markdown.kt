package com.chatai.app.ui

import com.chatai.app.util.tr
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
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

/** 单个字的入场动画条目；startNanos 为 -1 表示还在排队，等下一帧分配开始时间 */
internal class CharAnimItem(
    val index: Int,
    val durationNanos: Long,
    val staggerNanos: Long,
    var startNanos: Long = -1L
)

/**
 * 逐字入场动画的调度状态：新到的字全部按顺序排队、每个字错开一小段时间依次开始，
 * 一个接一个连续入场，不并排、不截断、不跳字；也不会把已经显示过的字重新遮住（避免闪动）。
 * 文字来得比动画快时，只把还在排队的字整体加密间隔，始终保证顺序和完整。
 * 这里只保存普通字段，由 Compose 侧的帧循环驱动，便于单元测试。
 */
internal class CharAnimState {
    val items = ArrayList<CharAnimItem>()
    var prevPlain: String = ""
    var engaged: Boolean = false

    fun clear() {
        items.clear()
    }

    /**
     * 文字变化时调用（在组合阶段同步执行）：只对本次追加的新字符登记动画。
     * 文字被改写或缩短时清空旧动画，已显示的字直接保留，不会闪。
     */
    fun sync(
        plain: String,
        streaming: Boolean,
        modes: Set<String>,
        durationNanos: Long,
        staggerNanos: Long
    ) {
        if (modes.isEmpty() || plain.isEmpty()) {
            clear()
            prevPlain = plain
            engaged = false
            return
        }
        if (!streaming && !engaged) {
            clear()
            prevPlain = plain
            return
        }
        if (streaming) engaged = true
        val prev = prevPlain
        prevPlain = plain
        if (plain == prev) return
        if (!plain.startsWith(prev)) {
            // Markdown 重新分段、行内标记闭合等导致文字被改写或缩短：清空，不重播旧字
            clear()
            return
        }
        // 追加的所有新字（按完整字簇）都按顺序登记，逐个入场；不截断、不跳字
        val range = expandClusterRange(plain, prev.length, plain.length)
        var i = range.first
        while (i < plain.length && i <= range.last) {
            // 同一个字簇只登记一次（分块恰好切在 emoji 中间时可能与前一项重叠）
            if (items.none { it.index == i }) items.add(CharAnimItem(i, durationNanos, staggerNanos))
            i = nextClusterEnd(plain, i)
        }
    }

    /** 帧回调：给排队中的字依次分配开始时间、移除已播完的字；返回动画集合是否减少 */
    fun tick(now: Long): Boolean {
        var changed = false
        val before = items.size
        items.removeAll { it.startNanos >= 0 && now - it.startNanos >= it.durationNanos }
        if (items.size != before) changed = true
        var cursor = Long.MIN_VALUE
        for (it in items) {
            if (it.startNanos >= 0) cursor = maxOf(cursor, it.startNanos + it.staggerNanos)
        }
        for (it in items) {
            if (it.startNanos < 0) {
                val start = if (cursor == Long.MIN_VALUE) now else maxOf(now, cursor)
                it.startNanos = start
                cursor = start + it.staggerNanos
            }
        }
        // 文字来得太快、队列已经排到很后面时，只把还没开始的字整体加密间隔：
        // 仍然严格按顺序一个一个开始（不并排、不丢字），只是不会再无限拖后
        val pending = items.filter { it.startNanos > now }
        if (pending.size > 1) {
            val tail = pending.last().startNanos + pending.last().staggerNanos
            val limit = now + TEXT_ANIM_MAX_BACKLOG_NANOS
            if (tail > limit) {
                val spacing = ((limit - now) / (pending.size + 1))
                    .coerceAtLeast(TEXT_ANIM_MIN_STAGGER_NANOS)
                // 已经开始的字不动，后面的从它之后继续逐个排开
                val latestStarted = items.filter { it.startNanos in 0..now }.maxOfOrNull { it.startNanos }
                val base = if (latestStarted == now) now + spacing else now
                for ((idx, it) in pending.withIndex()) {
                    it.startNanos = base + idx * spacing
                }
            }
        }
        return changed
    }
}

/** 单个字符在某一帧的动画状态，只影响绘制，不参与排版 */
internal data class CharAnimTransform(
    val dxEm: Float = 0f,
    val dyEm: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotation: Float = 0f,
    val alpha: Float = 1f
)

private const val TEXT_ANIM_BASE_MS = 380f
private const val TEXT_ANIM_STAGGER_MS = 24f
private const val TEXT_ANIM_MAX_CHARS = 10
private const val TEXT_ANIM_MAX_BACKLOG_NANOS = 550_000_000L
private const val TEXT_ANIM_MIN_STAGGER_NANOS = 2_000_000L

private fun easeOutCubic(t: Float): Float {
    val x = 1f - t
    return 1f - x * x * x
}

/** 带回弹过冲的缓出曲线（easings.net 的 easeOutBack），让缩放和旋转带一点弹性 */
private fun easeOutBack(t: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val x = t - 1f
    return 1f + c3 * x * x * x + c1 * x * x
}

/**
 * 计算一个字符在进度 t 时的绘制变换（可多选叠加）。
 * 只改变绘制阶段的位移、缩放、旋转与透明度，不改字号或基线，
 * 因此不会触发文本重新排版，文字不会闪烁、被挤走或突然消失。
 * 曲线与思路参考了 Moving Letters（Tobias Ahlin）和 easings.net。
 */
internal fun charAnimTransform(progress: Float, modes: Set<String>, amplitude: Float): CharAnimTransform {
    if (modes.isEmpty()) return CharAnimTransform()
    val t = progress.coerceIn(0f, 1f)
    if (t >= 1f) return CharAnimTransform()
    val amp = amplitude.coerceIn(0.2f, 2f)
    val fade = "fade" in modes
    val rise = "rise" in modes
    val slide = "slide" in modes
    val pop = "pop" in modes
    val bounce = "bounce" in modes
    val spin = "rotate" in modes
    val jelly = "jelly" in modes
    val flip = "flip" in modes

    var dx = 0f
    var dy = 0f
    var scaleX = 1f
    var scaleY = 1f
    var rotation = 0f
    // 选中渐显时完全由渐显控制透明度；否则每种效果自带一个快速显现，避免字凭空出现
    var alpha = if (fade) easeOutCubic(t) else 1f
    fun appear(ramp: Float) {
        if (!fade) alpha = minOf(alpha, ramp.coerceIn(0f, 1f))
    }

    if (rise) {
        // 从下方浮上来
        dy += (1f - easeOutCubic(t)) * 0.30f * amp
        appear(easeOutCubic(t) * 2.4f)
    }
    if (slide) {
        // 从右侧滑入
        dx += (1f - easeOutCubic(t)) * 0.38f * amp
        appear(easeOutCubic(t) * 2.4f)
    }
    if (pop) {
        // 从小弹到正常大小，末尾略有过冲
        val k = 1f - 0.44f * amp * (1f - easeOutBack(t))
        scaleX *= k
        scaleY *= k
        appear(easeOutCubic(t) * 2.4f)
    }
    if (bounce) {
        // 向上跳起再落回原位
        dy -= kotlin.math.sin(Math.PI.toFloat() * t) * 0.26f * amp
        appear(t * 5f)
    }
    if (spin) {
        // 从倾斜状态旋正，末尾轻微过冲
        rotation += -16f * amp * (1f - easeOutBack(t))
        val k = 1f - 0.16f * amp * (1f - easeOutCubic(t))
        scaleX *= k
        scaleY *= k
        appear(easeOutCubic(t) * 2.4f)
    }
    if (jelly) {
        // 阻尼振荡的挤压回弹
        val decay = kotlin.math.exp(-4.5f * t)
        val osc = kotlin.math.cos(9f * t) * decay
        scaleX *= 1f + 0.24f * amp * osc
        scaleY *= 1f - 0.24f * amp * osc
        appear(easeOutCubic(t) * 2.2f)
    }
    if (flip) {
        // 纵向展开入场
        val e = easeOutBack(t)
        scaleY *= (0.06f + 0.94f * e).coerceAtLeast(0.04f)
        appear(easeOutCubic(t) * 2f)
    }
    return CharAnimTransform(
        dxEm = dx,
        dyEm = dy,
        scaleX = scaleX.coerceAtLeast(0.05f),
        scaleY = scaleY.coerceAtLeast(0.05f),
        rotation = rotation,
        alpha = alpha.coerceIn(0f, 1f)
    )
}

/** 本次新到的可见文字区间；文字不是简单追加时按末尾若干字处理 */
internal fun newTextRange(prev: String, cur: String): IntRange? {
    if (cur.isEmpty() || cur.length <= prev.length) return null
    return if (prev.isNotEmpty() && cur.startsWith(prev)) {
        prev.length until cur.length
    } else {
        maxOf(0, cur.length - TEXT_ANIM_MAX_CHARS) until cur.length
    }
}

/** 把区间扩展到完整码点，避免把代理对 / emoji 拆成两半 */
private fun expandClusterRange(text: String, start: Int, endExclusive: Int): IntRange {
    var s = start.coerceIn(0, text.length)
    var e = endExclusive.coerceIn(s, text.length)
    if (s in 1 until text.length && Character.isLowSurrogate(text[s]) && Character.isHighSurrogate(text[s - 1])) s--
    if (e in 1 until text.length && Character.isHighSurrogate(text[e - 1]) && Character.isLowSurrogate(text[e])) e++
    return s until e
}

/** 从 start 开始的完整字簇结束位置（代理对、变体选择符、组合符号、ZWJ 序列） */
private fun nextClusterEnd(text: String, start: Int): Int {
    if (start >= text.length) return text.length
    var i = start + 1
    if (Character.isHighSurrogate(text[start]) && i < text.length && Character.isLowSurrogate(text[i])) i++
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val type = Character.getType(cp)
        if (cp == 0x200D) {
            i++
            if (i < text.length) i += Character.charCount(text.codePointAt(i))
            continue
        }
        if (cp == 0xFE0F || cp == 0xFE0E ||
            type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt() ||
            type == Character.MODIFIER_SYMBOL.toInt()
        ) {
            i += Character.charCount(cp)
            continue
        }
        break
    }
    return i
}

/** 把正在播放动画的字符设为透明，由绘制层逐个按变换重绘，排版保持不变 */
private fun AnnotatedString.withMaskedChars(mask: BooleanArray): AnnotatedString {
    if (mask.size != length) return this
    var any = false
    for (b in mask) if (b) { any = true; break }
    if (!any) return this
    return buildAnnotatedString {
        append(this@withMaskedChars)
        var i = 0
        while (i < mask.size) {
            if (!mask[i]) { i++; continue }
            var j = i + 1
            while (j < mask.size && mask[j]) j++
            addStyle(SpanStyle(color = Color.Transparent), i, j)
            i = j
        }
    }
}

/**
 * 流式输出时使用的文本块：所有字符按正常排版绘制一次，只有正在播放入场动画的字符
 * 会被遮住并在绘制阶段逐字重绘（位移 / 缩放 / 旋转 / 透明度），不动排版。
 * 生成结束后仍会等最后一批动画播完再静止，不会瞬间截断。
 */
@Composable
private fun AnimatedTextBlock(
    annotated: AnnotatedString,
    style: TextStyle,
    streaming: Boolean,
    modes: Set<String>,
    amplitude: Float,
    speed: Float,
    modifier: Modifier = Modifier
) {
    val plain = annotated.text
    val anim = remember { CharAnimState() }
    var clock by remember { mutableLongStateOf(0L) }
    var maskVersion by remember { mutableIntStateOf(0) }
    val durationNanos = ((TEXT_ANIM_BASE_MS / speed) * 1_000_000f).toLong()
        .coerceIn(120_000_000L, 900_000_000L)
    val staggerNanos = ((TEXT_ANIM_STAGGER_MS / speed) * 1_000_000f).toLong()
        .coerceIn(8_000_000L, 120_000_000L)

    // 在组合阶段同步登记新字：遮罩和动画从同一帧开始，不会出现先露字再遮住的闪烁
    anim.sync(plain, streaming, modes, durationNanos, staggerNanos)

    // 帧时钟：有字在排队或播放时推进；生成结束后继续把剩下的字按顺序播完再停
    LaunchedEffect(streaming, modes, speed) {
        if (modes.isEmpty() || (!streaming && !anim.engaged)) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { now ->
                if (anim.items.isNotEmpty()) {
                    clock = now
                    if (anim.tick(now)) maskVersion++
                }
            }
            if (!streaming && anim.items.isEmpty()) break
        }
        if (!streaming) anim.engaged = false
    }

    // 只有正在排队或播放中的字才遮住，其余字始终正常绘制，不会闪动
    val masked = remember(annotated, maskVersion, streaming, modes) {
        if (anim.items.isEmpty()) annotated else annotated.withMaskedChars(maskFor(plain, anim.items))
    }

    val measurer = rememberTextMeasurer()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val singleCache = remember(plain, style, annotated) { mutableMapOf<Int, TextLayoutResult>() }

    Text(
        text = masked,
        style = style,
        modifier = modifier.drawWithContent {
            drawContent()
            val moving = anim.items
            if (moving.isEmpty() || modes.isEmpty()) return@drawWithContent
            val rt = layout ?: return@drawWithContent
            if (rt.layoutInput.text != masked) return@drawWithContent
            val now = clock
            val emPx = if (style.fontSize.isSp) style.fontSize.toPx() else rt.size.height * 0.42f
            for (item in moving) {
                val start = item.startNanos
                if (start < 0) continue
                val elapsed = now - start
                if (elapsed < 0) continue
                if (item.index !in plain.indices) continue
                val progress = (elapsed.toFloat() / item.durationNanos).coerceIn(0f, 1f)
                drawAnimatedChar(
                    rt = rt,
                    annotated = annotated,
                    plain = plain,
                    style = style,
                    index = item.index,
                    tr = charAnimTransform(progress, modes, amplitude),
                    emPx = emPx,
                    measurer = measurer,
                    cache = singleCache
                )
            }
        },
        onTextLayout = { layout = it }
    )
}

/** 正在动画中的字（按完整字簇）在文本里的位置 */
private fun maskFor(plain: String, items: List<CharAnimItem>): BooleanArray {
    val mask = BooleanArray(plain.length)
    for (item in items) {
        if (item.index !in plain.indices) continue
        val end = minOf(nextClusterEnd(plain, item.index), plain.length)
        for (i in item.index until end) mask[i] = true
    }
    return mask
}

/** 在排版好的位置上重绘单个字簇，并应用位移、缩放、旋转和透明度 */
private fun DrawScope.drawAnimatedChar(
    rt: TextLayoutResult,
    annotated: AnnotatedString,
    plain: String,
    style: TextStyle,
    index: Int,
    tr: CharAnimTransform,
    emPx: Float,
    measurer: TextMeasurer,
    cache: MutableMap<Int, TextLayoutResult>
) {
    val clusterEnd = nextClusterEnd(plain, index)
    if (clusterEnd <= index) return
    val single = cache.getOrPut(index) {
        measurer.measure(
            text = annotated.subSequence(index, clusterEnd),
            style = style.copy(textMotion = TextMotion.Animated),
            softWrap = false,
            maxLines = 1
        )
    }
    val box = rt.getBoundingBox(index)
    val baseline = rt.getLineBaseline(rt.getLineForOffset(index))
    val topLeft = Offset(box.left, baseline - single.firstBaseline)
    val pivot = Offset(box.center.x, box.center.y)
    withTransform({
        translate(tr.dxEm * emPx, tr.dyEm * emPx)
        rotate(tr.rotation, pivot)
        scale(tr.scaleX, tr.scaleY, pivot)
    }) {
        drawText(
            textLayoutResult = single,
            topLeft = topLeft,
            alpha = tr.alpha
        )
    }
}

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
    val amp = textAnimAmplitude.coerceIn(0.2f, 2f)
    val speed = textAnimSpeed.coerceIn(0.4f, 2f)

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
                    AnimatedTextBlock(
                        annotated = annotated,
                        style = style.copy(color = color, fontWeight = FontWeight.Bold),
                        streaming = animateTail,
                        modes = textAnimModes,
                        amplitude = amp,
                        speed = speed,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is MdBlock.Paragraph -> {
                    val style = MaterialTheme.typography.bodyLarge
                    val annotated = inlineAnnotated(block.text, color = color, linkColor = linkColor, codeBg = codeBg, codeFg = codeFg)
                    AnimatedTextBlock(
                        annotated = annotated,
                        style = style.copy(color = color),
                        streaming = animateTail,
                        modes = textAnimModes,
                        amplitude = amp,
                        speed = speed,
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
                                val animateItem = animateTail && lastItem
                                AnimatedTextBlock(
                                    annotated = annotated,
                                    style = style.copy(color = color),
                                    streaming = animateItem,
                                    modes = textAnimModes,
                                    amplitude = amp,
                                    speed = speed,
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
                        AnimatedTextBlock(
                            annotated = annotated,
                            style = style.copy(color = quoteColor),
                            streaming = animateTail,
                            modes = textAnimModes,
                            amplitude = amp,
                            speed = speed,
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
