package com.agrim.focuslock

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF0E1116)
val CardBg = Color(0xFF171B23)
val Track = Color(0xFF232836)
val Accent = Color(0xFF7C6CFF)
val Accent2 = Color(0xFF3DDBC8)
val Green = Color(0xFF6EE7A0)
val Warn = Color(0xFFFF6B6B)
val Amber = Color(0xFFFFB74D)
val Muted = Color(0xFF8B93A5)
val TextHi = Color(0xFFF2F4F8)

val FocusColors = listOf(Accent, Accent2)
val BreakColors = listOf(Accent2, Green)
val LimitColors = listOf(Warn, Amber)

@Composable
fun FocusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Bg,
            surface = CardBg,
            onSurface = TextHi,
            onBackground = TextHi
        )
    ) {
        Surface(color = Bg, contentColor = TextHi, modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

fun fmt(ms: Long): String {
    val s = (ms + 999) / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

fun fmtDur(ms: Long): String {
    val h = ms / 3_600_000
    val m = (ms % 3_600_000) / 60_000
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

@Composable
fun Ring(
    progress: Float,
    diameter: Dp,
    colors: List<Color> = FocusColors,
    content: @Composable ColumnScope.() -> Unit
) {
    val p by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(500, easing = LinearEasing),
        label = "ring"
    )
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.07f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(
                color = Track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (p > 0.001f) {
                drawArc(
                    brush = Brush.linearGradient(colors),
                    startAngle = -90f,
                    sweepAngle = 360f * p,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Accent else CardBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            text,
            color = if (selected) Color.White else Muted,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun BigButton(text: String, filled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(32.dp)
    val bg = if (filled) Modifier.background(Brush.horizontalGradient(listOf(Accent, Accent2)))
    else Modifier.background(CardBg)
    Box(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(shape)
            .then(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = if (filled) Bg else TextHi
        )
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(CardBg)
            .padding(16.dp),
        content = content
    )
}

/** − / + buttons, and tap the number to type an exact value. */
@Composable
fun Stepper(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    step: Int,
    unit: String,
    onChange: (Int) -> Unit
) {
    var dialog by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
        Pill("−", false) { onChange((value - step).coerceAtLeast(min)) }
        Box(
            Modifier
                .width(92.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { dialog = true }
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("$value$unit", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Pill("+", false) { onChange((value + step).coerceAtMost(max)) }
    }
    if (dialog) {
        var text by remember { mutableStateOf(value.toString()) }
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text("Set $label ($min to $max)") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { t -> text = t.filter { ch -> ch.isDigit() }.take(4) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    text.toIntOrNull()?.let { onChange(it.coerceIn(min, max)) }
                    dialog = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text("Cancel") } }
        )
    }
}
