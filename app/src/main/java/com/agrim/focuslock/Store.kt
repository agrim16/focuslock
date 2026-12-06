package com.agrim.focuslock

import android.content.Context

object Store {
    private fun p(c: Context) = c.getSharedPreferences("focuslock", Context.MODE_PRIVATE)

    fun blocked(c: Context): Set<String> =
        HashSet(p(c).getStringSet("blocked", emptySet()) ?: emptySet())

    fun setBlocked(c: Context, s: Set<String>) {
        p(c).edit().putStringSet("blocked", HashSet(s)).apply()
    }

    fun endTime(c: Context): Long = p(c).getLong("end", 0L)
    fun total(c: Context): Long = p(c).getLong("total", 1L)
    fun strict(c: Context): Boolean = p(c).getBoolean("strict", false)
    fun setStrict(c: Context, v: Boolean) { p(c).edit().putBoolean("strict", v).apply() }
    fun lastMinutes(c: Context): Int = p(c).getInt("last", 25)

    fun start(c: Context, minutes: Int) {
        val ms = minutes * 60_000L
        p(c).edit()
            .putLong("end", System.currentTimeMillis() + ms)
            .putLong("total", ms)
            .putInt("last", minutes)
            .apply()
    }

    fun stop(c: Context) { p(c).edit().putLong("end", 0L).apply() }

    fun active(c: Context): Boolean = endTime(c) > System.currentTimeMillis()
}
