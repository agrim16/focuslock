package com.agrim.focuslock

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        StatsSyncScheduler.schedule(this)
        setContent { FocusTheme { AuthGate { App() } } }
    }
}

fun isServiceOn(c: Context): Boolean {
    val enabled = Settings.Secure.getString(
        c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    return enabled.split(':').any { it.startsWith(c.packageName + "/") }
}

data class AppItem(val pkg: String, val name: String, val icon: ImageBitmap)

suspend fun loadApps(c: Context): List<AppItem> = withContext(Dispatchers.Default) {
    val pm = c.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(launcher, 0)
        .map { it.activityInfo.packageName }
        .distinct()
        .filter { it != c.packageName }
        .mapNotNull { pkg ->
            try {
                val info = pm.getApplicationInfo(pkg, 0)
                AppItem(
                    pkg,
                    pm.getApplicationLabel(info).toString(),
                    pm.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
                )
            } catch (e: Exception) {
                null
            }
        }
        .sortedWith(compareBy({ Rules.forPkg(it.pkg) == null }, { it.name.lowercase() }))
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var blocked by remember { mutableStateOf(Store.blocked(ctx)) }
    var partial by remember { mutableStateOf(Store.partial(ctx)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var svcOn by remember { mutableStateOf(isServiceOn(ctx)) }
    var reload by remember { mutableIntStateOf(0) }
    val upd = remember { UpdateState() }
    LaunchedEffect(Unit) { upd.check(ctx, false) }
    LaunchedEffect(Unit) {
        while (true) {
            withContext(Dispatchers.IO) {
                // Personal stats sync must not depend on whether the user configured a group.
                PersonalStats.syncSelf(ctx)
                if (Groups.configured && Groups.inGroup(ctx)) Groups.syncSelf(ctx)
            }
            delay(60_000)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            svcOn = isServiceOn(ctx)
            Store.settle(ctx)
            delay(500)
        }
    }

    val session = Store.session(ctx)
    val locked = session != null && now < session.end && Store.strict(ctx)

    val applyPreset: (Preset) -> Unit = { pr ->
        Store.applyPreset(ctx, pr)
        Store.setStr(ctx, "preset_active", pr.name)
        blocked = Store.blocked(ctx)
        partial = Store.partial(ctx)
        reload++
    }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            NavigationBar(containerColor = CardBg) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Lock, null) },
                    label = { Text("Focus") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.Menu, null) },
                    label = { Text("Apps") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.DateRange, null) },
                    label = { Text("Limits") }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Icon(Icons.Filled.Person, null) },
                    label = { Text("Group") }
                )
                NavigationBarItem(
                    selected = tab == 4,
                    onClick = { tab = 4 },
                    icon = { Icon(Icons.Filled.Star, null) },
                    label = { Text("Stats") }
                )
                NavigationBarItem(
                    selected = tab == 5,
                    onClick = { tab = 5 },
                    icon = { Icon(Icons.Filled.Person, null) },
                    label = { Text("Profile") }
                )
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> key(reload) {
                    FocusScreen(now, svcOn, blocked.size, upd, applyPreset) { tab = 1 }
                }
                1 -> AppsScreen(
                    blocked = blocked,
                    partial = partial,
                    locked = locked,
                    onToggle = { pkg ->
                        if (pkg in blocked) {
                            if (!locked) {
                                blocked = blocked - pkg
                                partial = partial - pkg
                            }
                        } else {
                            blocked = blocked + pkg
                            // Instagram / YouTube default to blocking just Reels / Shorts
                            if (Rules.forPkg(pkg) != null) partial = partial + pkg
                        }
                        Store.setBlocked(ctx, blocked)
                        Store.setPartial(ctx, partial)
                    },
                    onMode = { pkg, onlyPart ->
                        if (!locked) {
                            partial = if (onlyPart) partial + pkg else partial - pkg
                            Store.setPartial(ctx, partial)
                        }
                    }
                )
                2 -> LimitsScreen(now)
                3 -> GroupScreen()
                4 -> StatsScreen(now)
                else -> ProfileScreen()
            }
        }
    }
}

private fun presetSummary(p: Preset): String {
    val t = if (p.cycles) "${p.focus}m focus, ${p.brk}m break x ${p.rounds}" else "${p.single} min"
    return "${p.blocked.size} apps · $t${if (p.strict) " · strict" else ""}"
}

