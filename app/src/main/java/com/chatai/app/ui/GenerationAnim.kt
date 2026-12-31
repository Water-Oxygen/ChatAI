package com.chatai.app.ui

import com.chatai.app.util.tr
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

data class GenAnimOption(val id: String, val label: String, val desc: String)

val GenAnimOptions = listOf(
    GenAnimOption("dots", "genanim.dots.label", "genanim.dots.desc"),
    GenAnimOption("wave", "genanim.wave.label", "genanim.wave.desc"),
    GenAnimOption("orbit", "genanim.orbit.label", "genanim.orbit.desc"),
    GenAnimOption("pulse", "genanim.pulse.label", "genanim.pulse.desc"),
    GenAnimOption("sparkle", "genanim.sparkle.label", "genanim.sparkle.desc")
)

data class TextAnimOption(val id: String, val label: String)

/** 文字生成动画，可多选；同一段文字可以同时叠加多种效果 */
val TextAnimOptions = listOf(
    TextAnimOption("fade", "textanim.fade.label"),
    TextAnimOption("rise", "textanim.rise.label"),
    TextAnimOption("slide", "textanim.slide.label"),
    TextAnimOption("pop", "textanim.pop.label"),
    TextAnimOption("bounce", "textanim.bounce.label"),
    TextAnimOption("rotate", "textanim.rotate.label"),
    TextAnimOption("jelly", "textanim.jelly.label"),
    TextAnimOption("flip", "textanim.flip.label")
)

fun genAnimLabel(id: String): String =
    tr((GenAnimOptions.firstOrNull { it.id == id } ?: GenAnimOptions.first()).label)

/** 模型生成文字时的加载动画，可在设置中自定义样式与速度 */
@Composable
fun GenerationAnimation(
    styleId: String,
    speed: Float = 1f,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 24.dp
) {
    val sp = speed.coerceIn(0.5f, 1.6f)
    when (styleId) {
        "wave" -> WaveAnim(sp, color, modifier, size)
        "orbit" -> OrbitAnim(sp, color, modifier, size)
        "pulse" -> PulseAnim(sp, color, modifier, size)
        "sparkle" -> SparkleAnim(sp, color, modifier, size)
        else -> DotsAnim(sp, color, modifier, size)
    }
}

@Composable
private fun DotsAnim(sp: Float, color: Color, modifier: Modifier, size: Dp) {
    val duration = (460f / sp).toInt().coerceAtLeast(120)
    val transition = rememberInfiniteTransition(label = "genDots")
    val dot = size / 3.4f
    Row(
        modifier = modifier.height(size),
        horizontalArrangement = Arrangement.spacedBy(dot / 3.2f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { index ->
            val scale by transition.animateFloat(
                initialValue = 0.42f,
                targetValue = 1.15f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = duration, delayMillis = index * (duration / 4), easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "genDot$index"
            )
            Box(
                modifier = Modifier
                    .size(dot)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = 0.4f + 0.6f * ((scale - 0.42f) / 0.73f).coerceIn(0f, 1f)
                    }
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun WaveAnim(sp: Float, color: Color, modifier: Modifier, size: Dp) {
    val duration = (520f / sp).toInt().coerceAtLeast(120)
    val transition = rememberInfiniteTransition(label = "genWave")
    val barW = size / 8f
    Row(
        modifier = modifier.height(size),
        horizontalArrangement = Arrangement.spacedBy(barW / 1.6f),
        verticalAlignment = Alignment.Bottom
    ) {
        repeat(5) { index ->
            val h by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = duration, delayMillis = index * (duration / 7), easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "genBar$index"
            )
            Box(
                modifier = Modifier
                    .width(barW)
                    .height(size)
                    .graphicsLayer {
                        scaleY = h
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}

@Composable
private fun OrbitAnim(sp: Float, color: Color, modifier: Modifier, size: Dp) {
    val duration = (1100f / sp).toInt().coerceAtLeast(200)
    val transition = rememberInfiniteTransition(label = "genOrbit")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = duration, easing = LinearEasing), RepeatMode.Restart),
        label = "genOrbitAngle"
    )
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension * 0.34f
        val cr = this.size.minDimension * 0.08f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(color.copy(alpha = 0.25f), radius = cr * 0.8f, center = center)
        repeat(3) { i ->
            val deg = angle + i * 120f
            val rad = Math.toRadians(deg.toDouble())
            val p = Offset(
                center.x + (r * cos(rad)).toFloat(),
                center.y + (r * sin(rad)).toFloat()
            )
            drawCircle(color.copy(alpha = 0.45f + 0.55f * ((i + 1) / 3f)), radius = cr, center = p)
        }
    }
}

@Composable
private fun PulseAnim(sp: Float, color: Color, modifier: Modifier, size: Dp) {
    val duration = (1200f / sp).toInt().coerceAtLeast(240)
    val transition = rememberInfiniteTransition(label = "genPulse")
    val p1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = duration, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "genPulse1"
    )
    val p2 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(durationMillis = duration, delayMillis = duration / 2, easing = FastOutSlowInEasing),
            RepeatMode.Restart
        ),
        label = "genPulse2"
    )
    Canvas(modifier = modifier.size(size)) {
        val maxR = this.size.minDimension * 0.46f
        fun ring(p: Float) {
            val r = maxR * (0.18f + 0.82f * p)
            drawCircle(
                color = color.copy(alpha = (0.85f * (1f - p)).coerceIn(0f, 1f)),
                radius = r,
                style = Stroke(width = this.size.minDimension * 0.09f, cap = StrokeCap.Round)
            )
        }
        ring(p2)
        ring(p1)
        drawCircle(color, radius = this.size.minDimension * 0.1f)
    }
}

@Composable
private fun SparkleAnim(sp: Float, color: Color, modifier: Modifier, size: Dp) {
    val transition = rememberInfiniteTransition(label = "genSparkle")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = (2400f / sp).toInt().coerceAtLeast(400), easing = LinearEasing), RepeatMode.Restart),
        label = "genSparkleAngle"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(durationMillis = (620f / sp).toInt().coerceAtLeast(140), easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "genSparkleScale"
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(
            AppIcons.Sparkle,
            contentDescription = null,
            tint = color.copy(alpha = (pulse - 0.72f).coerceIn(0.55f, 1f)),
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    rotationZ = angle
                    scaleX = pulse
                    scaleY = pulse
                }
        )
    }
}
