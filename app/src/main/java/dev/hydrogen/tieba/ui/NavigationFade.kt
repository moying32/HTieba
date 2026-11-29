package dev.hydrogen.tieba.ui

internal fun resolveNavigationFadeTransparency(glassTransparency: Float, customTransparency: Float?): Float =
    customTransparency?.coerceIn(0f, 1f) ?: (.20f + glassTransparency.coerceIn(0f, 1f) * .35f)

internal fun navigationFadeOpacity(enabled: Boolean, transparency: Float): Float =
    if (enabled) 1f - transparency.coerceIn(0f, 1f) else 0f
