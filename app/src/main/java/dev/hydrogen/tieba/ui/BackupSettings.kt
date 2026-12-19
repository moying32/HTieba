package dev.hydrogen.tieba.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design

@Composable
internal fun BackupSettings(model: TiebaViewModel, onBack: () -> Unit, onReading: () -> Unit) {
    val backup = model.backups
    val id = model.account.uid
    val revision by backup.accountRevision.collectAsState()
    var includeChats by remember(revision) { mutableStateOf(false) }
    var passwordPrompt by remember(revision) { mutableStateOf(false) }
    var source by remember(revision) { mutableStateOf<Uri?>(null) }
    val saveAppearance = rememberLauncherForActivityResult(CreateDocument("application/json")) { it?.let(backup::exportAppearance) }
    val openAppearance = rememberLauncherForActivityResult(OpenDocument()) { it?.let(backup::inspectAppearance) }
    val savePrivate = rememberLauncherForActivityResult(CreateDocument("application/octet-stream"), onResult = backup::writePrivate)
    val openPrivate = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        backup.finishPrivateImport(uri)?.let {
            source = it
            passwordPrompt = true
        }
    }
    fun launch(action: () -> Unit) {
        backup.dismiss()
        try { action() } catch (_: android.content.ActivityNotFoundException) { backup.fileError() }
    }
    LaunchedEffect(backup.ready) {
        if (backup.ready) {
            backup.fileLaunched()
            launch { savePrivate.launch("HTieBa-private.h2backup") }
        }
    }
    val enabled = backup.busy == null && !backup.ready
    val personal = enabled && model.account.loggedIn && id.isNotBlank()
    Column(Modifier.fillMaxSize()) {
        ScreenHeading("备份与恢复", onBack = onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = Design.pageInset, vertical = Design.space16), verticalArrangement = Arrangement.spacedBy(Design.space12)) {
            BackupHint("备份保存在你选择的位置，不含登录凭据。只导入可信来源的文件。")
            BubbleOutlinedButton(onClick = onReading, enabled = enabled) { Text("阅读备份") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("设置与主题", style = MaterialTheme.typography.titleMedium)
            BackupHint("包含外观、导航、动态页、内置字体、阅读偏好、动效和 ${model.customThemes.size} 个自制主题。外部字体文件需另行导入。")
            BubbleOutlinedButton(onClick = { launch { saveAppearance.launch("HTieBa-settings.json") } }, enabled = enabled) { Text("导出设置") }
            BubbleOutlinedButton(onClick = { launch { openAppearance.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } }, enabled = enabled) { Text("恢复设置") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("加密备份", style = MaterialTheme.typography.titleMedium)
            BackupHint(if (model.account.loggedIn) "备份当前账号的发帖和回复文字草稿。跳过带附件或发送结果待核对的草稿。恢复时须登录同一账号。" else "登录后可为当前账号备份文字草稿和聊天。")
            PreferenceSwitch("包含聊天文字", "仅保存本机已有的会话文字，不含附件和已撤回内容", includeChats, personal) { includeChats = it }
            BubbleOutlinedButton(onClick = { backup.dismiss(); source = null; passwordPrompt = true }, enabled = personal) { Text("创建加密备份") }
            BubbleOutlinedButton(onClick = {
                if (backup.beginPrivateImport(revision)) launch { openPrivate.launch(arrayOf("*/*")) }
            }, enabled = personal) { Text("恢复加密备份") }
            if (backup.preview == null) BackupStatus(backup)
        }
    }
    if (passwordPrompt) PasswordPrompt(source == null, { passwordPrompt = false }) { password ->
        passwordPrompt = false
        val file = source
        source = null
        if (file == null) backup.prepare(password, includeChats, revision) else backup.unlock(file, password, revision)
    }
    backup.preview?.let { plan ->
        var chats by remember(plan) { mutableStateOf(false) }
        val conflict = if (plan is RestorePlan.Appearance) runCatching { plan.data.additions(model.customThemes) }.exceptionOrNull()?.message else null
        val allowed = when (plan) {
            is RestorePlan.Appearance -> conflict == null
            is RestorePlan.Personal -> model.account.loggedIn && plan.data.owner == id && (plan.data.drafts.isNotEmpty() || chats)
        }
        AlertDialog(onDismissRequest = backup::dismiss, title = { Text("恢复预览") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Design.space8)) {
                when (plan) {
                    is RestorePlan.Appearance -> {
                        Text("${plan.data.styleName} · ${plan.data.themes.size} 个自制主题")
                        Text(if (plan.data.layout == null) "将恢复显示、动效和阅读设置，保留本机导航和动态页设置。"
                            else "将恢复显示、动效、阅读、导航和动态页设置，保留其他本机主题。")
                        if (conflict != null) Text(conflict, color = MaterialTheme.colorScheme.error)
                    }
                    is RestorePlan.Personal -> {
                        Text("${plan.data.drafts.size} 条文字草稿")
                        if (plan.conversations.isNotEmpty()) PreferenceSwitch("恢复 ${plan.conversations.size} 个会话的文字", "只补充本机缺少的会话", chats, enabled) { chats = it }
                        Text("保留已有草稿和会话，不会自动发送。")
                    }
                }
                BackupStatus(backup)
            }
        }, confirmButton = { BubbleTextButton(onClick = { backup.restore(chats) }, enabled = enabled && allowed) { Text("确认恢复") } },
            dismissButton = { BubbleTextButton(onClick = backup::dismiss, enabled = enabled) { Text("取消") } })
    }
}

@Composable
private fun BackupHint(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun BackupStatus(backup: BackupController) {
    backup.busy?.let { LoadingRow(it) }
    backup.feedback?.let { (message, error) ->
        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PasswordPrompt(create: Boolean, dismiss: () -> Unit, confirm: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val valid = password.length in 10..128 && password.isNotBlank() && (!create || repeat == password)
    AlertDialog(onDismissRequest = dismiss, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(if (create) "设置备份口令" else "输入备份口令") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Design.space8)) {
                BackupHint("口令为 10–128 个字符。应用不保存口令，丢失后无法找回。")
                OutlinedTextField(password, { if (it.length <= 128) password = it }, label = { Text("备份口令") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (create) {
                    OutlinedTextField(repeat, { if (it.length <= 128) repeat = it }, label = { Text("再次输入") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    if (repeat.isNotEmpty() && password != repeat) Text("两次输入不一致", color = MaterialTheme.colorScheme.error)
                }
            }
        }, confirmButton = { BubbleTextButton(onClick = { confirm(password.toCharArray()) }, enabled = valid) { Text(if (create) "加密" else "解密") } },
        dismissButton = { BubbleTextButton(onClick = dismiss) { Text("取消") } })
}
