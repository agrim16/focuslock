package com.agrim.focuslock

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class BlockActivity : ComponentActivity() {
    private var blockedName by mutableStateOf("This app")
    private var kind by mutableStateOf("focus")
    private var limitMin by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        readIntent(intent)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent {
            FocusTheme {
                BlockScreen(blockedName, kind, limitMin, onHome = { goHome() }, onDone = { finish() })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(i: Intent?) {
        kind = i?.getStringExtra("kind") ?: "focus"
        limitMin = i?.getIntExtra("limit_min", 0) ?: 0
        val pkg = i?.getStringExtra("pkg") ?: return
        blockedName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    private fun goHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }
}

@Composable
fun BlockScreen(name: String, kind: String, limitMin: Int, onHome: () -> Unit, onDone: () -> Unit) {
    if (kind == "limit") {
        LimitBlock(name, limitMin, onHome)
    } else {
        FocusBlock(name, onHome, onDone)
    }
}

@Composable
private fun FocusBlock(name: String, onHome: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val session = Store.session(ctx)
    val cur = if (session != null && now < session.end) session.cur(now) else null
    val inFocus = cur != null && cur.phase.focus
    LaunchedEffect(inFocus) { if (!inFocus) onDone() }

    val remaining = cur?.remaining ?: 0L
    val progress = if (cur != null) remaining.toFloat() / cur.phase.ms else 0f

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Ring(progress = progress, diameter = 240.dp) {
            Icon(Icons.Filled.Lock, null, tint = Accent, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(8.dp))
            Text(fmt(remaining), fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Text("left", color = Muted)
        }
        Spacer(Modifier.height(32.dp))
        Text("$name is blocked", fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text("You're in a focus session. It's worth it.", color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(36.dp))
        BigButton("Back to home", true, onHome)
    }
}

@Composable
private fun LimitBlock(name: String, limitMin: Int, onHome: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Ring(progress = 1f, diameter = 240.dp, colors = LimitColors) {
            Icon(Icons.Filled.Lock, null, tint = Warn, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(8.dp))
            Text("${limitMin}m", fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Text("used today", color = Muted)
        }
        Spacer(Modifier.height(32.dp))
        Text(
            "$name hit its daily limit",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "It unlocks at midnight. You set this limit for a reason.",
            color = Muted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(36.dp))
        BigButton("Back to home", true, onHome)
    }
}
