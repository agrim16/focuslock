package com.agrim.focuslock

import android.content.Context

data class Phase(val focus: Boolean, val ms: Long, val round: Int)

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
        p(c).edit()
            .putLong("start", System.currentTimeMillis())
            .putString("phases", encode(phases))
            .apply()
    }

    fun stop(c: Context) { p(c).edit().remove("phases").apply() }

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
        val s = session(c) ?: return
        val cur = s.cur(System.currentTimeMillis()) ?: return
        if (cur.phase.focus) return
        val out = ArrayList<Phase>()
        out.addAll(s.phases.subList(0, cur.index))
        if (cur.elapsed > 0) out.add(Phase(false, cur.elapsed, 0))
        out.addAll(s.phases.subList(cur.index + 1, s.phases.size))
        p(c).edit().putString("phases", encode(out)).apply()
    }
}
