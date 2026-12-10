package com.agrim.focuslock

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import java.net.URLEncoder
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.time.LocalDate
import java.util.UUID

data class Member(
    val uid: String,
    val name: String,
    val days: Map<Int, Int>,
    val total: Long,
    val streak: Int,
    val updated: Long
) {
    fun today(): Int = days[dateKey(LocalDate.now())] ?: 0
    fun week(): Int {
        val t = LocalDate.now()
        return (0..6).sumOf { days[dateKey(t.minusDays(it.toLong()))] ?: 0 }
    }
}

data class GroupData(val name: String, val members: List<Member>)

/**
 * Study groups on a Firebase Realtime Database, talked to over plain HTTPS (REST).
 * Everything here blocks, so call it from a background thread.
 */
object Groups {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    val configured: Boolean get() = BuildConfig.FB_URL.isNotBlank()

    private fun base(): String = BuildConfig.FB_URL.trim().trimEnd('/')

    /** Returns the response body, or null when the request failed. */
    private fun http(method: String, path: String, body: String? = null): String? {
        var conn: HttpURLConnection? = null
        return try {
            val user = FirebaseAuth.getInstance().currentUser ?: return null
            val token = Tasks.await(user.getIdToken(false)).token ?: return null
            val authQuery = URLEncoder.encode(token, "UTF-8")
            conn = URL("${base()}/$path.json?auth=$authQuery").openConnection() as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Content-Type", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun code(c: Context): String = Store.str(c, "grp_code", "")
    fun inGroup(c: Context): Boolean = code(c).isNotEmpty()
    fun myName(c: Context): String = Store.str(c, "display_name", "")
    fun setName(c: Context, n: String) = Store.setStr(c, "display_name", n.trim().take(20))

    fun uid(c: Context): String {
        return FirebaseAuth.getInstance().currentUser?.uid ?: ""
    }

    private fun randomCode(): String {
        val r = SecureRandom()
        val sb = StringBuilder()
        repeat(6) { sb.append(ALPHABET[r.nextInt(ALPHABET.length)]) }
        return sb.toString()
    }

    /** true / false, or null when the server couldn't be reached. */
    private fun exists(code: String): Boolean? {
        val r = http("GET", "groups/$code/name") ?: return null
        return r.trim() != "null"
    }

    private fun payload(c: Context): String {
        val st = computeStats(c)
        val days = JSONObject()
        for (d in st.month.takeLast(14)) {
            val m = (d.focusMs / 60_000L).toInt()
            if (m > 0) days.put(dateKey(d.date).toString(), minOf(m, 1440))
        }
        return JSONObject()
            .put("name", myName(c))
            .put("updated", System.currentTimeMillis())
            .put("total", st.totalMs / 60_000L)
            .put("streak", st.streak)
            .put("days", days)
            .toString()
    }

    /** Uploads my own focus numbers. */
    fun syncSelf(c: Context): Boolean {
        val code = code(c)
        if (code.isEmpty() || myName(c).isBlank()) return false
        return http("PUT", "groups/$code/members/${uid(c)}", payload(c)) != null
    }

    /** Returns (code, null) on success or (null, error message). */
    fun create(c: Context, groupName: String): Pair<String?, String?> {
        repeat(5) {
            val code = randomCode()
            val ex = exists(code) ?: return null to "Couldn't reach the server. Check your internet."
            if (!ex) {
                val ok = http("PUT", "groups/$code/name", JSONObject.quote(groupName.trim().take(30)))
                    ?: return null to "Couldn't create the group. Is the database set up?"
                http("PUT", "groups/$code/created", System.currentTimeMillis().toString())
                Store.setStr(c, "grp_code", code)
                syncSelf(c)
                return code to null
            }
        }
        return null to "Something went wrong. Try again."
    }

    /** Returns an error message, or null on success. */
    fun join(c: Context, raw: String): String? {
        val code = raw.trim().uppercase()
        if (!Regex("^[A-Z0-9]{6}$").matches(code)) return "Codes are 6 letters or numbers."
        val ex = exists(code) ?: return "Couldn't reach the server. Check your internet."
        if (!ex) return "No group with that code."
        Store.setStr(c, "grp_code", code)
        if (!syncSelf(c)) {
            Store.setStr(c, "grp_code", "")
            return "Couldn't join. Try again."
        }
        return null
    }

    fun leave(c: Context) {
        val code = code(c)
        if (code.isNotEmpty()) http("DELETE", "groups/$code/members/${uid(c)}")
        Store.setStr(c, "grp_code", "")
    }

    fun fetch(c: Context): GroupData? {
        val code = code(c)
        if (code.isEmpty()) return null
        val text = http("GET", "groups/$code") ?: return null
        if (text.trim() == "null") return null
        return try {
            val o = JSONObject(text)
            val list = ArrayList<Member>()
            val mo = o.optJSONObject("members")
            if (mo != null) {
                val keys = mo.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val m = mo.optJSONObject(k) ?: continue
                    val days = HashMap<Int, Int>()
                    val d = m.optJSONObject("days")
                    if (d != null) {
                        val dk = d.keys()
                        while (dk.hasNext()) {
                            val key = dk.next()
                            val kk = key.toIntOrNull()
                            if (kk != null) days[kk] = d.optInt(key)
                        }
                    }
                    list.add(
                        Member(
                            k,
                            m.optString("name", "?"),
                            days,
                            m.optLong("total"),
                            m.optInt("streak"),
                            m.optLong("updated")
                        )
                    )
                }
            }
            GroupData(o.optString("name", "Study group"), list)
        } catch (e: Exception) {
            null
        }
    }
}
