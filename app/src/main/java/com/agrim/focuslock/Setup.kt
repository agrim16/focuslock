package com.agrim.focuslock

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Opens a system screen without crashing on phones that don't expose that screen. */
fun safeStart(c: Context, i: Intent) {
    try {
        c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(c, "Couldn't open that screen. Find it manually in Android Settings.", Toast.LENGTH_LONG).show()
    }
}

private fun openAppInfo(c: Context) {
    safeStart(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))
}

private fun restrictedSettingsMayApply(): Boolean = Build.VERSION.SDK_INT >= 33

/**
 * Guided first-run setup. Each permission has its own explanation page and its own
 * button to open the relevant Android settings screen. Completion is checked from
 * Android's actual permission state when the app returns to the foreground.
 */
@Composable
fun SetupCard(svcOn: Boolean) {
    val ctx = LocalContext.current
    var usageOk by remember { mutableStateOf(Usage.hasAccess(ctx)) }
    var page by remember { mutableIntStateOf(-1) } // -1 = card, 0..3 = wizard pages
    var restrictedStep by remember { mutableStateOf(restrictedSettingsMayApply()) }
    var setupHidden by remember { mutableStateOf(Store.int(ctx, "setup_dismissed", 0) == 1) }

    LaunchedEffect(Unit) {
        while (true) {
            usageOk = Usage.hasAccess(ctx)
            restrictedStep = restrictedSettingsMayApply()
            delay(1200)
        }
    }

    val requiredDone = svcOn && usageOk
    if (requiredDone && (Store.int(ctx, "setup_completed", 0) == 1 || setupHidden)) return

    Panel {
        Text("Set up FocusLock", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(
            "Follow the short guide to enable app blocking and usage features.",
            color = Muted,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Get started", true) {
                page = when {
                    restrictedStep && !svcOn -> 0
                    !svcOn ->  if (restrictedStep) 1 else 0
                    !usageOk -> if (restrictedStep) 2 else 1
                    else -> if (restrictedStep) 3 else 2
                }
            }
            Pill("I'll do this later", false) {
                setupHidden = true
                Store.setInt(ctx, "setup_dismissed", 1)
            }
        }
    }

    if (page >= 0) {
        val currentPage = page
        val totalPages = if (restrictedStep) 4 else 3
        val title: String
        val explanation: String
        val settingLabel: String
        val openSetting: () -> Unit
        val done: Boolean
        val stepNumber: Int

        when {
            restrictedStep && currentPage == 0 -> {
                title = "Step 1 · Allow restricted settings"
                explanation = "Some Android 13+ phones block Accessibility for apps installed from an APK. If Android shows a “Restricted setting” warning, open FocusLock's App info, tap the ⋮ menu, choose “Allow restricted settings”, then return here. This is an Android safety step; FocusLock cannot switch it on for you."
                settingLabel = "Open FocusLock App info"
                openSetting = { openAppInfo(ctx) }
                done = svcOn // Accessibility becoming enabled is the practical confirmation.
                stepNumber = 1
            }
            (restrictedStep && currentPage == 1) || (!restrictedStep && currentPage == 0) -> {
                title = "Accessibility permission"
                explanation = "Accessibility lets FocusLock notice when you open an app you chose to block, then show the blocking screen. FocusLock uses this service for app-blocking behavior; it does not need to read your messages or type on your behalf. Turn on FocusLock in the installed-services list. If Android displays a restricted-settings warning, complete the previous page first."
                settingLabel = "Open Accessibility settings"
                openSetting = { safeStart(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                done = svcOn
                stepNumber = if (restrictedStep) 2 else 1
            }
            (restrictedStep && currentPage == 2) || (!restrictedStep && currentPage == 1) -> {
                title = "Usage access"
                explanation = "Usage access lets FocusLock read app-usage totals so daily limits and app-time statistics can work. Android keeps this permission in a separate settings page. Find FocusLock and allow usage access."
                settingLabel = "Open Usage access settings"
                openSetting = { Usage.openSettings(ctx) }
                done = usageOk
                stepNumber = if (restrictedStep) 3 else 2
            }
            else -> {
                title = "Battery settings (optional)"
                explanation = "Some phone brands may pause background apps to save battery. If you notice blocking stops after the phone has been idle, check FocusLock's battery usage and choose an unrestricted or non-optimised option if your phone offers one. This step is optional and does not block you from using FocusLock."
                settingLabel = "Open battery settings"
                openSetting = {
                    safeStart(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                }
                done = true
                stepNumber = if (restrictedStep) 4 else 3
            }
        }

        androidx.compose.ui.window.Dialog(onDismissRequest = { page = -1 }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = CardBg,
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("FOCUSLOCK SETUP  ·  $stepNumber OF $totalPages", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(explanation, color = Muted, fontSize = 14.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (done) "✓ Permission detected" else "○ Not completed yet", color = if (done) Accent else Muted, fontSize = 13.sp)
                    }
                    Button(onClick = openSetting, modifier = Modifier.fillMaxWidth()) {
                        Text(settingLabel)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { page = -1 }) { Text("Close guide") }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (currentPage > 0) {
                                TextButton(onClick = { page = currentPage - 1 }) { Text("Back") }
                            }
                            Button(onClick = {
                                if (currentPage + 1 < totalPages) {
                                    page = currentPage + 1
                                } else {
                                    Store.setInt(ctx, "setup_completed", 1)
                                    Store.setInt(ctx, "setup_dismissed", 1)
                                    setupHidden = true
                                    page = -1
                                }
                            }) {
                                Text(if (currentPage + 1 == totalPages) "Finish" else "Next")
                            }
                        }
                    }
                }
            }
        }
    }
}