@Composable
fun FocusScreen(
    now: Long,
    svcOn: Boolean,
    blockedCount: Int,
    upd: UpdateState,
    onApplyPreset: (Preset) -> Unit,
    goApps: () -> Unit
) {
    val ctx = LocalContext.current
    var cycles by remember { mutableStateOf(Store.int(ctx, "mode", 0) == 1) }
    var single by remember { mutableIntStateOf(Store.int(ctx, "single_min", 45)) }
    var focusMin by remember { mutableIntStateOf(Store.int(ctx, "focus_min", 25)) }
    var breakMin by remember { mutableIntStateOf(Store.int(ctx, "break_min", 5)) }
    var rounds by remember { mutableIntStateOf(Store.int(ctx, "rounds", 4)) }
    var strict by remember { mutableStateOf(Store.strict(ctx)) }
    var presets by remember { mutableStateOf(Store.presets(ctx)) }
    var activeName by remember { mutableStateOf(Store.str(ctx, "preset_active", "")) }
    var saveDialog by remember { mutableStateOf(false) }
    var exitDialog by remember { mutableStateOf(false) }

    val session = Store.session(ctx)
    val cur = if (session != null && now < session.end) session.cur(now) else null
    val planMin = if (cycles) focusMin else single

    fun snapshot(name: String) = Preset(
        name, Store.blocked(ctx), Store.partial(ctx),
        cycles, single, focusMin, breakMin, rounds, strict
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth()) {
            Text("Focus", fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(
                when {
                    cur == null -> "Block distracting apps for a set time."
                    cur.phase.focus -> "Distractions are blocked. Stay with it."
                    else -> "Break time. Everything is unblocked."
                },
                color = Muted
            )
        }
        Spacer(Modifier.height(20.dp))

        if (cur == null || !strict) UpdateCard(upd)

        SetupCard(svcOn)

        if (cur == null) {
            Panel {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Presets", fontWeight = FontWeight.Bold)
                    Pill("+ Save current", false) { saveDialog = true }
                }
                Spacer(Modifier.height(10.dp))
                if (presets.isEmpty()) {
                    Text(
                        "Save your apps and timer as a preset to reuse them in one tap.",
                        color = Muted,
                        fontSize = 13.sp
                    )
                } else {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { pr ->
                            Pill(pr.name, pr.name == activeName) { onApplyPreset(pr) }
                        }
                    }
                    val sel = presets.firstOrNull { it.name == activeName }
                    if (sel != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(presetSummary(sel), color = Muted, fontSize = 13.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Update with current", false) {
                                presets = presets.map { if (it.name == sel.name) snapshot(sel.name) else it }
                                Store.savePresets(ctx, presets)
                            }
                            Pill("Delete", false) {
                                presets = presets.filter { it.name != sel.name }
                                Store.savePresets(ctx, presets)
                                activeName = ""
                                Store.setStr(ctx, "preset_active", "")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        if (cur != null && session != null) {
            val isBreak = !cur.phase.focus
            val label = when {
                isBreak -> "break"
                session.rounds > 1 -> "focus · round ${cur.phase.round} of ${session.rounds}"
                else -> "remaining"
            }
            Ring(
                cur.remaining.toFloat() / cur.phase.ms,
                270.dp,
                if (isBreak) BreakColors else FocusColors
            ) {
                Text(fmt(cur.remaining), fontSize = 52.sp, fontWeight = FontWeight.Bold)
                Text(label, color = Muted)
            }
        } else {
            Ring(planMin / 120f, 270.dp) {
                Text(fmt(planMin * 60_000L), fontSize = 52.sp, fontWeight = FontWeight.Bold)
                Text(if (cycles) "per focus round" else "session length", color = Muted)
            }
        }
        Spacer(Modifier.height(24.dp))

        if (cur == null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Single timer", !cycles) {
                    cycles = false
                    Store.setInt(ctx, "mode", 0)
                }
                Pill("Focus + breaks", cycles) {
                    cycles = true
                    Store.setInt(ctx, "mode", 1)
                }
            }
            Spacer(Modifier.height(14.dp))

            if (!cycles) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(15, 25, 45, 60, 90).forEach { m ->
                        Pill("${m}m", single == m) {
                            single = m
                            Store.setInt(ctx, "single_min", m)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Panel {
                    Stepper("Duration", single, 1, 720, 5, " min") {
                        single = it
                        Store.setInt(ctx, "single_min", it)
                    }
                }
            } else {
                Panel {
                    Stepper("Focus", focusMin, 1, 240, 5, " min") {
                        focusMin = it
                        Store.setInt(ctx, "focus_min", it)
                    }
                    Spacer(Modifier.height(10.dp))
                    Stepper("Break", breakMin, 1, 60, 1, " min") {
                        breakMin = it
                        Store.setInt(ctx, "break_min", it)
                    }
                    Spacer(Modifier.height(10.dp))
                    Stepper("Rounds", rounds, 1, 12, 1, "") {
                        rounds = it
                        Store.setInt(ctx, "rounds", it)
                    }
                    Spacer(Modifier.height(10.dp))
                    val total = buildPlan(true, focusMin, breakMin, rounds).sumOf { it.ms }
                    Text(
                        "$rounds ${if (rounds == 1) "round" else "rounds"} · ${fmtDur(total)} total",
                        color = Muted,
                        fontSize = 13.sp
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        Panel {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "$blockedCount ${if (blockedCount == 1) "app" else "apps"} blocked",
                        fontWeight = FontWeight.Bold
                    )
                    Text("Pick them in the Apps tab", color = Muted, fontSize = 13.sp)
                }
                Pill("Edit", false, goApps)
            }
        }
        Spacer(Modifier.height(12.dp))
        Panel {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Strict mode", fontWeight = FontWeight.Bold)
                    Text(
                        "Locks stopping, extra breaks and FocusLock's settings pages until it ends",
                        color = Muted,
                        fontSize = 13.sp
                    )
                }
                Switch(
                    checked = strict,
                    onCheckedChange = {
                        strict = it
                        Store.setStrict(ctx, it)
                    },
                    enabled = cur == null
                )
            }
        }
        Spacer(Modifier.height(20.dp))

        if (cur == null) {
            BigButton("Start focus", true) {
                when {
                    blockedCount == 0 -> {
                        Toast.makeText(ctx, "Pick apps to block first", Toast.LENGTH_SHORT).show()
                        goApps()
                    }
                    !svcOn -> {
                        Toast.makeText(ctx, "Turn on FocusLock in Accessibility", Toast.LENGTH_LONG).show()
                        safeStart(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                    else -> {
                        Store.setStrict(ctx, strict)
                        Store.start(ctx, buildPlan(cycles, planMin, breakMin, rounds))
                    }
                }
            }
        } else if (strict) {
            Text("Strict mode is on. Locked until the session ends.", color = Muted)
            Spacer(Modifier.height(12.dp))
            Pill("Emergency exit", false) { exitDialog = true }
        } else {
            if (cur.phase.focus) {
                Pill("☕  Take a $breakMin min break", false) { Store.insertBreak(ctx, breakMin) }
            } else {
                BigButton("Skip break", true) { Store.skipBreak(ctx) }
            }
            Spacer(Modifier.height(12.dp))
            BigButton("Stop session", false) { Store.stop(ctx) }
        }
        Spacer(Modifier.height(28.dp))
        VersionRow(upd)
        Spacer(Modifier.height(24.dp))
    }

    if (saveDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("Name this preset") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(20) },
                    singleLine = true,
                    placeholder = { Text("Study, Gym, Sleep...") }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val n = name.trim()
                        presets = (presets.filter { it.name != n } + snapshot(n)).takeLast(10)
                        Store.savePresets(ctx, presets)
                        activeName = n
                        Store.setStr(ctx, "preset_active", n)
                        saveDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("Cancel") } }
        )
    }

    if (exitDialog) {
        EmergencyExitDialog(
            onDismiss = { exitDialog = false },
            onConfirm = { why ->
                Store.recordEmergency(ctx, why)
                Store.stop(ctx)
                exitDialog = false
            }
        )
    }
}

