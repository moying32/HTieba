package dev.hydrogen.tieba.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design

@Composable
internal fun ReadingBackupSettings(model: TiebaViewModel, onBack: () -> Unit) {
    val backup = model.readingBackup
    val busy = backup.busy != null
    var includeHistory by rememberSaveable { mutableStateOf(false) }
    var exportHistory by rememberSaveable { mutableStateOf(false) }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) backup.export(uri, exportHistory)
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) backup.inspect(uri)
    }
    val count = model.bookmarks.size
    val historyCount = model.history.size
    Column(Modifier.fillMaxSize()) {
        ScreenHeading("阅读备份", onBack = onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = Design.pageInset, vertical = Design.space16),
            verticalArrangement = Arrangement.spacedBy(Design.space12)) {
            Text("导出", style = MaterialTheme.typography.titleMedium)
            Text("本机有 $count 条收藏和 $historyCount 条浏览历史。文件仅保存帖子链接所需信息、标题和吧名。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PreferenceSwitch("包含浏览历史", "将访问过的帖子一同写入备份文件", includeHistory,
                onChange = { includeHistory = it }, enabled = !busy)
            BubbleOutlinedButton(onClick = {
                exportHistory = includeHistory
                backup.clearResult()
                exportFile.launch("HTieba-reading-backup.json")
            }, enabled = !busy && (count > 0 || includeHistory && historyCount > 0)) { Text("导出备份") }
            if (count == 0 && (!includeHistory || historyCount == 0)) {
                Text(if (historyCount > 0) "开启「包含浏览历史」即可备份历史。" else "有收藏或浏览历史后即可导出。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("导入", style = MaterialTheme.typography.titleMedium)
            Text("从 JSON 备份添加缺少的记录。现有记录会保留，重复项目会跳过。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BubbleOutlinedButton(onClick = {
                backup.clearResult()
                importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }, enabled = !busy) { Text("选择备份文件") }
            backup.busy?.let { LoadingRow(it) }
            if (backup.preview == null) backup.result?.let { (message, error) -> BackupMessage(message, error) }
        }
    }
    backup.preview?.let { file ->
        val hasRecords = file.bookmarks.isNotEmpty() || !file.history.isNullOrEmpty()
        AlertDialog(
            onDismissRequest = backup::dismissPreview,
            title = { Text("备份预览") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Design.space8)) {
                    Text("本地收藏 ${file.bookmarks.size} 条")
                    file.history?.let { Text("浏览历史 ${it.size} 条") }
                    Text(if (hasRecords) "确认后将记录合并到这台设备。" else "这个备份没有可导入的记录。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    backup.busy?.let { LoadingRow(it) }
                    backup.result?.let { (message, error) -> BackupMessage(message, error) }
                }
            },
            confirmButton = {
                if (hasRecords) BubbleTextButton(onClick = backup::restore, enabled = !busy) { Text("合并导入") }
                else BubbleTextButton(onClick = backup::dismissPreview) { Text("关闭") }
            },
            dismissButton = {
                if (hasRecords) BubbleTextButton(onClick = backup::dismissPreview, enabled = !busy) { Text("取消") }
            },
        )
    }
}

@Composable
private fun BackupMessage(message: String, error: Boolean) {
    Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
}
