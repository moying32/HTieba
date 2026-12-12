package dev.hydrogen.tieba.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.hydrogen.tieba.data.LocalStore
import dev.hydrogen.tieba.data.ReadingBackup
import dev.hydrogen.tieba.data.ReadingBackupCodec
import dev.hydrogen.tieba.data.ReadingBackupFormatException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ReadingBackupController(
    private val scope: CoroutineScope,
    private val resolver: ContentResolver,
    private val store: LocalStore,
    private val onRestore: () -> Unit,
) {
    var busy by mutableStateOf<String?>(null)
        private set
    var preview by mutableStateOf<ReadingBackup?>(null)
        private set
    var result by mutableStateOf<Pair<String, Boolean>?>(null)
        private set

    fun export(uri: Uri, includeHistory: Boolean) = run("正在导出备份", "无法保存备份，请重新选择保存位置") {
        val data = withContext(Dispatchers.IO) {
            val snapshot = store.readingBackup(includeHistory)
            val bytes = ReadingBackupCodec.encode(snapshot)
            val portable = ReadingBackupCodec.read(bytes.inputStream())
            resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw IOException()
            portable
        }
        val history = data.history?.let { "，${it.size} 条浏览历史" }.orEmpty()
        result = "已导出 ${data.bookmarks.size} 条本地收藏$history" to false
    }

    fun inspect(uri: Uri) = run("正在检查备份", "无法读取文件，请重新选择备份") {
        preview = null
        preview = withContext(Dispatchers.IO) {
            resolver.openInputStream(uri)?.use(ReadingBackupCodec::read) ?: throw IOException()
        }
    }

    fun restore() {
        val file = preview ?: return
        run("正在合并记录", "无法保存导入记录，请稍后重试") {
            val merged = withContext(Dispatchers.IO) { store.restoreReadingBackup(file) }
            onRestore()
            preview = null
            val duplicates = if (merged.duplicates > 0) "，跳过 ${merged.duplicates} 条重复记录" else ""
            val overflow = if (merged.overflow > 0) "，容量不足，跳过 ${merged.overflow} 条" else ""
            result = "已添加 ${merged.addedBookmarks} 条收藏、${merged.addedHistory} 条历史$duplicates$overflow" to false
        }
    }

    fun dismissPreview() {
        if (busy == null) {
            preview = null
            result = null
        }
    }

    fun clearResult() { if (busy == null) result = null }

    private fun run(label: String, fallback: String, operation: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        result = null
        scope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                result = ((error as? ReadingBackupFormatException)?.message ?: fallback) to true
            } finally {
                busy = null
            }
        }
    }
}
