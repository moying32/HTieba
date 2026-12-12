package dev.hydrogen.tieba.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.hydrogen.tieba.data.*
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

internal sealed interface RestorePlan {
    data class Appearance(val data: AppearanceBackup) : RestorePlan
    data class Personal(val data: PrivateBackup, val conversations: List<Conversation>) : RestorePlan
}

internal class BackupController(
    private val scope: CoroutineScope,
    private val resolver: ContentResolver,
    private val store: LocalStore,
    private val themes: ThemePackStore,
    private val owner: () -> String?,
    private val canRestore: () -> Boolean,
    private val onAppearance: (List<ThemePack>) -> Unit,
    private val onDrafts: () -> Unit,
    private val onChats: (String, List<Conversation>) -> Unit,
) {
    var busy by mutableStateOf<String?>(null)
        private set
    var preview by mutableStateOf<RestorePlan?>(null)
        private set
    var feedback by mutableStateOf<Pair<String, Boolean>?>(null)
        private set
    private val privateRevision = MutableStateFlow(0L)
    val accountRevision = privateRevision.asStateFlow()
    private var prepared: ByteArray? = null
    private var privateImportPending = false
    var ready by mutableStateOf(false)
        private set

    fun dismiss() {
        if (busy != null) return
        preview = null
        feedback = null
    }

    fun accountChanged() {
        privateRevision.value += 1
        if (preview is RestorePlan.Personal) preview = null
        privateImportPending = false
        cancelFile()
        feedback = null
    }

    fun fileLaunched() { ready = false }

    fun beginPrivateImport(revision: Long): Boolean {
        if (revision != privateRevision.value || owner() == null || privateImportPending) return false
        privateImportPending = true
        return true
    }

    fun finishPrivateImport(uri: Uri?): Uri? {
        if (!privateImportPending) return null
        privateImportPending = false
        return uri?.takeIf { owner() != null }
    }

    fun cancelFile() {
        prepared = null
        ready = false
    }

    fun fileError() {
        privateImportPending = false
        cancelFile()
        feedback = "无法打开系统文件选择器" to true
    }

    private fun perform(
        label: String,
        failure: String,
        revision: Long? = null,
        password: CharArray? = null,
        action: suspend () -> Unit,
    ) {
        if (busy != null) {
            password?.fill('\u0000')
            return
        }
        busy = label
        feedback = null
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (revision == null || revision == privateRevision.value) feedback = failure to true
            } finally {
                password?.fill('\u0000')
                busy = null
            }
        }
    }

    private fun write(uri: Uri, bytes: ByteArray) {
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw IOException()
    }

    fun exportAppearance(uri: Uri) = perform("正在导出设置", "无法写入设置，请重新选择位置") {
        val count = withContext(Dispatchers.IO) {
            val data = store.appearanceBackup(themes.all())
            write(uri, AppearanceCodec.encode(data))
            data.themes.size
        }
        feedback = "已导出设置和 $count 个自制主题" to false
    }

    fun inspectAppearance(uri: Uri) = perform("正在检查设置", "文件无效或版本不受支持，请选择设置与主题备份") {
        val data = withContext(Dispatchers.IO) { resolver.openInputStream(uri)?.use(AppearanceCodec::read) ?: throw IOException() }
        preview = RestorePlan.Appearance(data)
    }

    fun prepare(password: CharArray, includeChats: Boolean, revision: Long) {
        perform("正在加密", "无法加密，请检查数据量和本机存储", revision, password) {
            if (revision != privateRevision.value) return@perform
            val id = requireNotNull(owner())
            val bytes = withContext(Dispatchers.Default) {
                val drafts = store.portableDrafts(id)
                val chats = if (includeChats) {
                    ConversationBackup.export(ConversationBackup.storedChats(JSONObject(store.chatState(id))))
                } else null
                if (drafts.isEmpty() && (chats == null || chats.length() == 0)) return@withContext null
                ConversationBackup.read(chats)
                PrivateBackupCodec.encode(PrivateBackup(id, drafts, chats), password)
            }
            if (revision != privateRevision.value) return@perform
            if (bytes == null) feedback = "当前账号没有可备份的文字草稿或所选聊天内容" to false
            else {
                prepared = bytes
                ready = true
            }
        }
    }

    fun writePrivate(uri: Uri?) {
        val bytes = prepared?.takeUnless { ready } ?: return
        cancelFile()
        if (uri == null || owner() == null) return
        val revision = privateRevision.value
        perform("正在保存加密文件", "无法保存，请核对当前账号并重新导出", revision) {
            withContext(Dispatchers.IO) {
                if (revision == privateRevision.value) write(uri, bytes)
            }
            if (revision == privateRevision.value) feedback = "已保存加密备份，请妥善保管口令" to false
        }
    }

    fun unlock(uri: Uri, password: CharArray, revision: Long) {
        perform("正在解密并检查", "无法解密，请检查口令、文件和当前账号", revision, password) {
            if (revision != privateRevision.value) return@perform
            val id = requireNotNull(owner())
            val plan = withContext(Dispatchers.IO) {
                val data = resolver.openInputStream(uri)?.use { PrivateBackupCodec.read(it, password, id) } ?: throw IOException()
                RestorePlan.Personal(data, ConversationBackup.read(data.conversations))
            }
            if (revision == privateRevision.value) preview = plan
        }
    }

    fun restore(includeChats: Boolean) {
        val plan = preview ?: return
        val revision = privateRevision.value.takeIf { plan is RestorePlan.Personal }
        perform("正在恢复", "恢复失败，请核对账号、主题和可用空间后重试", revision) {
            check(canRestore())
            when (plan) {
                is RestorePlan.Appearance -> {
                    val packs = withContext(Dispatchers.IO) { store.restoreAppearance(plan.data, themes) }
                    onAppearance(packs)
                    feedback = "已应用设置与主题" to false
                }
                is RestorePlan.Personal -> {
                    val id = requireNotNull(owner())
                    check(id == plan.data.owner)
                    val (count, additions) = withContext(Dispatchers.IO) {
                        val raw = store.chatState(id)
                        val (updated, extra) = if (includeChats) ConversationBackup.appendMissing(raw, plan.conversations)
                            else null to emptyList()
                        check(revision == privateRevision.value)
                        store.restorePrivate(plan.data, id, raw, updated) to extra
                    }
                    if (revision != privateRevision.value) return@perform
                    if (count > 0) onDrafts()
                    if (additions.isNotEmpty()) onChats(id, additions)
                    val skipped = plan.data.drafts.size - count + if (includeChats) plan.conversations.size - additions.size else 0
                    feedback = "新增 $count 条草稿、${additions.size} 个会话，跳过 $skipped 项" to false
                }
            }
            preview = null
        }
    }
}
