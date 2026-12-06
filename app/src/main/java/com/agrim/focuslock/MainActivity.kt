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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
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
        setContent { FocusTheme { App() } }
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
        .sortedBy { it.name.lowercase() }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var blocked by remember { mutableStateOf(Store.blocked(ctx)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var svcOn by remember { mutableStateOf(isServiceOn(ctx)) }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            svcOn = isServiceOn(ctx)
            delay(500)
        }
    }

    val locked = Store.endTime(ctx) > now && Store.strict(ctx)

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
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (tab == 0) {
                FocusScreen(now, svcOn, blocked.size) { tab = 1 }
            } else {
                AppsScreen(blocked, locked) { pkg ->
                    blocked = if (pkg in blocked) blocked - pkg else blocked + pkg
                    Store.setBlocked(ctx, blocked)
                }
            }
        }
    }
}

@Composable
fun FocusScreen(now: Long, svcOn: Boolean, blockedCount: Int, goApps: () -> Unit) {
    val ctx = LocalContext.current
    var minutes by remember { mutableIntStateOf(Store.lastMinutes(ctx)) }
    var strict by remember { mutableStateOf(Store.strict(ctx)) }
    val end = Store.endTime(ctx)
    val active = end > now
    val remaining = (end - now).coerceAtLeast(0L)
    val total = Store.total(ctx).coerceAtLeast(1L)
    val progress = if (active) remaining.toFloat() / total else minutes / 120f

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
                if (active) "Distractions are blocked. Stay with it."
                else "Block distracting apps for a set time.",
                color = Muted
            )
        }
        Spacer(Modifier.height(20.dp))

        if (!svcOn) {
            Panel {
                Text("One-time setup", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Turn on FocusLock in Accessibility settings so it can detect when a blocked app opens.",
                    color = Muted,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(12.dp))
                Pill("Open settings", true) {
                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        Ring(progress, 270.dp) {
            Text(
                fmt(if (active) remaining else minutes * 60_000L),
                fontSize = 52.sp,
                fontWeight = FontWeight.Bold
            )
            Text(if (active) "remaining" else "session length", color = Muted)
        }
        Spacer(Modifier.height(24.dp))

        if (!active) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(15, 25, 45, 60, 90).forEach { m ->
                    Pill("${m}m", minutes == m) { minutes = m }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Pill("−5", false) { minutes = (minutes - 5).coerceAtLeast(5) }
                Text("$minutes min", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Pill("+5", false) { minutes = (minutes + 5).coerceAtMost(240) }
            }
            Spacer(Modifier.height(20.dp))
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
                    Text("No stopping until the timer ends", color = Muted, fontSize = 13.sp)
                }
                Switch(
                    checked = strict,
                    onCheckedChange = {
                        strict = it
                        Store.setStrict(ctx, it)
                    },
                    enabled = !active
                )
            }
        }
        Spacer(Modifier.height(20.dp))

        if (!active) {
            BigButton("Start focus", true) {
                when {
                    blockedCount == 0 -> {
                        Toast.makeText(ctx, "Pick apps to block first", Toast.LENGTH_SHORT).show()
                        goApps()
                    }
                    !svcOn -> {
                        Toast.makeText(ctx, "Turn on FocusLock in Accessibility", Toast.LENGTH_LONG).show()
                        ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                    else -> {
                        Store.setStrict(ctx, strict)
                        Store.start(ctx, minutes)
                    }
                }
            }
        } else if (!strict) {
            BigButton("Stop session", false) { Store.stop(ctx) }
        } else {
            Text("Strict mode is on. Locked until the timer ends.", color = Muted)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun AppsScreen(blocked: Set<String>, locked: Boolean, onToggle: (String) -> Unit) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppItem>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { apps = loadApps(ctx) }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("Apps", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(
            if (locked) "Locked while a strict session is running."
            else "${blocked.size} selected to block",
            color = Muted
        )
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
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = !locked) { onToggle(app.pkg) }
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
                        Switch(checked = checked, onCheckedChange = null, enabled = !locked)
                    }
                }
            }
        }
    }
}
