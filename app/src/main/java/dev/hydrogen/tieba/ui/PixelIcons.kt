package dev.hydrogen.tieba.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.VisualStyle
import dev.hydrogen.tieba.ui.theme.LocalVisualStyle
import kotlin.math.abs
import kotlin.math.round

@Composable
internal fun ThemeIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    pixelEmphasis: Boolean = false,
) {
    val name = imageVector.name.substringAfterLast('.').replace("AutoMirrored", "").trimStart('.')
    val pixel = LocalVisualStyle.current == VisualStyle.Pixel
    val mirror = imageVector.autoMirror && LocalLayoutDirection.current == LayoutDirection.Rtl
    val cartoon = if (pixel) cartoonIconNames[name] else null
    if (cartoon != null) {
        CartoonPixelIcon(cartoon, modifier, tint, contentDescription, mirror)
        return
    }
    val glyph = if (pixel) pixelIcons[name] else null
    if (glyph == null) {
        Icon(imageVector, contentDescription, modifier, tint)
        return
    }
    Canvas(modifier.iconSemantics(contentDescription).size(24.dp)) {
        val unit = size.minDimension * .91f / maxOf(glyph.width, glyph.height)
        val left = (size.width - glyph.width * unit) / 2f
        val top = (size.height - glyph.height * unit) / 2f
        val weight = if (pixelEmphasis) .34f else .23f
        for (index in glyph.cells) {
            val column = index % 16 - glyph.minX
            val x = if (mirror) glyph.width - 1 - column else column
            val y = index / 16 - glyph.minY
            val x0 = round(left + x * unit - weight * unit / 2f)
            val y0 = round(top + y * unit - weight * unit / 2f)
            val x1 = round(left + (x + 1f + weight / 2f) * unit)
            val y1 = round(top + (y + 1f + weight / 2f) * unit)
            drawRect(tint, Offset(x0, y0), Size(x1 - x0, y1 - y0))
        }
    }
}

private fun Modifier.iconSemantics(description: String?) = if (description == null) this else semantics {
    contentDescription = description
    role = Role.Image
}

internal class CartoonPixelGlyph(vararg rows: String) {
    internal val runs = buildList {
        for ((y, row) in rows.withIndex()) {
            var start = 0
            while (start < row.length) {
                val ink = row[start]
                var end = start + 1
                while (end < row.length && row[end] == ink) end++
                if (ink != '.') add(PixelRun(start, end, y, ink))
                start = end
            }
        }
    }
}

internal data class PixelRun(val start: Int, val end: Int, val y: Int, val ink: Char)

private val lightPixelAccents = mapOf(
    'h' to Color(0xFFFB88A4), 'b' to Color(0xFF9AD7F2),
    'v' to Color(0xFFCBB1F7), 'm' to Color(0xFFB3E2AA),
)
private val darkPixelAccents = mapOf(
    'h' to Color(0xFFE9769A), 'b' to Color(0xFF75BCDF),
    'v' to Color(0xFFAF93E5), 'm' to Color(0xFF8ACC97),
)

@Composable
internal fun CartoonPixelIcon(
    name: String,
    modifier: Modifier,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null,
    mirror: Boolean = false,
) {
    val glyph = cartoonPixelGlyphs.getValue(name)
    val colors = MaterialTheme.colorScheme
    val accents = if (colors.background.luminance() < .5f) darkPixelAccents else lightPixelAccents
    Canvas(modifier.iconSemantics(contentDescription).size(24.dp)) {
        val unit = size.minDimension / 16f
        val left = (size.width - size.minDimension) / 2f
        val top = (size.height - size.minDimension) / 2f
        for ((start, end, y, ink) in glyph.runs) {
            val x0 = round(left + (if (mirror) 16 - end else start) * unit)
            val x1 = round(left + (if (mirror) 16 - start else end) * unit)
            val y0 = round(top + y * unit)
            val y1 = round(top + (y + 1) * unit)
            val fill = if (ink == 'y') colors.tertiary else accents[ink]
            val color = fill?.copy(alpha = tint.alpha) ?: tint
            drawRect(color, Offset(x0, y0), Size(x1 - x0, y1 - y0))
        }
    }
}

