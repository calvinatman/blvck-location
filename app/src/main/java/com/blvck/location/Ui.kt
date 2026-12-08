package com.blvck.location

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Black / white only palette. dark = Ambient mode, !dark = Light mode */
class Pal(
    val dark: Boolean,
    val bg: Color,
    val ink: Color,
    val card: Color,
    val line: Color,
    val sub: Color
)

@Composable
fun rememberPal(dark: Boolean): Pal {
    val bg by animateColorAsState(if (dark) Color.Black else Color.White, tween(600), label = "bg")
    val ink by animateColorAsState(if (dark) Color.White else Color.Black, tween(600), label = "ink")
    val card by animateColorAsState(if (dark) Color(0xFF0C0C0C) else Color(0xFFF5F5F5), tween(600), label = "card")
    val line by animateColorAsState(if (dark) Color(0x33FFFFFF) else Color(0x22000000), tween(600), label = "line")
    val sub by animateColorAsState(if (dark) Color(0x99FFFFFF) else Color(0x99000000), tween(600), label = "sub")
    return Pal(dark, bg, ink, card, line, sub)
}

@Composable
fun Ambient(p: Pal) {
    val t = rememberInfiniteTransition(label = "amb")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, 0f, infiniteRepeatable(tween(13000, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(p.bg)
        val w = size.width
        val h = size.height
        drawRect(Brush.radialGradient(listOf(p.ink.copy(alpha = 0.14f), Color.Transparent), center = Offset(w * a, h * 0.2f), radius = w * 1.1f))
        drawRect(Brush.radialGradient(listOf(p.ink.copy(alpha = 0.10f), Color.Transparent), center = Offset(w * b, h * 0.85f), radius = w))
    }
}

@Composable
fun PulseRings(color: Color, active: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "pulse")
    val ph by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearOutSlowInEasing)), label = "ph")
    Canvas(modifier) {
        if (active) {
            for (i in 0..1) {
                val q = (ph + i * 0.5f) % 1f
                drawCircle(
                    color.copy(alpha = (1f - q) * 0.55f),
                    radius = size.minDimension / 2f * (0.35f + q * 0.65f),
                    style = Stroke(width = 2.5f)
                )
            }
        }
    }
}

@Composable
fun Mark(color: Color, dp: Dp) {
    val t = rememberInfiniteTransition(label = "mark")
    val r by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "r")
    val k by t.animateFloat(0.92f, 1.06f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "k")
    Canvas(Modifier.size(dp)) {
        val s = this.size.minDimension
        rotate(r) {
            drawCircle(color, radius = s / 2.2f, style = Stroke(width = s * 0.03f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(s * 0.06f, s * 0.05f))))
        }
        drawCircle(color, radius = s / 3.4f * k, style = Stroke(width = s * 0.05f))
        drawCircle(color, radius = s / 9f)
    }
}

@Composable
fun AnimTitle(text: String, color: Color, size: Int, spacing: Int) {
    Row {
        text.forEachIndexed { i, ch ->
            val a = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                delay(i * 60L)
                a.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
            }
            Text(
                ch.toString(), color = color, fontSize = size.sp,
                fontWeight = FontWeight.Black, letterSpacing = spacing.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = a.value.coerceIn(0f, 1f)
                    translationY = (1f - a.value) * 60f
                    scaleX = 0.6f + 0.4f * a.value
                    scaleY = 0.6f + 0.4f * a.value
                }
            )
        }
    }
}

@Composable
fun Reveal(delayMs: Long, content: @Composable () -> Unit) {
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(delayMs)
        on = true
    }
    AnimatedVisibility(
        visible = on,
        enter = fadeIn(tween(500)) + slideInVertically(tween(600)) { it / 3 }
    ) { content() }
}

@Composable
fun Modifier.bounce(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(
        if (pressed) 0.93f else 1f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "bounce"
    )
    return this.scale(s).clickable(interactionSource = src, indication = null, onClick = onClick)
}

@Composable
fun BigButton(p: Pal, text: String, filled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (filled) p.ink else Color.Transparent, tween(400), label = "bbg")
    val fg by animateColorAsState(if (filled) p.bg else p.ink, tween(400), label = "bfg")
    Box(
        modifier
            .bounce(onClick)
            .height(58.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(1.5.dp, p.ink, RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontWeight = FontWeight.Black, letterSpacing = 3.sp, fontSize = 15.sp)
    }
}

@Composable
fun PermRow(p: Pal, title: String, sub: String, ok: Boolean) {
    val fill by animateColorAsState(if (ok) p.ink else Color.Transparent, tween(400), label = "pf")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(p.card.copy(alpha = 0.85f))
            .border(1.dp, p.line, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(sub, color = p.sub, fontSize = 12.sp)
        }
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(fill).border(1.5.dp, p.ink, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (ok) Text("✓", color = p.bg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun LiveDot(p: Pal, active: Boolean) {
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        PulseRings(p.ink, active, Modifier.fillMaxSize())
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (active) p.ink else p.sub))
    }
}

@Composable
fun ThemeBtn(p: Pal, onClick: () -> Unit) {
    val rot by animateFloatAsState(
        if (p.dark) 180f else 0f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow),
        label = "rot"
    )
    Box(
        Modifier
            .size(54.dp)
            .bounce(onClick)
            .clip(CircleShape)
            .background(p.card.copy(alpha = 0.94f))
            .border(1.dp, p.line, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(22.dp).graphicsLayer { rotationZ = rot }) {
            drawCircle(p.ink, style = Stroke(3f))
            drawArc(p.ink, 90f, 180f, true)
        }
    }
}
