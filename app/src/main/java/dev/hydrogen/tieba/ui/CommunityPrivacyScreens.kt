package dev.hydrogen.tieba.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import dev.hydrogen.tieba.data.BlacklistPermissions
import dev.hydrogen.tieba.data.CloudBlacklistEntry
import dev.hydrogen.tieba.data.validCommunityUid
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design

@Composable
internal fun CloudBlacklistSettings(model: TiebaViewModel, onBack: () -> Unit) {
    val controller = model.privacy
    val owner = model.account.uid.takeIf { model.account.loggedIn }
    val state = controller.visibleState
    val loaded = state.snapshot
    val editable = state.canEdit && state.pending == null && !state.busy
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var uid by rememberSaveable(owner) { mutableStateOf("") }
    var selectedUid by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var acknowledge by rememberSaveable(owner) { mutableStateOf(false) }
    LaunchedEffect(owner) { controller.bind() }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = Design.readingWidth).fillMaxSize()) {
            ScreenHeading("百度云黑名单", onBack)
            if (owner == null) {
                EmptyState("登录后管理云黑名单", "使用百度账号读取关注、互动和私信限制。",
                    action = "登录", onAction = model::login)
            } else {
                LazyColumn(Modifier.weight(1f).imePadding(), contentPadding = PaddingValues(Design.pageInset),
                    verticalArrangement = Arrangement.spacedBy(Design.space8)) {
                    item("status") {
                        Text("更改会同步到当前百度账号。本机隐藏和屏蔽规则在「本机内容过滤」中管理。",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (state.busy) LoadingRow("正在联系百度")
                        state.message?.let { message ->
                            Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
                        }
                        state.pending?.let { pending ->
                            Text("UID ${pending.uid} 的更新结果待核对。刷新名单后查看百度端状态。",
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (loaded?.complete == false) {
                            Text("百度返回的部分条目缺少权限信息。刷新取得完整名单后才能编辑。",
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Design.space8)) {
                            BubbleOutlinedButton(controller::refresh, enabled = !state.busy) { Text("刷新名单") }
                            if (state.pending != null && state.pendingChecked) {
                                BubbleTextButton({ acknowledge = true }, enabled = !state.busy) { Text("以当前名单为准") }
                            }
                        }
                    }
                    if (loaded?.complete == true && state.pending == null) item("lookup") {
                        AppTextField(uid, { value -> uid = value.filter { it in '0'..'9' }.take(19) },
                            Modifier.fillMaxWidth(), enabled = editable, singleLine = true,
                            label = { Text("吧友 UID") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        BubbleOutlinedButton(onClick = {
                            keyboard?.hide()
                            focus.clearFocus()
                            controller.lookup(uid)
                        }, enabled = editable && validCommunityUid(uid) && uid != owner) { Text("查找吧友") }
                    }
                    if (loaded != null && loaded.entries.isEmpty() && loaded.complete) item("empty") {
                        Text("当前云黑名单为空。", style = MaterialTheme.typography.bodyMedium)
                    }
                    items(loaded?.entries.orEmpty(), key = { it.uid }) { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(Design.space4)) {
                            HorizontalDivider()
                            Text(entry.name, style = MaterialTheme.typography.titleSmall)
                            Text("UID ${entry.uid} · ${entry.permissions.label().ifBlank { "无限制" }}",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            BubbleTextButton({ selectedUid = entry.uid }, enabled = editable && entry.uid != owner) {
                                Text("编辑限制")
                            }
                        }
                    }
                    item("system-inset") { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
    }
    val target = (state.target ?: loaded?.entries?.firstOrNull { it.uid == selectedUid }).takeIf { editable }
    target?.let { entry ->
        fun dismiss() { selectedUid = null; controller.clearTarget() }
        key(owner, entry.uid, entry.permissions) {
            BlacklistPermissionsDialog(entry, ::dismiss) { desired ->
                dismiss()
                controller.edit(entry, desired)
            }
        }
    }
    if (acknowledge && state.pending != null && state.pendingChecked) AlertDialog(
        onDismissRequest = { acknowledge = false }, title = { Text("以当前云名单为准？") },
        text = { Text("关闭本机的待核对提示。此操作不会更改百度云黑名单。") },
        confirmButton = { BubbleTextButton({ acknowledge = false; controller.acknowledgeUnverified() }) { Text("确认") } },
        dismissButton = { BubbleTextButton({ acknowledge = false }) { Text("取消") } },
    )
}

@Composable
private fun BlacklistPermissionsDialog(entry: CloudBlacklistEntry, onDismiss: () -> Unit,
    onSubmit: (BlacklistPermissions) -> Unit) {
    var follow by rememberSaveable { mutableStateOf(entry.permissions.follow) }
    var interact by rememberSaveable { mutableStateOf(entry.permissions.interact) }
    var chat by rememberSaveable { mutableStateOf(entry.permissions.chat) }
    val desired = BlacklistPermissions(follow, interact, chat)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("设置账号限制") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${entry.name} · UID ${entry.uid}")
                RestrictionRow("禁止关注", follow) { follow = it }
                RestrictionRow("禁止互动", interact) { interact = it }
                RestrictionRow("禁止私信", chat) { chat = it }
                if (entry.permissions.active && !desired.active) Text("保存后解除此吧友的全部限制。")
            }
        }, confirmButton = {
            BubbleTextButton({ onSubmit(desired) }, enabled = desired != entry.permissions) { Text("保存到百度账号") }
        }, dismissButton = { BubbleTextButton(onDismiss) { Text("取消") } })
}

@Composable
private fun RestrictionRow(label: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = LocalTouchTarget.current)
        .toggleable(value = enabled, role = Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Design.space8)) {
        Checkbox(checked = enabled, onCheckedChange = null)
        Text(label)
    }
}

@Composable
internal fun OfficialReportDialog(id: String, onDismiss: () -> Unit, openWeb: () -> Unit) {
    val context = LocalContext.current
    var unavailable by rememberSaveable(id) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("在百度贴吧举报") },
        text = { Text(if (unavailable) "无法打开百度贴吧客户端。可打开百度原帖查看网页提供的操作。"
            else "将在百度贴吧客户端打开这篇帖子。请从原帖菜单选择举报，并在那里完成提交。") },
        confirmButton = {
            BubbleTextButton(onClick = {
                if (unavailable) { onDismiss(); openWeb() }
                else {
                    val uri = Uri.parse("com.baidu.tieba://unidispatch/pb").buildUpon().appendQueryParameter("tid", id).build()
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.baidu.tieba"))
                        onDismiss()
                    } catch (_: ActivityNotFoundException) { unavailable = true }
                    catch (_: SecurityException) { unavailable = true }
                }
            }) { Text(if (unavailable) "查看百度原帖" else "打开百度贴吧") }
        }, dismissButton = { BubbleTextButton(onDismiss) { Text("取消") } })
}
