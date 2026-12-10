package com.agrim.focuslock

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Phase(val focus: Boolean, val ms: Long, val round: Int)

data class Preset(
    val name: String,
    val blocked: Set<String>,
    val partial: Set<String>,
    val cycles: Boolean,
    val single: Int,
    val focus: Int,
    val brk: Int,
    val rounds: Int,
    val strict: Boolean
)

data class Session(val start: Long, val phases: List<Phase>) {
    val end: Long get() = start + phases.sumOf { it.ms }
    val rounds: Int get() = phases.maxOfOrNull { it.round } ?: 1

    data class Cur(val index: Int, val phase: Phase, val elapsed: Long) {
        val remaining: Long get() = phase.ms - elapsed
    }

    fun cur(now: Long): Cur? {
        var t = start
        for ((i, p) in phases.withIndex()) {
            if (now < t + p.ms) return Cur(i, p, now - t)
            t += p.ms
        }
        return null
    }
}

fun buildPlan(cycles: Boolean, focusMin: Int, breakMin: Int, rounds: Int): List<Phase> {
    if (!cycles) return listOf(Phase(true, focusMin * 60_000L, 1))
    val out = ArrayList<Phase>()
    for (r in 1..rounds) {
        out.add(Phase(true, focusMin * 60_000L, r))
        if (r < rounds) out.add(Phase(false, breakMin * 60_000L, 0))
    }
    return out
}

object Store {
    private fun p(c: Context) = c.getSharedPreferences("focuslock", Context.MODE_PRIVATE)
    private fun stats(c: Context) = c.getSharedPreferences("focusstats", Context.MODE_PRIVATE)

    private fun getSet(c: Context, key: String): Set<String> =
        HashSet(p(c).getStringSet(key, emptySet()) ?: emptySet())

    private fun putSet(c: Context, key: String, s: Set<String>) {
        p(c).edit().putStringSet(key, HashSet(s)).apply()
    }

    fun blocked(c: Context): Set<String> = getSet(c, "blocked")
    fun setBlocked(c: Context, s: Set<String>) = putSet(c, "blocked", s)
    fun partial(c: Context): Set<String> = getSet(c, "partial")
    fun setPartial(c: Context, s: Set<String>) = putSet(c, "partial", s)

    fun int(c: Context, key: String, def: Int): Int = p(c).getInt(key, def)
    fun setInt(c: Context, key: String, v: Int) { p(c).edit().putInt(key, v).apply() }

    fun strict(c: Context): Boolean = p(c).getBoolean("strict", false)
    fun setStrict(c: Context, v: Boolean) { p(c).edit().putBoolean("strict", v).apply() }

    private fun encode(ps: List<Phase>): String =
        ps.joinToString(";") { "${if (it.focus) "F" else "B"}:${it.ms}:${it.round}" }

    private fun decode(s: String): List<Phase> = s.split(';').mapNotNull {
        val a = it.split(':')
        if (a.size < 3) null else try {
            Phase(a[0] == "F", a[1].toLong(), a[2].toInt())
        } catch (e: Exception) {
            null
        }
    }

    fun session(c: Context): Session? {
        val s = p(c).getString("phases", "") ?: ""
        if (s.isEmpty()) return null
        val ph = decode(s)
        if (ph.isEmpty()) return null
        return Session(p(c).getLong("start", 0L), ph)
    }

    fun start(c: Context, phases: List<Phase>) {
        settle(c, true) // close out any old, already-finished session first
        val now = System.currentTimeMillis()
        p(c).edit()
            .putLong("start", now)
            .putString("phases", encode(phases))
            .putLong("credited", now)
            .apply()
    }

    fun stop(c: Context) {
        settle(c, true)
        p(c).edit().remove("phases").remove("credited").apply()
    }

    fun active(c: Context): Boolean {
        val s = session(c) ?: return false
        return System.currentTimeMillis() < s.end
    }

    fun blockingNow(c: Context): Boolean {
        val s = session(c) ?: return false
        return s.cur(System.currentTimeMillis())?.phase?.focus == true
    }

    /** Pause blocking for [minutes]; the rest of the current focus block is kept. */
    fun insertBreak(c: Context, minutes: Int) {
        settle(c, true)
        val s = session(c) ?: return
        val cur = s.cur(System.currentTimeMillis()) ?: return
        if (!cur.phase.focus) return
        val out = ArrayList<Phase>()
        out.addAll(s.phases.subList(0, cur.index))
        if (cur.elapsed > 0) out.add(Phase(true, cur.elapsed, cur.phase.round))
        out.add(Phase(false, minutes * 60_000L, 0))
        out.add(Phase(true, cur.remaining, cur.phase.round))
        out.addAll(s.phases.subList(cur.index + 1, s.phases.size))
        p(c).edit().putString("phases", encode(out)).apply()
    }

    fun skipBreak(c: Context) {
        settle(c, true)
        val s = session(c) ?: return
        val cur = s.cur(System.currentTimeMillis()) ?: return
        if (cur.phase.focus) return
        val out = ArrayList<Phase>()
        out.addAll(s.phases.subList(0, cur.index))
        if (cur.elapsed > 0) out.add(Phase(false, cur.elapsed, 0))
        out.addAll(s.phases.subList(cur.index + 1, s.phases.size))
        p(c).edit().putString("phases", encode(out)).apply()
    }

    // ---------------- stats ----------------

