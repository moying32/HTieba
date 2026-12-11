package dev.hydrogen.tieba.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design

@Composable
internal fun PostActionIcon(icon: ImageVector, description: String?, tint: Color = LocalContentColor.current) {
    ThemeIcon(icon, description, Modifier.size(Design.actionIcon), tint = tint, pixelEmphasis = true)
}

/** Original action glyphs on a shared 24-unit grid. Outline and selected silhouettes align. */
internal object PostActionIcons {
    private const val HeartPath = "M12 20.45 4.48 13.26a4.64 4.64 0 0 1 6.53-6.59L12 7.64l.99-.97a4.64 4.64 0 0 1 6.53 6.59Z"
    private const val StarPath = "m12 3.55 2.62 5.18 5.75.89-4.13 4.11.91 5.77L12 16.83 6.85 19.5l.91-5.77-4.13-4.11 5.75-.89Z"
    private const val BookmarkPath = "M7.4 4.25h9.2a1.4 1.4 0 0 1 1.4 1.4V20l-6-3.76L6 20V5.65a1.4 1.4 0 0 1 1.4-1.4Z"

    val Heart = vector("ActionHeart", HeartPath)
    val HeartSelected = vector("ActionHeartSelected", HeartPath, filled = true)
    val CloudSave = vector("ActionCloudSave", StarPath)
    val CloudSaved = vector("ActionCloudSaved", StarPath, filled = true)
    val LocalSave = vector("ActionLocalSave", BookmarkPath)
    val LocalSaved = vector("ActionLocalSaved", BookmarkPath, filled = true)
    val Comment = vector("ActionComment", "M8.2 4.6h7.6a5.15 5.15 0 0 1 5.15 5.15v2.1A5.15 5.15 0 0 1 15.8 17h-5.6l-4.9 3v-3.98a5.15 5.15 0 0 1-2.25-4.17v-2.1A5.15 5.15 0 0 1 8.2 4.6Z")
    val Reply = vector("ActionReply", "m9 6-5.25 5L9 16m-5.25-5h9.1a7 7 0 0 1 7 7v.75", mirror = true)
    val Share = vector("ActionShare", "M12 14V3.7m-3.65 3.7L12 3.7l3.65 3.7M7.1 10H5.9a1.4 1.4 0 0 0-1.4 1.4v7.15a1.4 1.4 0 0 0 1.4 1.4h12.2a1.4 1.4 0 0 0 1.4-1.4V11.4a1.4 1.4 0 0 0-1.4-1.4h-1.2")
    val Send = vector("ActionSend", "m3.7 9.85 16.6-5.55-4.9 15.4-3.72-6.95Zm7.98 2.9 4.01-3.82", mirror = true)
    val More = vector("ActionMore", "M5.6 12h.03m6.35 0h.04m6.35 0h.03", lineWidth = 2.65f)
    val Report = vector("ActionReport", "M5.3 20.5V4.1m0 1.45c4.55-3.4 8.25 2.7 13.4-.38v8.3c-5.15 3.08-8.85-3.02-13.4.38")

    private fun vector(name: String, path: String, filled: Boolean = false, mirror: Boolean = false,
        lineWidth: Float = 1.85f): ImageVector {
        val ink = SolidColor(Color.Black)
        return ImageVector.Builder(name, Design.actionIcon, Design.actionIcon, 24f, 24f, autoMirror = mirror)
            .addPath(PathParser().parsePathString(path).toNodes(), fill = if (filled) ink else null, stroke = ink,
                strokeLineWidth = lineWidth, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            .build()
    }
}
