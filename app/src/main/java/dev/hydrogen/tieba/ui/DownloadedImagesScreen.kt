package dev.hydrogen.tieba.ui

import android.app.DownloadManager
import android.content.Intent
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import dev.hydrogen.tieba.data.DownloadItem
import dev.hydrogen.tieba.data.savedImages
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

@Composable
internal fun DownloadedImagesScreen(back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
    var revision by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf(emptyList<DownloadItem>()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(!legacy) }
    var filter by rememberSaveable { mutableStateOf("") }
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val visible = remember(files, filter) { files.filter { it.name.contains(filter.trim(), ignoreCase = true) } }
    LaunchedEffect(revision) {
        if (legacy) return@LaunchedEffect
        busy = true
        status = null
        try { files = withContext(Dispatchers.IO) { savedImages(context) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { status = "无法读取下载目录，请刷新或打开系统下载。" }
        finally { busy = false }
    }
    fun open(item: DownloadItem?) {
        if (busy) return
        busy = true
        status = null
        scope.launch {
            try {
                val intent = if (item == null) Intent(DownloadManager.ACTION_VIEW_DOWNLOADS) else {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openFileDescriptor(item.uri, "r")?.use { } ?: throw java.io.IOException()
                    }
                    Intent(Intent.ACTION_VIEW).setDataAndType(item.uri, item.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: android.content.ActivityNotFoundException) { status = "没有可打开此内容的应用" }
            catch (_: Exception) { status = "文件可能已移走或无法读取，请刷新列表。" }
            finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeading("已下载的图片", onBack = back)
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = Design.pageInset, vertical = Design.space12),
            verticalArrangement = Arrangement.spacedBy(Design.space8)) {
            item {
                Text("Download/HTieBa", style = MaterialTheme.typography.titleMedium)
                Text(if (legacy) "请在系统下载中查看和管理已保存的图片。" else
                    "${files.size} 张 · ${Formatter.formatFileSize(context, files.sumOf { it.size })} · 点按图片文件即可打开",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BubbleTextButton(onClick = { open(null) }, enabled = !busy) { Text("打开系统下载") }
                if (!legacy) BubbleTextButton(onClick = { revision++ }, enabled = !busy) { Text("刷新列表") }
                if (busy) LoadingRow("正在读取文件")
                status?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            if (files.isNotEmpty()) item {
                OutlinedTextField(filter, { filter = it.take(128) }, Modifier.fillMaxWidth(),
                    label = { Text("按文件名或格式筛选") }, singleLine = true)
            }
            if (visible.isEmpty() && !legacy && !busy && status == null) item {
                Text(if (files.isEmpty()) "暂无可显示的图片。保存原图后可在这里查看。" else "没有匹配的文件")
            }
            items(visible, key = { it.uri.toString() }) { file ->
                Column(Modifier.fillMaxWidth().heightIn(min = LocalTouchTarget.current).clickable(enabled = !busy) { open(file) }
                    .padding(vertical = Design.space8)) {
                    Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${date.format(Date(file.seconds * 1000))} · ${Formatter.formatFileSize(context, file.size)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
