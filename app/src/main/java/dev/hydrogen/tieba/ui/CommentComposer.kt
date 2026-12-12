package dev.hydrogen.tieba.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.DraftAttachments
import dev.hydrogen.tieba.data.DraftImage
import dev.hydrogen.tieba.data.UploadStage

private val quickCommentEmoji = listOf("😀" to "笑脸", "😂" to "笑哭", "👍" to "点赞", "❤️" to "爱心", "🎉" to "庆祝", "🤔" to "思考")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentComposer(model: TiebaViewModel) {
    val state = model.composer ?: return
    val focus = remember { FocusRequester() }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var clearConfirmed by remember { mutableStateOf(false) }
    var showOfficialFallback by remember(state.thread.id) { mutableStateOf(false) }
    val editable = !state.sending && !state.uncertain
    var editor by rememberSaveable(state.draftKey, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(state.text, TextRange(state.text.length)))
    }
    var showEmoji by remember(state.draftKey) { mutableStateOf(false) }
    val editorValue = if (state.text == editor.text) editor else TextFieldValue(state.text, TextRange(state.text.length))
    fun editText(next: TextFieldValue) {
        if (!editable || next.text.length > 10000) return
        editor = next
        if (next.text != state.text) model.editComment(next.text)
    }
    val limit = DraftAttachments.ReplyLimit
    var photoError by remember(state.draftKey) { mutableStateOf<String?>(null) }
    var pickerDraftKey by rememberSaveable { mutableStateOf<String?>(null) }
    fun addPhotos(uris: List<Uri>) {
        val requestedKey = pickerDraftKey
        pickerDraftKey = null
        val current = model.composer?.takeIf { it.draftKey == requestedKey && !it.sending && !it.uncertain } ?: return
        if (uris.isEmpty()) return
        val selected = uris.distinct().filterNot { uri -> current.images.any { it.uri == uri.toString() } }
        val slots = limit - current.images.size
        photoError = if (selected.size > slots) "最多添加 $limit 张图片" else null
        val attachments = selected.take(slots).mapNotNull { uri ->
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                DraftImage(uri.toString())
            } catch (_: SecurityException) {
                photoError = "无法保留图片读取权限，请重新选择"
                null
            }
        }
        if (attachments.isNotEmpty()) model.editCommentImages(current.draftKey, current.images + attachments)
    }
    val singlePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        addPhotos(listOfNotNull(uri))
    }
    val multiplePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(limit), ::addPhotos)
    val officialUri = state.thread.id.takeIf { it.all { char -> char in '0'..'9' } && it.toLongOrNull()?.let { id -> id > 0 } == true }
        ?.let { Uri.parse("com.baidu.tieba://unidispatch/pb").buildUpon().appendQueryParameter("tid", it).build() }
    ModalBottomSheet(onDismissRequest = model::closeComposer, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { model.composer?.sending != true || it != SheetValue.Hidden }),
        modifier = Modifier.imePadding(), containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text((state.target ?: state.parent)?.let { "回复 ${it.author.name}" } ?: "参与讨论", style = MaterialTheme.typography.titleLarge)
            Text(when {
                state.target != null -> "回复第 ${state.parent?.floor} 楼中的 ${state.target.author.name}，保留子回复指向"
                state.parent != null -> "回复第 ${state.parent.floor} 楼"
                else -> "回复主帖"
            }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text((state.target ?: state.parent)?.content?.joinToString("") { it.text } ?: state.thread.title,
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (officialUri != null) {
                BubbleTextButton(onClick = {
                    keyboard?.hide()
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, officialUri).setPackage("com.baidu.tieba"))
                    } catch (_: ActivityNotFoundException) {
                        showOfficialFallback = true
                    } catch (_: SecurityException) {
                        showOfficialFallback = true
                    }
                }, enabled = !state.sending, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) {
                    Text("去百度贴吧评论")
                }
            }
            AppTextField(editorValue, ::editText, enabled = editable,
                label = { Text("评论内容") }, placeholder = { Text("说说你的想法…") },
                modifier = Modifier.fillMaxWidth().focusRequester(focus), minLines = 4, maxLines = 7,
                supportingText = { Text("${state.text.length} / 10000 · 草稿自动保存") })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BubbleOutlinedButton(onClick = {
                    val slots = limit - state.images.size
                    if (slots > 0) {
                        pickerDraftKey = state.draftKey
                        keyboard?.hide()
                        showEmoji = false
                        if (slots == 1) singlePicker.launch(photoPickerRequest())
                        else multiplePicker.launch(photoPickerRequest(slots))
                    }
                }, enabled = editable && state.images.size < limit, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) {
                    ThemeIcon(Icons.Outlined.AddPhotoAlternate, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("添加图片（${state.images.size}/$limit）")
                }
                BubbleTextButton(onClick = { showEmoji = !showEmoji }, enabled = editable,
                    modifier = Modifier.heightIn(min = LocalTouchTarget.current)) {
                    ThemeIcon(Icons.Outlined.EmojiEmotions, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (showEmoji) "收起表情" else "表情")
                }
            }
            if (showEmoji && editable) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    quickCommentEmoji.forEach { (emoji, label) ->
                        val selection = editorValue.selection
                        BubbleTextButton(onClick = {
                            val next = editorValue.text.replaceRange(selection.min, selection.max, emoji)
                            editText(TextFieldValue(next, TextRange(selection.min + emoji.length)))
                        }, enabled = state.text.length - (selection.max - selection.min) + emoji.length <= 10000,
                            modifier = Modifier.sizeIn(minWidth = LocalTouchTarget.current, minHeight = LocalTouchTarget.current)
                                .semantics { contentDescription = label }) {
                            Text(emoji, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
                CommentStickerPalette(model.stickers, state.images, limit) { sticker ->
                    photoError = null
                    model.attachSticker(state.draftKey, sticker)
                }
            }
            state.images.forEachIndexed { index, image ->
                val status = when (image.stage) {
                    UploadStage.Queued -> "等待上传"
                    UploadStage.Preparing -> "处理图片"
                    UploadStage.Uploading -> if (image.percent >= 100) "等待百度确认" else "上传 ${image.percent}%"
                    UploadStage.Uploaded -> "已上传，可复用"
                    UploadStage.Failed -> "上传失败"
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PostImage(image.uri, Modifier.size(46.dp), previewAvailable = false)
                    Text("图片 ${index + 1} · $status", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                        color = if (image.stage == UploadStage.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (editable) IconButton(onClick = {
                        photoError = null
                        model.editCommentImages(state.draftKey, state.images.filterNot { it.uri == image.uri })
                    }, modifier = Modifier.sizeIn(minWidth = LocalTouchTarget.current, minHeight = LocalTouchTarget.current)) {
                        ThemeIcon(Icons.Outlined.Close, "移除图片 ${index + 1}")
                    }
                }
            }
            photoError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (state.uncertain) {
                BubbleTextButton(onClick = { model.officialThread(state.thread.id) }) { Text("查看原帖确认结果") }
                BubbleTextButton(onClick = { model.acknowledgeCommentResult() }, enabled = model.pending == null) { Text("已确认没有发送，允许重试") }
                BubbleTextButton(onClick = { clearConfirmed = true }, enabled = model.pending == null) { Text("已找到回复，清除此草稿") }
            }
            if (state.sending) {
                BubbleTextButton(onClick = model::cancelSubmission) { Text("停止等待，保留草稿") }
                Text(state.progress, style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BubbleTextButton(onClick = model::closeComposer, enabled = !state.sending, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) {
                    Text("保存并关闭")
                }
                if (!model.account.loggedIn) Button(onClick = model::login, enabled = !model.account.loading, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) { Text("登录后发送") }
                else Button(onClick = model::sendComment,
                    enabled = state.hasContent && editable && model.pending == null && !model.account.loading,
                    modifier = Modifier.heightIn(min = LocalTouchTarget.current)) {
                    if (state.sending) AppCircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(if (state.sending) " 正在发送" else "发送评论")
                }
            }
        }
    }
    if (showOfficialFallback) AlertDialog(onDismissRequest = { showOfficialFallback = false },
        title = { Text("无法打开百度贴吧客户端") },
        text = { Text("请确认已安装百度贴吧。也可以打开同一篇帖子的网页。") },
        confirmButton = { BubbleTextButton(onClick = { showOfficialFallback = false; model.officialThread(state.thread.id) }) { Text("打开网页原帖") } },
        dismissButton = { BubbleTextButton(onClick = { showOfficialFallback = false }) { Text("取消") } })
    if (clearConfirmed) AlertDialog(onDismissRequest = { clearConfirmed = false }, title = { Text("清除已发送的草稿？") },
        text = { Text("确认已在原帖找到对应回复。此操作仅清除本机草稿，不会重发或删除云端回复。") },
        confirmButton = { BubbleTextButton(onClick = { clearConfirmed = false; model.acknowledgeCommentResult(true) }) { Text("已核对，清除草稿") } },
        dismissButton = { BubbleTextButton(onClick = { clearConfirmed = false }) { Text("继续保留") } })
    LaunchedEffect(Unit) { if (!state.uncertain) focus.requestFocus() }
}
