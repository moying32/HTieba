package dev.hydrogen.tieba.ui

/** Gate parent gestures between touch sequences, never midway through a pinch. */
internal enum class ImageGestureNavigation {
    Idle, AllowedUntilRelease, BlockedUntilRelease;

    fun allowsNavigation(zoomed: Boolean): Boolean = when (this) {
        Idle -> !zoomed
        AllowedUntilRelease -> true
        BlockedUntilRelease -> false
    }

    companion object {
        fun onDown(zoomed: Boolean) = if (zoomed) BlockedUntilRelease else AllowedUntilRelease
    }
}
