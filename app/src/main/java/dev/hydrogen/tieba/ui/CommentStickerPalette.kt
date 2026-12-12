package dev.hydrogen.tieba.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.DraftImage
import dev.hydrogen.tieba.data.SavedSticker
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommentStickerPalette(controller: StickerController, images: List<DraftImage>, limit: Int,
    onAttach: (SavedSticker) -> Unit) {
    var managing by rememberSaveable { mutableStateOf(false) }
    val target = LocalTouchTarget.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Design.space4)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("收藏表情", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (controller.entries.isNotEmpty()) BubbleTextButton(onClick = { managing = !managing },
                modifier = Modifier.sizeIn(minWidth = target, minHeight = target)) { Text(if (managing) "完成" else "管理") }
        }
        controller.error?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (controller.entries.isEmpty()) BubbleTextButton(onClick = controller::reload, enabled = !controller.busy,
                modifier = Modifier.sizeIn(minWidth = target, minHeight = target)) { Text("重试") }
        }
        if (controller.busy) LoadingRow("正在更新表情收藏")
        else if (controller.entries.isEmpty() && controller.error == null) {
            Text("打开帖内图片，点按心形按钮即可收藏。", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Design.space8),
            verticalArrangement = Arrangement.spacedBy(Design.space8)) {
            controller.entries.forEachIndexed { index, sticker ->
                key(sticker.id) {
                    val used = images.any { it.uri == sticker.uri }
                    val label = if (managing) "移除收藏表情 ${index + 1}" else "添加收藏表情 ${index + 1}"
                    Surface(onClick = { if (managing) controller.remove(sticker.id) else onAttach(sticker) },
                        enabled = !controller.busy && (managing || (!used && images.size < limit)),
                        shape = RoundedCornerShape(Design.space12), modifier = Modifier.size(maxOf(target, 60.dp))) {
                        Box(contentAlignment = Alignment.Center) {
                            PostImage(sticker.uri, Modifier.fillMaxSize().clip(RoundedCornerShape(Design.space12)),
                                contentScale = ContentScale.Fit, previewAvailable = false, accessibilityLabel = label)
                            if (managing || used) Surface(Modifier.align(Alignment.TopEnd), shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface) {
                                ThemeIcon(if (managing) Icons.Outlined.Close else Icons.Outlined.Check,
                                    if (!managing) "已添加" else null, Modifier.padding(Design.space4).size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
