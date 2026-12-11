package dev.hydrogen.tieba.ui

internal fun settingsDepth(page: String?): Int = when (page) {
    null -> 0
    "themes", "fonts", "filters", "privacy-filters", "cloud-blacklist", "about-updates" -> 2
    "guide" -> 3
    else -> 1
}

internal fun settingsDirection(from: String?, to: String?): Int =
    if (settingsDepth(to) >= settingsDepth(from)) 1 else -1

internal fun settingsParent(page: String?): String? = when (page) {
    "guide" -> "themes"
    "themes" -> "appearance"
    "fonts" -> "size"
    "filters" -> "media"
    "privacy-filters", "cloud-blacklist" -> "privacy"
    "about-updates" -> "about"
    else -> null
}
