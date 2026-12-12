package dev.hydrogen.tieba.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import dev.hydrogen.tieba.data.PublicActivityRecord
import dev.hydrogen.tieba.data.PublicActivityResult
import dev.hydrogen.tieba.data.exportPublicActivity
import dev.hydrogen.tieba.data.summarizePublicActivity
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PublicActivityDialog(model: TiebaViewModel, uid: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable(uid) { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var usePublicIndex by remember(uid) { mutableStateOf(false) }
    var result by remember(uid) { mutableStateOf<PublicActivityResult?>(null) }
    var message by remember { mutableStateOf("") }
    var actionsOpen by remember { mutableStateOf(false) }
    val records = remember(result, query) { result?.records.orEmpty().filter { it.matches(query.trim()) } }
    val summary = remember(records) { summarizePublicActivity(records) }
    var exportRows by remember { mutableStateOf(emptyList<PublicActivityRecord>()) }
    val save: (android.net.Uri?, Boolean) -> Unit = { uri, csv ->
        if (uri != null) {
            val selected = exportRows
            scope.launch {
                message = try {
                    withContext(Dispatchers.IO) {
                        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("无法打开导出文件")
                        stream.bufferedWriter(Charsets.UTF_8).use { it.write(exportPublicActivity(selected, csv)) }
                    }
                    "已导出 ${selected.size} 条公开记录"
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { "导出失败，请检查存储空间后重试" }
            }
        }
    }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { save(it, false) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { save(it, true) }
    LaunchedEffect(uid, refresh, usePublicIndex) { result = null; result = model.publicActivity(uid, usePublicIndex) }
    FormDialog("公开发言分析", onDismiss, actions = {
        Box(Modifier.weight(1f)) {
            FormAction("更多操作", { actionsOpen = true }, Modifier.fillMaxWidth(), enabled = result != null)
            BubbleDropdownMenu(actionsOpen, onDismissRequest = { actionsOpen = false }) {
                BubbleMenuItem(text = { Text("重新读取") }, onClick = { actionsOpen = false; refresh++ })
                BubbleMenuItem(text = { Text("导出 JSON") }, enabled = records.isNotEmpty(), onClick = {
                    actionsOpen = false
                    exportRows = records
                    json.launch("tieba-public-activity.json")
                })
                BubbleMenuItem(text = { Text("导出 CSV") }, enabled = records.isNotEmpty(), onClick = {
                    actionsOpen = false
                    exportRows = records
                    csv.launch("tieba-public-activity.csv")
                })
            }
        }
        FormAction("关闭", onDismiss, Modifier.weight(1f), primary = true)
    }) { body ->
        LazyColumn(body, verticalArrangement = Arrangement.spacedBy(Design.space8)) {
            if (result != null) {
                item(key = "filter") {
                    AppTextField(query, { query = it.take(100) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("筛选正文、标题或吧名") }, singleLine = true)
                }
                item(key = "count") { Text("共 ${records.size} 条 · 时段以北京时间显示") }
            }
            if (message.isNotBlank()) item(key = "export-status") { Text(message) }
            if (result == null) item(key = "loading") { LoadingRow("正在读取公开发言") }
            else if (records.isEmpty()) item(key = "empty") { Text("没有符合条件的公开发言") }
            item(key = "source-switch") {
                FormSwitch("用 eztb 补充公开回帖", "开启后将此公开 UID 发送给第三方索引，可随时关闭",
                    usePublicIndex) { usePublicIndex = it }
            }
            item(key = "coverage") {
                Text("贴吧公开主页每类最多读取 5 页。统计与导出使用当前搜索结果。")
                result?.coverage.orEmpty().forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            if (records.isNotEmpty()) {
                item { ActivityBreakdown("发言时段", summary.hours.entries.map { "${it.key} 时 ${it.value} 条" }) }
                item { ActivityBreakdown("月份", summary.months.entries.map { "${it.key} ${it.value} 条" }) }
                item { ActivityBreakdown("常发言的吧", summary.forums.entries.map { "${it.key} ${it.value} 条" }) }
                item { ActivityBreakdown("高频词与中文双字组合", summary.words.entries.map { "${it.key} ${it.value} 次" }) }
                items(records) { row ->
                    Column {
                        Text(listOf(if (row.topic) "主题帖" else "回帖", row.forum, row.title, row.source).filter(String::isNotBlank).joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall)
                        if (row.body.isNotBlank()) Text(row.body, maxLines = 5)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityBreakdown(title: String, entries: List<String>) {
    if (entries.isNotEmpty()) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(entries.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
    }
}
