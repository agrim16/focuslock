package com.agrim.focuslock

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object Updater {
    private const val API = "https://api.github.com/repos/agrim16/focuslock/releases/tags/latest"

    data class Info(val build: Long, val url: String, val size: Long)

    fun currentBuild(c: Context): Long =
        PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(c.packageName, 0))

    fun versionName(c: Context): String =
        c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: ""

    /** Reads the "latest" GitHub release. The workflow writes "build=<run number>" in its notes. */
    suspend fun check(): Info? = withContext(Dispatchers.IO) {
        try {
            val conn = URL(API).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "FocusLock")
            if (conn.responseCode != 200) return@withContext null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val body = json.optString("body", "")
            val build = Regex("build=(\\d+)").find(body)?.groupValues?.get(1)?.toLongOrNull()
                ?: return@withContext null
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name") == "FocusLock.apk") {
                    return@withContext Info(build, a.getString("browser_download_url"), a.optLong("size", 0L))
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    suspend fun download(c: Context, info: Info, onProgress: (Float) -> Unit): File? =
        withContext(Dispatchers.IO) {
            try {
                val dir = File(c.cacheDir, "updates")
                dir.mkdirs()
                dir.listFiles()?.forEach { it.delete() }
                val out = File(dir, "FocusLock-${info.build}.apk")
                val conn = URL(info.url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("User-Agent", "FocusLock")
                if (conn.responseCode != 200) return@withContext null
                val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else info.size
                var done = 0L
                conn.inputStream.use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            done += n
                            if (total > 0) onProgress(done.toFloat() / total)
                        }
                    }
                }
                if (total > 0 && done < total) null else out
            } catch (e: Exception) {
                null
            }
        }

    fun canInstall(c: Context): Boolean = c.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(c: Context) {
        c.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(c: Context, f: File) {
        val uri = FileProvider.getUriForFile(c, "${c.packageName}.fileprovider", f)
        c.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

class UpdateState {
    var info by mutableStateOf<Updater.Info?>(null)
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)

    suspend fun check(c: Context, manual: Boolean) {
        if (busy) return
        busy = true
        if (manual) status = "Checking for updates..."
        val r = Updater.check()
        busy = false
        when {
            r == null -> if (manual) status = "Couldn't check. Are you online?"
            r.build > Updater.currentBuild(c) -> {
                info = r
                status = ""
            }
            else -> {
                info = null
                if (manual) status = "You're on the latest build."
            }
        }
    }

    suspend fun install(c: Context) {
        val i = info ?: return
        if (busy) return
        if (!Updater.canInstall(c)) {
            status = "Allow installs from FocusLock, come back, and tap Update again."
            Updater.openInstallPermission(c)
            return
        }
        busy = true
        status = "Downloading 0%"
        val f = Updater.download(c, i) { p -> status = "Downloading ${(p * 100).toInt()}%" }
        busy = false
        if (f == null) {
            status = "Download failed. Try again."
            return
        }
        status = "Opening installer..."
        Updater.install(c, f)
    }
}

@Composable
fun UpdateCard(upd: UpdateState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = upd.info ?: return
    Panel {
        Text("Update available", fontWeight = FontWeight.Bold)
        Text(
            "Build ${info.build} is ready. You have build ${Updater.currentBuild(ctx)}.",
            color = Muted,
            fontSize = 13.sp
        )
        if (upd.status.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(upd.status, color = Accent2, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        Pill(if (upd.busy) "Working..." else "Update now", true) {
            if (!upd.busy) scope.launch { upd.install(ctx) }
        }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
fun VersionRow(upd: UpdateState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "FocusLock ${Updater.versionName(ctx)} · build ${Updater.currentBuild(ctx)}",
            color = Muted,
            fontSize = 12.sp
        )
        if (upd.info == null && upd.status.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(upd.status, color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Pill(if (upd.busy) "Checking..." else "Check for updates", false) {
            if (!upd.busy) scope.launch { upd.check(ctx, true) }
        }
    }
}
