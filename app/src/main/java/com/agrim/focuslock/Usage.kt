package com.agrim.focuslock

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Reads how long each app was in the foreground, using Android's "Usage access". */
object Usage {

    fun hasAccess(c: Context): Boolean {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openSettings(c: Context) {
        try {
            c.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${c.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            safeStart(c, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Launchable apps, minus the home screen and FocusLock itself. */
    private fun visiblePackages(c: Context): Set<String> {
        val pm = c.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val set = HashSet<String>()
        for (ri in pm.queryIntentActivities(launcher, 0)) set.add(ri.activityInfo.packageName)
        val home = pm.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName
        if (home != null) set.remove(home)
        set.remove(c.packageName)
        return set
    }

    /** Foreground milliseconds per app for each of the last [days] days (today included). */
    fun byDay(c: Context, days: Int): Map<LocalDate, Map<String, Long>> {
        val out = HashMap<LocalDate, HashMap<String, Long>>()
        try {
            val usm = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val zone = ZoneId.systemDefault()
            val startDate = LocalDate.now().minusDays((days - 1).toLong())
            val start = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
            val now = System.currentTimeMillis()
            val visible = visiblePackages(c)
            val resumed = HashMap<String, Long>()

            fun add(pkg: String, from: Long, to: Long) {
                if (pkg !in visible) return
                var t = from
                while (t < to) {
                    val d = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
                    val next = minOf(d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), to)
                    val m = out.getOrPut(d) { HashMap() }
                    m[pkg] = (m[pkg] ?: 0L) + (next - t)
                    t = next
                }
            }

            val events = usm.queryEvents(start, now)
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                val pkg = e.packageName ?: continue
                when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        if (!resumed.containsKey(pkg)) resumed[pkg] = e.timeStamp
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.ACTIVITY_STOPPED -> {
                        val s = resumed.remove(pkg)
                        if (s != null) add(pkg, s, e.timeStamp)
                    }
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                    UsageEvents.Event.DEVICE_SHUTDOWN -> {
                        for ((p, s) in resumed) add(p, s, e.timeStamp)
                        resumed.clear()
                    }
                }
            }
            for ((p, s) in resumed) add(p, s, now)
        } catch (e: Exception) {
            // no access or the system refused: return what we have
        }
        return out
    }

    private var cacheAt = 0L
    private var cacheMap: Map<String, Long> = emptyMap()

    /** Today's usage of one app. Cached for 4 seconds so the service can call it freely. */
    fun todayMs(c: Context, pkg: String): Long {
        val now = SystemClock.uptimeMillis()
        if (cacheAt == 0L || now - cacheAt > 4000) {
            cacheMap = byDay(c, 1)[LocalDate.now()] ?: emptyMap()
            cacheAt = now
        }
        return cacheMap[pkg] ?: 0L
    }
}
