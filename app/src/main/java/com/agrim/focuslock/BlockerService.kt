package com.agrim.focuslock

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class BlockerService : AccessibilityService() {

    private var lastScan = 0L
    private var lastAct = 0L
    private var strikes = 0
    private var strikeStart = 0L
    private val lastAttempt = HashMap<String, Long>()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (pkg !in Store.blocked(this)) return
        if (!Store.blockingNow(this)) return

        val rule = Rules.forPkg(pkg)
        if (rule != null && pkg in Store.partial(this)) {
            partialCheck(rule)
        } else if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            noteAttempt(pkg)
            val i = Intent(this, BlockActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
                .putExtra("pkg", pkg)
            startActivity(i)
        }
    }

    /** Counts a blocked try, at most once every 3 seconds per app. */
    private fun noteAttempt(pkg: String) {
        val now = SystemClock.uptimeMillis()
        val last = lastAttempt[pkg]
        if (last != null && now - last < 3000) return
        lastAttempt[pkg] = now
        Store.recordAttempt(this, pkg)
    }

    private fun partialCheck(rule: PartRule) {
        val now = SystemClock.uptimeMillis()
        if (now - lastScan < 350) return
        lastScan = now
        if (now - lastAct < 1200) return

        val root = rootInActiveWindow ?: return
        val hit = try {
            root.packageName?.toString() == rule.pkg && scan(root, rule, 0)
        } finally {
            root.recycle()
        }
        if (!hit) return

        lastAct = now
        if (now - strikeStart > 6000) {
            strikes = 0
            strikeStart = now
        }
        strikes++
        noteAttempt(rule.pkg)
        Toast.makeText(this, "${rule.label} is blocked while you focus", Toast.LENGTH_SHORT).show()
        performGlobalAction(
            if (strikes >= 3) GLOBAL_ACTION_HOME else GLOBAL_ACTION_BACK
        )
    }

    private fun scan(node: AccessibilityNodeInfo?, rule: PartRule, depth: Int): Boolean {
        if (node == null || depth > 30) return false
        val id = node.viewIdResourceName
        if (id != null) {
            if (node.isVisibleToUser && rule.idHints.any { id.contains(it) }) return true
            if (node.isSelected && rule.selectedIdHints.any { id.contains(it) }) return true
        }
        if (node.isSelected && rule.selectedLabels.isNotEmpty()) {
            val d = node.contentDescription?.toString()
            val t = node.text?.toString()
            val match = rule.selectedLabels.any { l ->
                (d != null && d.startsWith(l, ignoreCase = true)) ||
                    (t != null && t.equals(l, ignoreCase = true))
            }
            if (match) return true
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = scan(child, rule, depth + 1)
            child.recycle()
            if (hit) return true
        }
        return false
    }

    override fun onInterrupt() {}
}
