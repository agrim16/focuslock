package com.agrim.focuslock

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val APK_LINK = "https://github.com/agrim16/focuslock/releases/download/latest/FocusLock.apk"

@Composable
private fun LeaderRow(rank: Int, name: String, streak: Int, minutes: Long, me: Boolean) {
    val medal = when (rank) {
        1 -> "🥇"
        2 -> "🥈"
        3 -> "🥉"
        else -> "$rank"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (me) Accent.copy(alpha = 0.18f) else Color.Transparent)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) {
            Text(
                medal,
                fontSize = if (rank <= 3) 22.sp else 16.sp,
                color = if (rank <= 3) TextHi else Muted,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (me) "$name (you)" else name,
                fontWeight = if (me) FontWeight.Bold else FontWeight.SemiBold
            )
            if (streak > 0) Text("🔥 $streak day streak", color = Muted, fontSize = 12.sp)
        }
        Text(fmtDur(minutes * 60_000L), fontWeight = FontWeight.Bold)
    }
}

@Composable
fun GroupScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf(Groups.code(ctx)) }
    var data by remember { mutableStateOf<GroupData?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var period by remember { mutableIntStateOf(1) }
    var myName by remember { mutableStateOf(Groups.myName(ctx)) }
    var nameInput by remember { mutableStateOf(Groups.myName(ctx)) }
    var groupNameInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var leaveDialog by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(code, refreshTick) {
        if (code.isEmpty() || !Groups.configured) return@LaunchedEffect
        while (true) {
            val res = withContext(Dispatchers.IO) {
                Groups.syncSelf(ctx)
                Groups.fetch(ctx)
            }
            if (res != null) {
                data = res
                status = ""
            } else {
                status = "Couldn't refresh. Check your internet."
            }
            delay(20_000)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Text("Group", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Study together and see who focuses the most.", color = Muted)
        Spacer(Modifier.height(20.dp))

        if (!Groups.configured) {
            Panel {
                Text("Groups aren't set up in this build", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "The person who builds the app needs to connect a Firebase database first.",
                    color = Muted,
                    fontSize = 14.sp
                )
            }
        } else if (code.isEmpty()) {
            Panel {
                Text("Your name", fontWeight = FontWeight.Bold)
                Text("This is what your friends will see.", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(20) },
                    singleLine = true,
                    placeholder = { Text("e.g. Agrim") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(12.dp))
            Panel {
                Text("Create a group", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = groupNameInput,
                    onValueChange = { groupNameInput = it.take(30) },
                    singleLine = true,
                    placeholder = { Text("Group name, e.g. Study Gang") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                BigButton("Create group", true) {
                    if (busy) return@BigButton
                    val n = nameInput.trim()
                    val g = groupNameInput.trim()
                    if (n.isEmpty() || g.isEmpty()) {
                        status = "Enter your name and a group name."
                        return@BigButton
                    }
                    scope.launch {
                        busy = true
                        status = ""
                        Groups.setName(ctx, n)
                        val (newCode, err) = withContext(Dispatchers.IO) { Groups.create(ctx, g) }
                        busy = false
                        if (newCode != null) {
                            myName = n
                            code = newCode
                        } else {
                            status = err ?: "Something went wrong."
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Panel {
                Text("Join with a code", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { codeInput = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(6) },
                    singleLine = true,
                    placeholder = { Text("6-character code") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                BigButton("Join group", false) {
                    if (busy) return@BigButton
                    val n = nameInput.trim()
                    if (n.isEmpty()) {
                        status = "Enter your name first."
                        return@BigButton
                    }
                    scope.launch {
                        busy = true
                        status = ""
                        Groups.setName(ctx, n)
                        val err = withContext(Dispatchers.IO) { Groups.join(ctx, codeInput) }
                        busy = false
                        if (err == null) {
                            myName = n
                            code = Groups.code(ctx)
                        } else {
                            status = err
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Only your name and focus minutes are shared with the group.",
                color = Muted,
                fontSize = 12.sp
            )
        } else {
            val shownName = data?.name ?: "Loading..."
            Panel {
                Text(shownName, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Group code", color = Muted, fontSize = 13.sp)
                Text(
                    code,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Accent2
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Copy code", false) {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("FocusLock group code", code))
                        Toast.makeText(ctx, "Code copied", Toast.LENGTH_SHORT).show()
                    }
                    Pill("Invite friends", true) {
                        val text = "Join my FocusLock study group \"$shownName\"!\n\n" +
                            "1. Install FocusLock: $APK_LINK\n" +
                            "2. Open it, go to the Group tab and tap Join with code: $code"
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, text)
                        safeStart(ctx, Intent.createChooser(send, "Invite friends"))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Today", period == 0) { period = 0 }
                Pill("7 days", period == 1) { period = 1 }
                Pill("All time", period == 2) { period = 2 }
            }
            Spacer(Modifier.height(12.dp))

            val me = Groups.uid(ctx)
            val members = data?.members ?: emptyList()
            fun value(m: Member): Long = when (period) {
                0 -> m.today().toLong()
                1 -> m.week().toLong()
                else -> m.total
            }
            val ranked = members.sortedByDescending { value(it) }
            val myRank = ranked.indexOfFirst { it.uid == me } + 1

            Panel {
                Text("Leaderboard", fontWeight = FontWeight.Bold)
                Text(
                    if (myRank > 0) "You're #$myRank of ${ranked.size}" else "Syncing your numbers...",
                    color = Muted,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                if (ranked.isEmpty()) {
                    Text("Loading...", color = Muted)
                } else {
                    ranked.forEachIndexed { i, m ->
                        LeaderRow(i + 1, m.name, m.streak, value(m), m.uid == me)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Pill("Refresh", false) { refreshTick++ }
                Pill("Change name", false) { renameDialog = true }
                Pill("Leave", false) { leaveDialog = true }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Numbers update about once a minute while the app is open.",
                color = Muted,
                fontSize = 12.sp
            )
        }

        if (status.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(status, color = Warn, fontSize = 14.sp)
        }
        if (busy) {
            Spacer(Modifier.height(12.dp))
            Text("Working...", color = Muted, fontSize = 14.sp)
        }
        Spacer(Modifier.height(24.dp))
    }

    if (leaveDialog) {
        AlertDialog(
            onDismissRequest = { leaveDialog = false },
            title = { Text("Leave this group?") },
            text = { Text("Your numbers will be removed from the leaderboard. You can rejoin with the code.") },
            confirmButton = {
                TextButton(onClick = {
                    leaveDialog = false
                    scope.launch {
                        withContext(Dispatchers.IO) { Groups.leave(ctx) }
                        code = ""
                        data = null
                    }
                }) { Text("Leave") }
            },
            dismissButton = { TextButton(onClick = { leaveDialog = false }) { Text("Cancel") } }
        )
    }

    if (renameDialog) {
        var newName by remember { mutableStateOf(myName) }
        AlertDialog(
            onDismissRequest = { renameDialog = false },
            title = { Text("Change your name") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(20) },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        Groups.setName(ctx, newName)
                        myName = Groups.myName(ctx)
                        renameDialog = false
                        refreshTick++
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameDialog = false }) { Text("Cancel") } }
        )
    }
}
