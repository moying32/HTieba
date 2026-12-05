package dev.hydrogen.tieba.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import dev.hydrogen.tieba.data.missingPublishInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.DraftImage
import dev.hydrogen.tieba.data.UploadStage

@Composable
fun PublishingScreen(model: TiebaViewModel) {
    val draft = model.publishing ?: return
    key(draft.owner) { PublishingEditor(model, draft) }
}

@Composable
private fun PublishingEditor(model: TiebaViewModel, draft: dev.hydrogen.tieba.data.PublishingDraft) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val account = model.account
    val editable = !draft.sending && !draft.uncertain
    var confirm by rememberSaveable { mutableStateOf(false) }
    var selectedUri by rememberSaveable { mutableStateOf<String?>(null) }
    val previewIndex = draft.images.indexOfFirst { it.uri == selectedUri }
    val missing = draft.missingPublishInput()
    val canConfirm = editable && model.pending == null && missing == null
    var pickerOwner by rememberSaveable { mutableStateOf<String?>(null) }
    var clearConfirmed by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }
    var photoNotice by remember { mutableStateOf<String?>(null) }
    // Keep this state across the preview dialog, not across separate confirmation sessions.
    val confirmScroll = if (confirm) rememberScrollState() else null
    val bodyFocus = remember { FocusRequester() }
    fun addPhotos(uris: List<android.net.Uri>) {
        val ownerAtLaunch = pickerOwner
        pickerOwner = null
        if (uris.isEmpty() || ownerAtLaunch != draft.owner) return
        val current = model.publishing?.takeIf { it.owner == draft.owner && !it.sending && !it.uncertain }
        if (current == null) return
        photoError = null
        photoNotice = null
        val newUris = uris.distinct().filterNot { uri -> current.images.any { it.uri == uri.toString() } }
        val slots = 9 - current.images.size
        if (newUris.size > slots) photoError = "最多添加 9 张图片，超出的图片未加入草稿"
        val images = newUris.take(slots).mapNotNull { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                DraftImage(uri.toString())
            }.getOrElse { photoError = "无法保留这张图片的读取权限，请从系统相册重新选择"; null }
        }
        if (images.isNotEmpty()) model.editPublishing(images = current.images + images)
        else if (newUris.isEmpty()) photoNotice = "所选图片已在草稿中"
    }
    val singlePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        addPhotos(listOfNotNull(uri))
    }
    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9), ::addPhotos)
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding()
        .padding(horizontal = 14.dp).padding(top = 4.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LayeredInputCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PersonAvatar(account.identity.copy(name = account.name.ifBlank { "未登录" }, avatar = account.avatar), Modifier.size(42.dp))
                Column(Modifier.weight(1f)) {
                    Text(account.name.ifBlank { "未登录" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("发布到百度贴吧", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
            PublishingForumPicker(model)
        }
        LayeredInputCard {
            AppTextField(draft.title, { model.editPublishing(title = it) }, enabled = editable,
                modifier = Modifier.fillMaxWidth(), label = { Text("帖子标题") },
                placeholder = { Text("为讨论写一个标题") },
                supportingText = { Text("${draft.title.length} / 90") },
                maxLines = 2, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { bodyFocus.requestFocus() }))
            AppTextField(draft.text, { model.editPublishing(text = it) }, enabled = editable, minLines = 4, maxLines = 8,
                modifier = Modifier.fillMaxWidth().focusRequester(bodyFocus), label = { Text("帖子正文") },
                placeholder = { Text("分享你的想法…") },
                supportingText = { Text("${draft.text.length} / 10000 · 草稿自动保存在本机") })
        }
        LayeredInputCard {
            Text("图片附件", style = MaterialTheme.typography.titleSmall)
            var formatDetails by remember { mutableStateOf(false) }
            Text("最多 9 张，支持透明图片和 GIF。", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            BubbleOutlinedButton(onClick = {
                pickerOwner = draft.owner
                val remaining = 9 - draft.images.size
                if (remaining == 1) singlePicker.launch(photoPickerRequest())
                else if (remaining > 1) multiPicker.launch(photoPickerRequest(remaining))
            }, enabled = editable && draft.images.size < 9) {
                ThemeIcon(Icons.Outlined.AddPhotoAlternate, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("添加图片（${draft.images.size}/9）")
            }
            BubbleTextButton(onClick = { formatDetails = true }) { Text("图片格式和大小限制") }
            draft.images.forEachIndexed { index, image -> key(image.uri) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DraftAttachmentRow(image, index, draft.images.lastIndex, editable,
                    onMove = { model.movePublishingImage(index, it) },
                    onRemove = { model.editPublishing(images = draft.images - image) })
            } }
            Text("确认发布后按顺序上传。恢复草稿时需要原图片。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (formatDetails) AlertDialog(onDismissRequest = { formatDetails = false }, title = { Text("图片格式和大小限制") },
                text = { Text("静态图最长边缩至 2048 像素，有透明通道用 PNG，其他用 JPEG。合规 GIF 保留动画，宽高不超过 2048 像素。不支持 WebP 动图。每张上传文件不超过 8 MiB。") },
                confirmButton = { BubbleTextButton(onClick = { formatDetails = false }) { Text("知道了") } })
            (photoError ?: photoNotice)?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                color = if (photoError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
        if (draft.error != null || draft.uncertain || draft.sending) LayeredInputCard {
            draft.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (draft.uncertain && !draft.sending) {
                Text("上次发布结果未确认，请先核对我的帖子，避免重复发布。", color = MaterialTheme.colorScheme.error)
                BubbleTextButton(onClick = { model.openPanel(PanelKind.Threads) }) { Text("核对我的帖子") }
                BubbleTextButton(onClick = { model.acknowledgePublishResult() }, enabled = model.pending == null) { Text("已确认未发布，允许重试") }
                BubbleTextButton(onClick = { clearConfirmed = true }, enabled = model.pending == null) { Text("已找到帖子，清除此草稿") }
            }
            if (draft.sending) {
                LoadingRow(draft.progress)
                BubbleTextButton(onClick = model::cancelSubmission) { Text("停止上传 / 等待") }
                Text("停止会保留草稿和已完成图片；已发出的提交请求不能撤回，需要先核对结果。", style = MaterialTheme.typography.bodySmall)
            }
        }
        Button(onClick = { keyboard?.hide(); confirm = true }, enabled = canConfirm,
            modifier = Modifier.fillMaxWidth().heightIn(min = LocalTouchTarget.current)) { Text("预览并发布") }
        Text(if (editable && missing != null) missing else "只有确认发布后才会上传图片并提交。", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
    }
    if (clearConfirmed) AlertDialog(onDismissRequest = { clearConfirmed = false }, title = { Text("清除已发布的草稿？") },
        text = { Text("仅在已找到对应帖子并核对内容后清除。此操作不会再次提交或删除云端帖子。") },
        confirmButton = { BubbleTextButton(onClick = { clearConfirmed = false; model.acknowledgePublishResult(true) }) { Text("已核对，清除草稿") } },
        dismissButton = { BubbleTextButton(onClick = { clearConfirmed = false }) { Text("继续保留") } })
    if (confirmScroll != null && previewIndex < 0) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("确认发布？") },
        text = { Column(Modifier.verticalScroll(confirmScroll), verticalArrangement = Arrangement.spacedBy(Design.space12)) {
            Text("发布到 ${draft.forum.removeSuffix("吧")}吧", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(draft.title, style = MaterialTheme.typography.titleMedium)
            if (draft.text.isNotBlank()) Text(draft.text)
            if (draft.images.isNotEmpty()) {
                Text("${draft.images.size} 张图片 · 按下列顺序上传", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    draft.images.forEachIndexed { index, image ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            PostImage(image.uri, Modifier.size(maxOf(64.dp, LocalTouchTarget.current)).clip(Design.media).clickable(role = Role.Button,
                                onClickLabel = "查看第 ${index + 1} 张大图") { selectedUri = image.uri }, previewAvailable = false, accessibilityLabel = "附件 ${index + 1}，共 ${draft.images.size} 张")
                            Text("第 ${index + 1} 张", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        } },
        confirmButton = { BubbleTextButton(enabled = canConfirm, onClick = { confirm = false; model.publishThread() }) { Text("确认发布") } },
        dismissButton = { BubbleTextButton(onClick = { confirm = false }) { Text("继续编辑") } })
    if (confirm && previewIndex >= 0) {
        val uri = draft.images[previewIndex].uri
        AlertDialog(onDismissRequest = { selectedUri = null }, title = { Text("第 ${previewIndex + 1} 张，共 ${draft.images.size} 张") },
            text = { DraftPreview(uri, onEdit = { selectedUri = null; confirm = false }) },
            confirmButton = { BubbleTextButton(onClick = { selectedUri = null }) { Text("返回发布确认") } })
    }
}

private enum class PreviewLoad { Loading, Ready, Failed }

@Composable
private fun DraftPreview(uri: String, onEdit: () -> Unit) {
    var attempt by remember(uri) { mutableIntStateOf(0) }
    key(uri, attempt) {
        var state by remember { mutableStateOf(PreviewLoad.Loading) }
        if (state == PreviewLoad.Failed) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Design.space8)) {
                Text("无法读取这张图片", style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Text("草稿已保留。如果原图已移动或读取权限失效，请返回编辑，移除这张图片后重新添加。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Design.space8)) {
                    BubbleTextButton(onClick = { attempt++ }) { Text("重新读取") }
                    BubbleTextButton(onClick = onEdit) { Text("返回编辑") }
                }
            }
        } else Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            coil3.compose.AsyncImage(model = uri, contentDescription = if (state == PreviewLoad.Ready) "附件大图" else null,
                imageLoader = LocalAppImageLoader.current, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                onSuccess = { state = PreviewLoad.Ready }, onError = { state = PreviewLoad.Failed })
            if (state == PreviewLoad.Loading) LoadingRow("正在读取原图")
        }
    }
}

@Composable
private fun DraftAttachmentRow(image: DraftImage, index: Int, lastIndex: Int, editable: Boolean,
    onMove: (Int) -> Unit, onRemove: () -> Unit) {
    val label = "第 ${index + 1} 张"
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PostImage(image.uri, Modifier.size(52.dp), previewAvailable = false)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                val status = when (image.stage) {
                    UploadStage.Queued -> "尚未上传"
                    UploadStage.Preparing -> "正在处理"
                    UploadStage.Uploading -> if (image.percent >= 100) "等待百度确认" else "上传 ${image.percent}%"
                    UploadStage.Uploaded -> "已上传"
                    UploadStage.Failed -> image.error ?: "上传失败，可重试发布或移除后重新添加。"
                }
                Text(status, style = MaterialTheme.typography.bodySmall,
                    color = if (image.stage == UploadStage.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = if (image.stage == UploadStage.Failed) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
            }
        }
        if (editable) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            @Composable fun action(text: String, enabled: Boolean = true, perform: () -> Unit) {
                BubbleTextButton(onClick = perform, enabled = enabled, modifier = Modifier.heightIn(min = LocalTouchTarget.current)
                    .semantics { contentDescription = "$label：$text" }) { Text(text) }
            }
            action("上移", index > 0) { onMove(-1) }
            action("下移", index < lastIndex) { onMove(1) }
            action("移除", perform = onRemove)
        }
    }
}
