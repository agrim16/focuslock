package com.agrim.focuslock

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

fun barColor(ratio: Float): Color = when {
    ratio >= 1f -> Warn
    ratio >= 0.7f -> Amber
    else -> Accent2
}

@Composable
fun Bar(frac: Float, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Track)
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(frac.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(4.dp))
                .background(color)
        )
    }
}

/** Per-day, per-app usage for the last [days] days. Refreshes every few seconds while visible. */
@Composable
fun rememberUsage(days: Int): State<Map<LocalDate, Map<String, Long>>> {
    val ctx = LocalContext.current
    return produceState<Map<LocalDate, Map<String, Long>>>(initialValue = emptyMap(), key1 = days) {
        while (true) {
            value = withContext(Dispatchers.Default) {
                if (Usage.hasAccess(ctx)) Usage.byDay(ctx, days) else emptyMap()
            }
            delay(5000)
        }
    }
}

@Composable
fun UsageAccessCard() {
    val ctx = LocalContext.current
    Panel {
        Text("Allow usage access", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "FocusLock needs this to measure how long each app is open. Everything stays on your phone.",
            color = Muted,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(12.dp))
        Pill("Open settings", true) { Usage.openSettings(ctx) }
    }
}

@Composable
fun LimitsScreen(now: Long) {
    val ctx = LocalContext.current
    var limits by remember { mutableStateOf(Store.limits(ctx)) }
    var apps by remember { mutableStateOf<List<AppItem>?>(null) }
    var picker by remember { mutableStateOf(false) }
    var hasAccess by remember { mutableStateOf(Usage.hasAccess(ctx)) }
    LaunchedEffect(Unit) { apps = loadApps(ctx) }
    LaunchedEffect(now / 2000) { hasAccess = Usage.hasAccess(ctx) }
    val usage by rememberUsage(1)
    val today = usage[LocalDate.now()] ?: emptyMap()
    val list = apps

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Text("Limits", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Cap how long an app can be used each day.", color = Muted)
        Spacer(Modifier.height(20.dp))

        if (!hasAccess) {
            UsageAccessCard()
            Spacer(Modifier.height(16.dp))
        }

        if (limits.isEmpty()) {
            Panel {
                Text("No limits yet", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Pick an app and set a daily time. When it's used up, the app is blocked until midnight.",
                    color = Muted,
                    fontSize = 14.sp
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        limits.entries
            .sortedBy { e -> list?.firstOrNull { it.pkg == e.key }?.name?.lowercase() ?: e.key }
            .forEach { (pkg, min) ->
                val used = today[pkg] ?: 0L
                val limitMs = min * 60_000L
                val ratio = used.toFloat() / limitMs
                val reached = used >= limitMs
                val item = list?.firstOrNull { it.pkg == pkg }
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item != null) {
                            Image(
                                item.icon,
                                null,
                                Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item?.name ?: pkg, fontWeight = FontWeight.Bold)
                            Text("${fmtDur(used)} of ${min}m today", color = Muted, fontSize = 13.sp)
                        }
                        if (reached) Text("Locked", color = Warn, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Bar(ratio, barColor(ratio))
                    Spacer(Modifier.height(12.dp))
                    if (reached) {
                        Text("Limit reached. Locked until midnight.", color = Muted, fontSize = 13.sp)
                    } else {
                        Stepper("Limit", min, 5, 720, 5, " min") { v ->
                            Store.setLimit(ctx, pkg, v)
                            limits = Store.limits(ctx)
                        }
                        Spacer(Modifier.height(10.dp))
                        Pill("Remove limit", false) {
                            Store.setLimit(ctx, pkg, null)
                            limits = Store.limits(ctx)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

        BigButton("Add app limit", true) { picker = true }
        Spacer(Modifier.height(24.dp))
    }

    if (picker) {
        if (list == null) {
            picker = false
        } else {
            AppPicker(
                apps = list,
                exclude = limits.keys,
                onPick = { pkg ->
                    Store.setLimit(ctx, pkg, 30)
                    limits = Store.limits(ctx)
                    picker = false
                },
                onDismiss = { picker = false }
            )
        }
    }
}

@Composable
private fun AppPicker(
    apps: List<AppItem>,
    exclude: Set<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var q by remember { mutableStateOf("") }
    val shown = apps.filter { it.pkg !in exclude && it.name.contains(q, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick an app") },
        text = {
            Column {
                OutlinedTextField(
                    value = q,
                    onValueChange = { q = it },
                    singleLine = true,
                    placeholder = { Text("Search") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(320.dp)) {
                    items(shown, key = { it.pkg }) { a ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(a.pkg) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                a.icon,
                                null,
                                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(a.name)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Usage panels for the Stats tab: app time today, top apps, and progress on each daily limit. */
@Composable
fun UsageSections() {
    val ctx = LocalContext.current
    var hasAccess by remember { mutableStateOf(Usage.hasAccess(ctx)) }
    LaunchedEffect(Unit) {
        while (true) {
            hasAccess = Usage.hasAccess(ctx)
            delay(2000)
        }
    }
    if (!hasAccess) {
        UsageAccessCard()
        Spacer(Modifier.height(12.dp))
    } else {
        UsageContent()
    }
}

@Composable
private fun UsageContent() {
    val ctx = LocalContext.current
    val usage by rememberUsage(7)
    val today = LocalDate.now()
    val todayMap = usage[today] ?: emptyMap()
    val totalToday = todayMap.values.sum()
    val top = todayMap.entries.sortedByDescending { it.value }.take(5)
    val topMax = (top.firstOrNull()?.value ?: 1L).coerceAtLeast(1L)
    val limits = Store.limits(ctx)

    Panel {
        Text("App time today", fontWeight = FontWeight.Bold)
        Text(fmtDur(totalToday), fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        if (top.isEmpty()) {
            Text("No usage recorded yet today.", color = Muted, fontSize = 13.sp)
        } else {
            top.forEach { (pkg, ms) ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(appLabel(ctx, pkg), Modifier.weight(1f))
                    Text(fmtDur(ms), color = Muted)
                }
                Spacer(Modifier.height(4.dp))
                Bar(ms.toFloat() / topMax, Accent)
            }
        }
    }
    Spacer(Modifier.height(12.dp))

    if (limits.isNotEmpty()) {
        val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
        Panel {
            Text("Daily limits", fontWeight = FontWeight.Bold)
            Text("Last 7 days. Red bars went over the limit.", color = Muted, fontSize = 13.sp)
            limits.entries.sortedBy { appLabel(ctx, it.key).lowercase() }.forEach { (pkg, min) ->
                val limitMs = min * 60_000L
                val used = todayMap[pkg] ?: 0L
                val ratio = used.toFloat() / limitMs
                val overDays = days.count { d -> (usage[d]?.get(pkg) ?: 0L) >= limitMs }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(appLabel(ctx, pkg), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Text("${fmtDur(used)} / ${min}m", color = Muted)
                }
                Spacer(Modifier.height(6.dp))
                Bar(ratio, barColor(ratio))
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().height(30.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    days.forEach { d ->
                        val u = usage[d]?.get(pkg) ?: 0L
                        val r = u.toFloat() / limitMs
                        val h = if (u <= 0L) 3f else maxOf(3f, minOf(r, 1f) * 28f)
                        Box(
                            Modifier
                                .weight(1f)
                                .height(h.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (u <= 0L) Track else barColor(r))
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (overDays == 0) "Under the limit all 7 days"
                    else "Hit the limit $overDays of the last 7 days",
                    color = Muted,
                    fontSize = 12.sp
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
