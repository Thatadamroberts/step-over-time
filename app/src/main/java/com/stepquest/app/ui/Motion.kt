package com.stepquest.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Squishes slightly while pressed, springing back on release. Pass the same source to clickable(). */
fun Modifier.pressSquish(source: MutableInteractionSource): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.93f else 1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium), label = "squish")
    graphicsLayer { scaleX = s; scaleY = s }
}

/**
 * Briefly glows when [key] changes (not on first show), so a change caused by a button press is
 * impossible to miss: equipment swaps, stat changes, claimed quests.
 */
fun Modifier.flashOnChange(key: Any?, color: Color = Color(0xFFFFD86B)): Modifier = composed {
    val glow = remember { Animatable(0f) }
    var first by remember { androidx.compose.runtime.mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first) { first = false; return@LaunchedEffect }
        glow.snapTo(1f)
        delay(350)
        glow.animateTo(0f, tween(1300, easing = FastOutSlowInEasing))
    }
    drawWithContent {
        drawContent()
        if (glow.value > 0.01f) {
            drawRoundRect(color.copy(alpha = 0.28f * glow.value), cornerRadius = CornerRadius(6.dp.toPx()), blendMode = BlendMode.Plus)
            drawRoundRect(color.copy(alpha = 0.9f * glow.value), cornerRadius = CornerRadius(6.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
    }
}

/** A number that rolls to its new value instead of jumping. */
@Composable
fun RollingNumber(value: Int, size: TextUnit, color: Color, bold: Boolean = true, format: (Int) -> String = { n(it) }) {
    val shown by animateIntAsState(value, tween(650, easing = FastOutSlowInEasing), label = "roll")
    T(format(shown), size, color, bold = bold, maxLines = 1)
}

/** A stat value that flashes and shows "+3" / "-2" for a moment when it changes. */
@Composable
fun StatValue(value: Int, size: TextUnit = 13.sp) {
    var last by remember { mutableIntStateOf(value) }
    val delta = remember { Animatable(0f) }
    var shownDelta by remember { mutableIntStateOf(0) }
    LaunchedEffect(value) {
        if (value != last) {
            shownDelta = value - last
            last = value
            delta.snapTo(1f)
            delay(1800)
            delta.animateTo(0f, tween(700))
        }
    }
    val color = when {
        delta.value > 0.01f && shownDelta > 0 -> androidx.compose.ui.graphics.lerp(Sq.text, Color(0xFF7CFF8A), delta.value)
        delta.value > 0.01f && shownDelta < 0 -> androidx.compose.ui.graphics.lerp(Sq.text, Color(0xFFFF6A5A), delta.value)
        else -> Sq.text
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (delta.value > 0.01f && shownDelta != 0)
            T((if (shownDelta > 0) "+" else "") + shownDelta + " ", (size.value - 2).sp, color.copy(alpha = delta.value), bold = true,
                modifier = Modifier.graphicsLayer { translationY = -6f * (1 - delta.value) })
        T(value.toString(), size, color, bold = delta.value > 0.01f)
    }
}

/** Gentle pulse whenever [count] goes up (e.g. new actions earned). */
fun Modifier.pulseOnIncrease(count: Int): Modifier = composed {
    var last by remember { mutableIntStateOf(count) }
    val s = remember { Animatable(1f) }
    LaunchedEffect(count) {
        if (count > last) {
            s.snapTo(1.25f)
            s.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessLow))
        }
        last = count
    }
    graphicsLayer { scaleX = s.value; scaleY = s.value }
}

/**
 * Achievement banner: drops in with a springy overshoot, the star spins up and keeps glinting,
 * a gold shine sweeps across, and sparkles burst outward. Calls [onDone] when it has left.
 */
@Composable
fun TrophyBanner(title: String, body: String?, reward: Int, onDone: () -> Unit) {
    val drop = remember { Animatable(-1f) }       // -1 = above the screen, 0 = resting
    val scale = remember { Animatable(0.6f) }
    val spin = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    val shine = remember { Animatable(-0.3f) }
    val alpha = remember { Animatable(1f) }
    val seed = remember { Random.nextInt() }
    LaunchedEffect(Unit) {
        launch { drop.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow)) }
        launch { scale.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow)) }
        launch { spin.animateTo(720f, tween(1100, easing = FastOutSlowInEasing)) }
        launch { delay(150); burst.animateTo(1f, tween(1100, easing = LinearEasing)) }
        launch { delay(350); shine.animateTo(1.3f, tween(900, easing = FastOutSlowInEasing)) }
        delay(3600)
        launch { alpha.animateTo(0f, tween(450)) }
        drop.animateTo(-1.2f, tween(450, easing = FastOutSlowInEasing))
        onDone()
    }
    val glint by rememberInfiniteTransition(label = "glint").animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "g")

    Box(Modifier.fillMaxWidth().padding(bottom = 10.dp).graphicsLayer {
        translationY = drop.value * 260.dp.toPx(); scaleX = scale.value; scaleY = scale.value; this.alpha = alpha.value
    }) {
        Row(
            Modifier.fillMaxWidth().mmoFrame(Interior.Bronze, band = 3.dp, seed = 12)
                .drawWithContent {
                    drawContent()
                    // Shine sweeping across the plaque.
                    val x = shine.value * size.width
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color(0x66FFF3C0), Color.Transparent),
                        start = Offset(x - 60.dp.toPx(), 0f), end = Offset(x + 60.dp.toPx(), size.height)), blendMode = BlendMode.Plus)
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) { // soft halo behind the star
                    drawCircle(Brush.radialGradient(listOf(Color(0x88FFD86B), Color.Transparent)), radius = size.minDimension * 0.6f * glint)
                }
                Icon("star", 40.dp, Modifier.graphicsLayer { rotationZ = spin.value; scaleX = glint; scaleY = glint })
            }
            Column(Modifier.padding(start = 10.dp)) {
                T("ACHIEVEMENT UNLOCKED", 10.sp, Color(0xFFFFE08A), bold = true, serif = false)
                T(title, 18.sp, Sq.gold, bold = true)
                body?.let { T(it, 12.sp, Sq.text) }
                if (reward > 0) T("+${n(reward)} gold", 12.sp, Color(0xFFFFD86B), bold = true)
            }
        }
        // Sparkle burst radiating from the star.
        Canvas(Modifier.matchParentSize()) {
            if (burst.value <= 0f || burst.value >= 1f) return@Canvas
            val c = Offset(14.dp.toPx() + 26.dp.toPx(), size.height / 2)
            val rnd = Random(seed)
            repeat(18) {
                val ang = rnd.nextFloat() * 2 * PI.toFloat()
                val dist = (40 + rnd.nextFloat() * 120).dp.toPx() * burst.value
                val p = Offset(c.x + cos(ang) * dist, c.y + sin(ang) * dist * 0.6f)
                val a = 1f - burst.value
                drawCircle(Color(0xFFFFE79A).copy(alpha = a), (2 + rnd.nextFloat() * 3).dp.toPx() * (1 - burst.value * 0.5f), p, blendMode = BlendMode.Plus)
            }
        }
    }
}

@Suppress("unused") private val keepAlign = TextAlign.Center