@Composable
fun AppsScreen(
    blocked: Set<String>,
    partial: Set<String>,
    locked: Boolean,
    onToggle: (String) -> Unit,
    onMode: (String, Boolean) -> Unit
) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppItem>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { apps = loadApps(ctx) }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("Apps", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(
            if (locked) "Strict session: you can add apps, but not remove them."
            else "${blocked.size} selected to block",
            color = Muted
        )
        if (!locked) {
            Text(
                "Instagram and YouTube can block just Reels / Shorts.",
                color = Muted,
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search apps") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent)
            }
        } else {
            val shown = list.filter { it.name.contains(query, ignoreCase = true) }
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.pkg }) { app ->
                    val checked = app.pkg in blocked
                    val rule = Rules.forPkg(app.pkg)
                    val isPartial = app.pkg in partial
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = !(locked && checked)) { onToggle(app.pkg) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                app.icon,
                                null,
                                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(app.name, Modifier.weight(1f), fontSize = 16.sp)
                            Switch(checked = checked, onCheckedChange = null, enabled = !(locked && checked))
                        }
                        if (checked && rule != null) {
                            Row(
                                Modifier.padding(start = 62.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Pill("Whole app", !isPartial) {
                                    if (!locked) onMode(app.pkg, false)
                                }
                                Pill("Only ${rule.label}", isPartial) {
                                    if (!locked) onMode(app.pkg, true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
