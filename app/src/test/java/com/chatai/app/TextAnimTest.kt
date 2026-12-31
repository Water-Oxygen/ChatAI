package com.chatai.app

import androidx.compose.ui.text.style.TextMotion
import com.chatai.app.ui.charAnimTransform
import com.chatai.app.ui.newTextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun textMotionAnimatedIsAvailable() {
        // 确认编译期可用的文本动画渲染模式（线性字形与亚像素定位）
        assertNotNull(TextMotion.Animated)
    }
}
