package com.agrim.focuslock

/**
 * Rules for blocking only part of an app. Apps change their internal view IDs
 * now and then, so if a rule stops working, this is the one file to tweak.
 *
 * idHints:         a VISIBLE view whose id contains one of these means "inside the blocked part"
 * selectedIdHints: a SELECTED view (active tab) whose id contains one of these
 * selectedLabels:  a SELECTED view whose label/text matches one of these
 */
data class PartRule(
    val pkg: String,
    val label: String,
    val idHints: List<String>,
    val selectedIdHints: List<String>,
    val selectedLabels: List<String>
)

object Rules {
    val all = listOf(
        PartRule(
            pkg = "com.instagram.android",
            label = "Reels",
            idHints = listOf("clips_viewer", "root_clips_layout"),
            selectedIdHints = listOf("clips_tab"),
            selectedLabels = emptyList()
        ),
        PartRule(
            pkg = "com.google.android.youtube",
            label = "Shorts",
            idHints = listOf("reel_player", "reel_recycler", "reel_watch"),
            selectedIdHints = emptyList(),
            selectedLabels = listOf("Shorts")
        )
    )

    fun forPkg(pkg: String): PartRule? = all.firstOrNull { it.pkg == pkg }
}
