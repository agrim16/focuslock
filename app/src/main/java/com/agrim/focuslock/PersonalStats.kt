package com.agrim.focuslock

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/**
 * Uploads a complete snapshot of this phone's locally stored statistics.
 * PUT is intentionally used so repeated syncs never add the same history twice.
 * The Realtime Database rules must restrict /users/{uid} to auth.uid == uid.
 */
object PersonalStats {
    fun syncSelf(context: Context): Boolean {
        val user = FirebaseAuth.getInstance().currentUser ?: return false
        val base = BuildConfig.FB_URL.trim().trimEnd('/')
        if (base.isBlank()) return false

        var connection: HttpURLConnection? = null
        return try {
            val token = Tasks.await(user.getIdToken(false)).token ?: return false
            val auth = URLEncoder.encode(token, "UTF-8")
            val url = URL("$base/users/${user.uid}/stats.json?auth=$auth")
            val payload = buildSnapshot(context)

            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "PUT"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            connection.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    private fun buildSnapshot(context: Context): JSONObject {
        val raw = Store.statsMap(context)
        val keys = raw.keys.mapNotNull { key ->
            when {
                key.startsWith("f_") || key.startsWith("s_") || key.startsWith("a_") ->
                    key.substring(2).toIntOrNull()
                else -> null
            }
        }.toSortedSet()

        val days = JSONObject()
        for (day in keys) {
            val focusMs = (raw["f_$day"] as? Number)?.toLong() ?: 0L
            val sessions = (raw["s_$day"] as? Number)?.toInt() ?: 0
            val attempts = (raw["a_$day"] as? Number)?.toInt() ?: 0
            days.put(
                day.toString(),
                JSONObject()
                    .put("focusMs", focusMs.coerceAtLeast(0L))
                    .put("sessions", sessions.coerceAtLeast(0))
                    .put("attempts", attempts.coerceAtLeast(0))
            )
        }

        val apps = JSONObject()
        for ((key, value) in raw) {
            if (key.startsWith("ap_")) {
                val count = (value as? Number)?.toInt() ?: 0
                if (count > 0) apps.put(key.removePrefix("ap_"), count)
            }
        }

        val exits = JSONArray()
        val log = raw["ex_log"] as? String ?: ""
        for (line in log.split('\n')) {
            val separator = line.indexOf('|')
            if (separator <= 0) continue
            val timestamp = line.substring(0, separator).toLongOrNull() ?: continue
            exits.put(
                JSONObject()
                    .put("at", timestamp)
                    .put("reason", line.substring(separator + 1).take(160))
            )
        }

        val computed = computeStats(context)
        return JSONObject()
            .put("version", 1)
            .put("updated", System.currentTimeMillis())
            .put("goalMinutes", Store.int(context, "goal_min", 30))
            .put("streak", computed.streak)
            .put("bestStreak", computed.best)
            .put("days", days)
            .put("apps", apps)
            .put("exits", exits)
    }
}
