package dev.hydrogen.tieba.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import androidx.core.content.ContextCompat
import dev.hydrogen.tieba.data.DownloadStorage
import dev.hydrogen.tieba.data.ImageDownload
import dev.hydrogen.tieba.data.ImageGallery
import dev.hydrogen.tieba.data.ImageSource
import dev.hydrogen.tieba.data.downloadAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class FloorImageDownloads(
    private val context: Context,
    private val scope: CoroutineScope,
    private val resolve: suspend (ImageGallery) -> ImageGallery,
) {
    var visible by mutableStateOf(false)
        private set
    var running by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var gallery by mutableStateOf<ImageGallery?>(null)
    private var saved by mutableStateOf(setOf<Int>())
    private var failed by mutableStateOf(setOf<Int>())
    val total get() = gallery?.sources?.size ?: 0
    val savedCount get() = saved.size
    val failedCount get() = failed.size
    val hasBegun get() = running || saved.isNotEmpty() || failed.isNotEmpty()

    fun show(sources: List<ImageSource>, tid: String) {
        if (!running) {
            val requested = ImageGallery(sources.distinct(), threadId = tid)
            if (requested != gallery) {
                gallery = requested
                saved = emptySet()
                failed = emptySet()
            }
        }
        error = null
        visible = true
    }

    fun dismiss() { if (!running) visible = false }

    fun permissionDenied() { error = "请在系统应用权限中允许访问存储，再重试。" }

    fun save() {
        val requested = gallery ?: return
        if (running || savedCount == total) return
        error = null
        running = true
        failed = emptySet()
        scope.launch {
            try {
                val needsLookup = requested.threadId.isNotBlank() && requested.sources.any {
                    it.downloadAddress(allowOnlyKnownAddress = false) == null
                }
                val resolved = try { if (needsLookup) resolve(requested) else requested }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { requested }
                for ((index, source) in resolved.sources.withIndex()) {
                    if (index in saved) continue
                    val address = source.downloadAddress(allowOnlyKnownAddress = true)
                    if (address == null) { failed += index; continue }
                    try {
                        val file = ImageDownload.fetch(source.copy(original = address), context.cacheDir)
                        try { DownloadStorage.save(context, file) } finally { file.file.delete() }
                        saved += index
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { failed += index }
                }
            } finally { running = false }
        }
    }
}

@Composable
internal fun FloorImageDownloadDialog(downloads: FloorImageDownloads) {
    if (!downloads.visible) return
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) downloads.save() else downloads.permissionDenied()
    }
    AlertDialog(
        onDismissRequest = downloads::dismiss,
        title = { Text("保存本楼图片") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Design.space8)) {
                Text(if (downloads.hasBegun) "已保存 ${downloads.savedCount} / ${downloads.total} 张，失败 ${downloads.failedCount} 张"
                    else "将 ${downloads.total} 张图片保存到 Download/HTieBa。")
                if (downloads.running) Text("正在保存图片…")
                downloads.error?.let { Text(it) }
            }
        },
        confirmButton = {
            if (downloads.savedCount < downloads.total) BubbleTextButton(enabled = !downloads.running, onClick = {
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && ContextCompat.checkSelfPermission(context,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else downloads.save()
            }) { Text(if (downloads.failedCount > 0) "重试失败项" else "保存全部") }
        },
        dismissButton = {
            BubbleTextButton(onClick = downloads::dismiss, enabled = !downloads.running) {
                Text(if (downloads.hasBegun) "关闭" else "取消")
            }
        },
    )
}