    /**
     * Credits the focus time that has passed since the last call to the daily totals.
     * Safe to call often. When the session has ended it is counted as completed and cleared.
     */
    fun settle(c: Context, force: Boolean = false) {
        val s = session(c) ?: return
        val now = System.currentTimeMillis()
        val wm = p(c).getLong("credited", s.start)
        val upTo = minOf(now, s.end)
        val finished = now >= s.end
        if (!finished && !force && upTo - wm < 5000) return

        if (upTo > wm) {
            var t = s.start
            for (ph in s.phases) {
                val a = t
                val b = t + ph.ms
                t = b
                if (!ph.focus) continue
                val from = maxOf(a, wm)
                val to = minOf(b, upTo)
                if (to > from) addFocus(c, from, to)
            }
            p(c).edit().putLong("credited", upTo).apply()
        }

        if (finished) {
            val sp = stats(c)
            val d = Instant.ofEpochMilli(s.end - 1).atZone(ZoneId.systemDefault()).toLocalDate()
            val k = "s_" + dateKey(d)
            sp.edit().putInt(k, sp.getInt(k, 0) + 1).apply()
            p(c).edit().remove("phases").remove("credited").apply()
        }
    }

    private fun addFocus(c: Context, from: Long, to: Long) {
        val sp = stats(c)
        val ed = sp.edit()
        val zone = ZoneId.systemDefault()
        var t = from
        while (t < to) {
            val date = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
            val nextMidnight = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val next = minOf(nextMidnight, to)
            val key = "f_" + dateKey(date)
            ed.putLong(key, sp.getLong(key, 0L) + (next - t))
            t = next
        }
        ed.apply()
    }

    fun recordAttempt(c: Context, pkg: String) {
        val sp = stats(c)
        val k = "a_" + dateKey(LocalDate.now())
        sp.edit()
            .putInt(k, sp.getInt(k, 0) + 1)
            .putInt("ap_$pkg", sp.getInt("ap_$pkg", 0) + 1)
            .apply()
    }

    fun statsMap(c: Context): Map<String, Any?> = stats(c).all

    // ---------------- misc settings ----------------

    fun str(c: Context, key: String, def: String): String = p(c).getString(key, def) ?: def
    fun setStr(c: Context, key: String, v: String) { p(c).edit().putString(key, v).apply() }

    // ---------------- strict mode ----------------

    fun strictLocked(c: Context): Boolean {
        val s = session(c) ?: return false
        return strict(c) && System.currentTimeMillis() < s.end
    }

    fun recordEmergency(c: Context, reason: String) {
        val sp = stats(c)
        val clean = reason.replace('|', ' ').replace('\n', ' ').trim()
        val old = sp.getString("ex_log", "") ?: ""
        val lines = (old.split('\n').filter { it.isNotBlank() } + "${System.currentTimeMillis()}|$clean").takeLast(20)
        sp.edit().putString("ex_log", lines.joinToString("\n")).apply()
    }

    // ---------------- presets ----------------

    private fun strSet(a: JSONArray?): Set<String> {
        if (a == null) return emptySet()
        val out = HashSet<String>()
        for (i in 0 until a.length()) out.add(a.getString(i))
        return out
    }

    fun presets(c: Context): List<Preset> {
        val s = p(c).getString("presets", "") ?: ""
        if (s.isEmpty()) return emptyList()
        return try {
            val arr = JSONArray(s)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Preset(
                    name = o.getString("name"),
                    blocked = strSet(o.optJSONArray("blocked")),
                    partial = strSet(o.optJSONArray("partial")),
                    cycles = o.optBoolean("cycles", false),
                    single = o.optInt("single", 45),
                    focus = o.optInt("focus", 25),
                    brk = o.optInt("brk", 5),
                    rounds = o.optInt("rounds", 4),
                    strict = o.optBoolean("strict", false)
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun savePresets(c: Context, list: List<Preset>) {
        val arr = JSONArray()
        for (pr in list) {
            arr.put(
                JSONObject()
                    .put("name", pr.name)
                    .put("blocked", JSONArray(pr.blocked.toList()))
                    .put("partial", JSONArray(pr.partial.toList()))
                    .put("cycles", pr.cycles)
                    .put("single", pr.single)
                    .put("focus", pr.focus)
                    .put("brk", pr.brk)
                    .put("rounds", pr.rounds)
                    .put("strict", pr.strict)
            )
        }
        p(c).edit().putString("presets", arr.toString()).apply()
    }

    fun applyPreset(c: Context, pr: Preset) {
        setBlocked(c, pr.blocked)
        setPartial(c, pr.partial)
        setInt(c, "mode", if (pr.cycles) 1 else 0)
        setInt(c, "single_min", pr.single)
        setInt(c, "focus_min", pr.focus)
        setInt(c, "break_min", pr.brk)
        setInt(c, "rounds", pr.rounds)
        setStrict(c, pr.strict)
    }

    // ---------------- daily limits ----------------

    fun limits(c: Context): Map<String, Int> {
        val out = HashMap<String, Int>()
        for (s in getSet(c, "limits")) {
            val i = s.lastIndexOf('|')
            if (i > 0) {
                val m = s.substring(i + 1).toIntOrNull()
                if (m != null) out[s.substring(0, i)] = m
            }
        }
        return out
    }

    fun setLimit(c: Context, pkg: String, minutes: Int?) {
        val m = limits(c).toMutableMap()
        if (minutes == null) m.remove(pkg) else m[pkg] = minutes
        putSet(c, "limits", m.map { "${it.key}|${it.value}" }.toSet())
    }
}
