package com.agrim.focuslock

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun appLabel(c: Context, pkg: String): String = try {
    c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) {
    pkg
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Panel(modifier) {
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Muted, fontSize = 13.sp)
    }
}

@Composable
fun StatsScreen(now: Long) {
    val ctx = LocalContext.current
    var goal by remember { mutableIntStateOf(Store.int(ctx, "goal_min", 30)) }
    val data = remember(now / 2000, goal) {
        Store.settle(ctx, true)
        computeStats(ctx)
    }
    val goalMs = goal * 60_000L

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Text("Stats", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Your focus, day by day.", color = Muted)
        Spacer(Modifier.height(20.dp))

        // Today + streak
        Panel {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Ring(
                    data.todayMs.toFloat() / goalMs,
                    130.dp,
                    if (data.todayMs >= goalMs) BreakColors else FocusColors
                ) {
                    Text(fmtDur(data.todayMs), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("of ${goal}m", color = Muted, fontSize = 12.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("🔥 ${data.streak}", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Text("day streak", color = Muted)
                    Spacer(Modifier.height(6.dp))
                    Text("Best: ${data.best}", color = Muted, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                if (data.todayMs >= goalMs) "Daily goal reached today ✅"
                else "${fmtDur(goalMs - data.todayMs)} to go to hit today's goal",
                color = Muted,
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(12.dp))

        Panel {
            Stepper("Daily goal", goal, 5, 480, 5, " min") {
                goal = it
                Store.setInt(ctx, "goal_min", it)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "A day counts toward your streak when you focus at least this long.",
                color = Muted,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(12.dp))

        // Week chart
        val maxMs = maxOf(goalMs, data.week.maxOf { it.focusMs }).coerceAtLeast(1L)
        Panel {
            Text("This week", fontWeight = FontWeight.Bold)
            Text("${fmtDur(data.weekMs)} focused", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().height(140.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                data.week.forEach { d ->
                    val h = if (d.focusMs <= 0L) 4f
                    else maxOf(6f, d.focusMs.toFloat() / maxMs * 90f)
                    val met = d.focusMs >= goalMs
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        if (d.focusMs > 0) {
                            Text("${d.focusMs / 60_000}", fontSize = 11.sp, color = Muted)
                        }
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier
                                .width(22.dp)
                                .height(h.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (met) Brush.verticalGradient(listOf(Accent2, Accent))
                                    else Brush.verticalGradient(
                                        listOf(Color(0xFF3A4058), Color(0xFF2E3447))
                                    )
                                )
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "MTWTFSS"[d.date.dayOfWeek.value - 1].toString(),
                            fontSize = 12.sp,
                            color = if (d.isToday) TextHi else Muted,
                            fontWeight = if (d.isToday) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("Numbers are minutes. Colored bars hit your goal.", color = Muted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(12.dp))

        // Tiles
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(fmtDur(data.totalMs), "focus all time", Modifier.weight(1f))
            StatTile("${data.sessionsTotal}", "sessions finished", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("${data.sessionsWeek}", "sessions this week", Modifier.weight(1f))
            StatTile("${data.attemptsToday}", "blocked tries today", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))

        // Last 28 days
        Panel {
            Text("Last 28 days", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            data.month.chunked(7).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { d ->
                        val ratio = (d.focusMs.toFloat() / goalMs).coerceIn(0f, 1f)
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (d.focusMs <= 0L) Track
                                    else Accent.copy(alpha = 0.3f + 0.7f * ratio)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${d.date.dayOfMonth}",
                                fontSize = 11.sp,
                                color = if (ratio > 0.5f) Color.White else Muted,
                                fontWeight = if (d.isToday) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(12.dp))

        UsageSections()

        // Most blocked apps
        Panel {
            Text("Most blocked", fontWeight = FontWeight.Bold)
            Text("${data.attemptsTotal} tries all time", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            if (data.topApps.isEmpty()) {
                Text("Nothing yet. Start a focus session!", color = Muted)
            } else {
                data.topApps.forEach { (pkg, n) ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(appLabel(ctx, pkg), Modifier.weight(1f))
                        Text("$n×", color = Muted)
                    }
                }
            }
        }
        if (data.exits.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Panel {
                Text("Emergency exits", fontWeight = FontWeight.Bold)
                Text("${data.exits.size} total. Your latest reasons:", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                data.exits.takeLast(3).reversed().forEach { (ms, why) ->
                    Text(
                        "${fmtShort(ms)} · $why",
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun fmtShort(ms: Long): String =
    DateTimeFormatter.ofPattern("MMM d").format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