private val cartoonIconNames = mapOf(
    "Home" to "home", "Explore" to "explore", "Add" to "add",
    "ChatBubbleOutline" to "messages", "ChatBubble" to "messages-on",
    "PersonOutline" to "person", "Person" to "person-on", "Search" to "search",
    "ArrowBack" to "back", "ArrowForward" to "forward", "ChevronRight" to "chevron-right",
    "KeyboardArrowRight" to "chevron-right", "KeyboardArrowDown" to "chevron-down", "ExpandMore" to "chevron-down",
    "KeyboardArrowUp" to "chevron-up", "ExpandLess" to "chevron-up", "MoreHoriz" to "more", "ActionMore" to "more",
    "ActionComment" to "comment", "ActionReply" to "reply", "ActionHeart" to "heart", "FavoriteBorder" to "heart",
    "ActionHeartSelected" to "heart-on", "Favorite" to "heart-on", "ActionLocalSave" to "bookmark",
    "BookmarkBorder" to "bookmark", "ActionLocalSaved" to "bookmark-on", "Bookmark" to "bookmark-on",
    "ActionCloudSave" to "star", "StarOutline" to "star", "ActionCloudSaved" to "star-on", "Star" to "star-on",
    "ActionShare" to "share", "Share" to "share", "Edit" to "edit", "ActionReport" to "report", "Flag" to "report",
    "ActionSend" to "send", "Send" to "send", "Notifications" to "bell", "NotificationsNone" to "bell",
    "AlternateEmail" to "at", "Group" to "group", "People" to "group", "History" to "history",
    "PushPin" to "pin", "Check" to "check", "Close" to "close", "Info" to "info", "Shield" to "shield",
    "Refresh" to "refresh", "Replay" to "refresh", "Settings" to "settings", "Tune" to "filters",
    "Image" to "image", "Download" to "download", "DeleteOutline" to "trash", "Delete" to "trash",
    "ContentCopy" to "copy", "Link" to "link", "Fullscreen" to "fullscreen", "PlayArrow" to "play", "Pause" to "pause",
)

private class PixelGlyph(val cells: IntArray) {
    val minX = cells.minOf { it % 16 }
    val minY = cells.minOf { it / 16 }
    val width = cells.maxOf { it % 16 } - minX + 1
    val height = cells.maxOf { it / 16 } - minY + 1
}

/** Each path is drawn on a 16×16 grid, using hexadecimal x/y pairs. */
private fun glyph(vararg paths: String): PixelGlyph {
    val cells = linkedSetOf<Int>()
    for (path in paths) {
        val points = path.split(' ').map { it[0].digitToInt(16) to it[1].digitToInt(16) }
        cells += points.first().let { (x, y) -> y * 16 + x }
        for ((start, end) in points.zipWithNext()) {
            var (x, y) = start
            val (targetX, targetY) = end
            val dx = abs(targetX - x)
            val dy = -abs(targetY - y)
            val stepX = if (x < targetX) 1 else -1
            val stepY = if (y < targetY) 1 else -1
            var error = dx + dy
            while (x != targetX || y != targetY) {
                val twice = error * 2
                if (twice >= dy) { error += dy; x += stepX }
                if (twice <= dx) { error += dx; y += stepY }
                cells += y * 16 + x
            }
        }
    }
    return PixelGlyph(cells.toIntArray())
}

private val pixelIcons = mapOf(
    "KeyboardArrowLeft" to glyph("a3 58 ad", "93 48 9d"),
    "NorthWest" to glyph("33 93", "33 39", "33 cc", "34 cd"),
    "ThumbUp" to glyph("2d 29 49 72 92 95 d5 e7 cd 2d", "4a 4d", "6b bb"),
    "Article" to glyph("32 b2 d4 dd 3d 32", "a2 a5 d5", "57 b7", "59 b9", "5b 9b"),
    "Forum" to glyph("22 b2 b8 68 3b 38 28 22", "44 94", "46 86", "d5 e5 eb cb cc 8b 6b 69"),
    "GroupAdd" to glyph("41 81 a3 a6 88 48 26 23 41", "1d 1b 3a 9a bb bd 1d", "ba ea", "d8 dc"),
    "ImageNotSupported" to glyph("32 d2 d8", "dd 3d 35", "22 dd", "23 de"),
    "AddPhotoAlternate" to glyph("32 82", "32 3d dd d8", "3a 66 a9 b7 da", "a4 e4", "c2 c6"),
    "Wallpaper" to glyph("22 52", "22 25", "a2 d2 d5", "2a 2d 5d", "ad dd da", "4a 76 a8 ba"),
    "Circle" to glyph("66 96 99 69 66", "67 97", "68 98"),
    "LocalFireDepartment" to glyph("81 a4 a8 c5 e8 eb bd 5d 2b 28 66 81", "8c 6a 88 aa 8c"),
    "FullscreenExit" to glyph("53 56 26", "a3 a6 d6", "29 59 5c", "d9 a9 ac"),
    "FastForward" to glyph("33 3c 87 33", "93 9c e7 93", "45 67 49", "a5 c7 a9"),
    "VolumeOff" to glyph("32 dc", "35 55 83 88", "39 59 8c 8a", "35 39"),
    "VolumeUp" to glyph("35 55 83 8c 59 39 35", "a5 b6 b9 aa", "c3 e5 ea cc"),
)
