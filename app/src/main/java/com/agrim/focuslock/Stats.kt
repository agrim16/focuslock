package com.agrim.focuslock

import android.content.Context
import java.time.LocalDate
import java.util.TreeSet

data class DayStat(val date: LocalDate, val focusMs: Long, val isToday: Boolean)

data class StatsData(
    val todayMs: Long,
    val streak: Int,
    val best: Int,
    val week: List<DayStat>,
    val month: List<DayStat>,
    val weekMs: Long,
    val totalMs: Long,
    val sessionsWeek: Int,
    val sessionsTotal: Int,
    val attemptsToday: Int,
    val attemptsTotal: Int,
    val topApps: List<Pair<String, Int>>,
    val exits: List<Pair<Long, String>>
)

fun dateKey(d: LocalDate): Int = d.year * 10000 + d.monthValue * 100 + d.dayOfMonth

fun keyDate(k: Int): LocalDate = LocalDate.of(k / 10000, (k / 100) % 100, k % 100)

/**
 * A day "counts" for the streak when focus time reaches the daily goal.
 * The streak is not broken until a day actually ends without hitting the goal.
 */
fun computeStats(c: Context): StatsData {
    val goalMs = Store.int(c, "goal_min", 30) * 60_000L
    val raw = Store.statsMap(c)

    val focus = HashMap<Int, Long>()
    val sessionsByDay = HashMap<Int, Int>()
    val attemptsByDay = HashMap<Int, Int>()
    val perApp = HashMap<String, Int>()
    var sessionsTotal = 0
    var attemptsTotal = 0
    val exits = ArrayList<Pair<Long, String>>()

    for ((k, v) in raw) {
        when {
            k == "ex_log" -> {
                if (v is String) {
                    for (line in v.split('\n')) {
                        val idx = line.indexOf('|')
                        if (idx > 0) {
                            val ms = line.substring(0, idx).toLongOrNull()
                            if (ms != null) exits.add(ms to line.substring(idx + 1))
                        }
                    }
                }
            }
            k.startsWith("f_") -> {
                val day = k.substring(2).toIntOrNull()
                if (day != null && v is Long) focus[day] = v
            }
            k.startsWith("s_") -> {
                val day = k.substring(2).toIntOrNull()
                if (day != null && v is Int) {
                    sessionsByDay[day] = v
                    sessionsTotal += v
                }
            }
            k.startsWith("a_") -> {
                val day = k.substring(2).toIntOrNull()
                if (day != null && v is Int) {
                    attemptsByDay[day] = v
                    attemptsTotal += v
                }
            }
            k.startsWith("ap_") -> {
                if (v is Int) perApp[k.substring(3)] = v
            }
        }
    }

    val today = LocalDate.now()
    val month = (27 downTo 0).map { i ->
        val d = today.minusDays(i.toLong())
        DayStat(d, focus[dateKey(d)] ?: 0L, i == 0)
    }
    val week = month.takeLast(7)

    val qualifying = TreeSet<LocalDate>()
    for ((k, ms) in focus) {
        if (ms >= goalMs) {
            try {
                qualifying.add(keyDate(k))
            } catch (e: Exception) {
                // ignore a malformed key
            }
        }
    }

    var best = 0
    var run = 0
    var prev: LocalDate? = null
    for (d in qualifying) {
        run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
        if (run > best) best = run
        prev = d
    }

    var cursor = if (qualifying.contains(today)) today else today.minusDays(1)
    var streak = 0
    while (qualifying.contains(cursor)) {
        streak++
        cursor = cursor.minusDays(1)
    }

    return StatsData(
        todayMs = month.last().focusMs,
        streak = streak,
        best = best,
        week = week,
        month = month,
        weekMs = week.sumOf { it.focusMs },
        totalMs = focus.values.sum(),
        sessionsWeek = week.sumOf { sessionsByDay[dateKey(it.date)] ?: 0 },
        sessionsTotal = sessionsTotal,
        attemptsToday = attemptsByDay[dateKey(today)] ?: 0,
        attemptsTotal = attemptsTotal,
        topApps = perApp.entries.sortedByDescending { it.value }.take(3).map { it.key to it.value },
        exits = exits.sortedBy { it.first }
    )
}
