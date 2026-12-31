package com.chatai.app

import androidx.compose.ui.text.style.TextMotion
import com.chatai.app.ui.CharAnimState
import com.chatai.app.ui.charAnimTransform
import com.chatai.app.ui.newTextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextAnimTest {

    private val allModes = listOf("fade", "rise", "slide", "pop", "bounce", "rotate", "jelly", "flip")

    @Test
    fun finishedProgressIsIdentityForEveryMode() {
        for (mode in allModes) {
            for (progress in listOf(1f, 1.4f)) {
                val tr = charAnimTransform(progress, setOf(mode), 1f)
                assertEquals(0f, tr.dxEm, 0.0001f)
                assertEquals(0f, tr.dyEm, 0.0001f)
                assertEquals(1f, tr.scaleX, 0.0001f)
                assertEquals(1f, tr.scaleY, 0.0001f)
                assertEquals(0f, tr.rotation, 0.0001f)
                assertEquals(1f, tr.alpha, 0.0001f)
            }
        }
    }

    @Test
    fun eachEffectStartsInExpectedDirection() {
        assertEquals(0f, charAnimTransform(0f, setOf("fade"), 1f).alpha, 0.0001f)

        val rise = charAnimTransform(0f, setOf("rise"), 1f)
        assertTrue(rise.dyEm > 0f)
        assertTrue(charAnimTransform(0.5f, setOf("rise"), 1f).dyEm in 0f..rise.dyEm)

        val slide = charAnimTransform(0f, setOf("slide"), 1f)
        assertTrue(slide.dxEm > 0f)

        val pop = charAnimTransform(0f, setOf("pop"), 1f)
        assertTrue(pop.scaleX < 1f && pop.scaleY < 1f && pop.alpha < 1f)

        val bounce = charAnimTransform(0.3f, setOf("bounce"), 1f)
        assertTrue(bounce.dyEm < 0f)
        assertTrue(charAnimTransform(0.95f, setOf("bounce"), 1f).dyEm in -0.06f..0f)

        val spin = charAnimTransform(0f, setOf("rotate"), 1f)
        assertTrue(spin.rotation < 0f)
        assertTrue(spin.alpha < 1f)

        val jelly = charAnimTransform(0f, setOf("jelly"), 1f)
        assertTrue(jelly.scaleX > 1f && jelly.scaleY < 1f)

        val flip = charAnimTransform(0f, setOf("flip"), 1f)
        assertTrue(flip.scaleY < 0.2f && flip.scaleY > 0f)
    }

    @Test
    fun effectsCanStackAndAmplitudeScalesThem() {
        val weak = charAnimTransform(0f, setOf("rise", "pop", "slide"), 0.5f)
        val strong = charAnimTransform(0f, setOf("rise", "pop", "slide"), 1.5f)
        assertTrue(strong.dyEm > weak.dyEm && strong.dyEm > 0f)
        assertTrue(strong.dxEm > weak.dxEm && strong.dxEm > 0f)
        assertTrue(strong.scaleX < weak.scaleX && weak.scaleX < 1f)

        // 渐显时透明度仍由渐显曲线控制
        val fadeOnly = charAnimTransform(0.5f, setOf("fade"), 1f)
        val fadeWithPop = charAnimTransform(0.5f, setOf("fade", "pop"), 1f)
        assertEquals(fadeOnly.alpha, fadeWithPop.alpha, 0.0001f)
        assertTrue(fadeWithPop.scaleX != fadeOnly.scaleX)
    }

    @Test
    fun amplitudeAndSpeedInputsAreClamped() {
        val low = charAnimTransform(0f, setOf("rise"), 0f)
        val high = charAnimTransform(0f, setOf("rise"), 9f)
        assertTrue(low.dyEm > 0f)
        assertTrue(high.dyEm > low.dyEm)
    }

    @Test
    fun newTextRangeHandlesAppendAndRewrite() {
        assertNull(newTextRange("你好", "你好"))
        assertNull(newTextRange("你好", "你"))
        assertNull(newTextRange("你好", ""))

        val appended = newTextRange("你好", "你好世界")
        assertNotNull(appended)
        assertEquals(2 until 4, appended)

        // 行内标记闭合导致可见文字不是简单追加时，回退为末尾若干字
        val rewritten = newTextRange("abc", "XYZW")
        assertNotNull(rewritten)
        assertEquals(0 until 4, rewritten)

        // 首次出现的长文本只取末尾，避免整段一起动
        val fresh = newTextRange("", "0123456789abcdef")
        assertEquals(6 until 16, fresh)
    }


    @Test
    fun eachNewCharGetsItsOwnSequentialStartTime() {
        val state = CharAnimState()
        val dur = 380_000_000L
        val stagger = 24_000_000L
        state.sync("你好世界", streaming = true, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
        assertEquals(4, state.items.size)
        assertTrue(state.items.all { it.startNanos == -1L })

        val t0 = 1_000_000_000L
        state.tick(t0)
        assertEquals(listOf(t0, t0 + stagger, t0 + 2 * stagger, t0 + 3 * stagger), state.items.map { it.startNanos })

        // 流式过程中再来一批字：排在上一批后面，不打断、不重叠
        state.sync("你好世界，再见", streaming = true, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
        assertEquals(7, state.items.size)
        val t1 = t0 + 10_000_000L
        state.tick(t1)
        assertEquals(listOf(t0, t0 + stagger, t0 + 2 * stagger, t0 + 3 * stagger, t0 + 4 * stagger, t0 + 5 * stagger, t0 + 6 * stagger), state.items.map { it.startNanos })

        // 播完后移除
        state.tick(t0 + 10 * stagger + dur)
        assertTrue(state.items.isEmpty())
    }

    @Test
    fun rewritingTextDoesNotReplayOrFlickerExistingChars() {
        val state = CharAnimState()
        val dur = 380_000_000L
        val stagger = 24_000_000L
        state.sync("abc", streaming = true, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
        assertEquals(3, state.items.size)
        // 行内标记闭合等导致文字被改写：旧字不再播放动画
        state.sync("XYZW", streaming = true, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
        assertTrue(state.items.isEmpty())
        // 缩短同理
        state.sync("XYZ", streaming = true, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
        assertTrue(state.items.isEmpty())
        // 只在真正追加的新字上登记
        state.sync("XYZ新字", streaming = true, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
        assertEquals(listOf(3, 4), state.items.map { it.index })
    }

    @Test
    fun staticHistoryTextNeverAnimates() {
        val state = CharAnimState()
        val dur = 380_000_000L
        val stagger = 24_000_000L
        state.sync("历史消息内容", streaming = false, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
        assertTrue(state.items.isEmpty())
        assertFalse(state.engaged)
        // 没有选中任何动画时也不登记
        state.sync("新内容", streaming = true, modes = emptySet(), durationNanos = dur, staggerNanos = stagger)
        assertTrue(state.items.isEmpty())
    }

    @Test
    fun everyNewCharIsRegisteredEvenWhenABigChunkArrives() {
        val state = CharAnimState()
        val dur = 380_000_000L
        val stagger = 24_000_000L
        val chunk = "一二三四五六七八九十甲乙丙丁戊己庚辛壬癸"
        state.sync(chunk, streaming = true, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
        // 一次来 20 个字，全部都要播动画，不能只留末尾几个
        assertEquals((0 until chunk.length).toList(), state.items.map { it.index })
    }

    @Test
    fun fastTextKeepsEveryCharInOrderWithoutDroppingAny() {
        val state = CharAnimState()
        val dur = 380_000_000L
        val stagger = 24_000_000L
        val t0 = 1_000_000_000L
        var text = ""
        // 每帧都来 4 个字，远快于逐字排程：不能丢字，也不能并排同时开始
        repeat(12) { round ->
            text += "abcd"
            state.sync(text, streaming = true, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
            state.tick(t0 + round * 16_000_000L)
        }
        // 所有 48 个字都还在排队或播放中，一个都不少
        assertEquals((0 until 48).toList(), state.items.map { it.index })
        // 开始时间严格递增，始终是一个接一个
        val starts = state.items.map { it.startNanos }
        for (i in 1 until starts.size) assertTrue("第 $i 个字应排在前一个字之后", starts[i] > starts[i - 1])
        // 队列不会无限拖后：最后一个字不会排到很久以后
        assertTrue("最后一字不会排到很久以后", starts.last() <= t0 + 12 * 16_000_000L + 600_000_000L)
        // 全部都会播完并清理
        state.tick(starts.last() + dur + 1)
        assertTrue(state.items.isEmpty())
    }

    @Test
    fun emojiClustersAreNotSplitByAnimation() {
        val state = CharAnimState()
        val dur = 380_000_000L
        val stagger = 24_000_000L
        val text = "你好😀吗"
        state.sync(text, streaming = true, modes = setOf("fade"), durationNanos = dur, staggerNanos = stagger)
        // 代理对作为一个整体，仅登记一次
        val emojiIndex = text.indexOf("😀")
        assertTrue(state.items.none { it.index == emojiIndex + 1 })
        assertTrue(state.items.any { it.index == emojiIndex })
    }

    @Test
    fun textMotionAnimatedIsAvailable() {
        // 确认编译期可用的文本动画渲染模式（线性字形与亚像素定位）
        assertNotNull(TextMotion.Animated)
    }
}
