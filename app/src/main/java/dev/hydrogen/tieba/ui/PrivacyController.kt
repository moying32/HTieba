package dev.hydrogen.tieba.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.hydrogen.tieba.data.*
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class PrivacyState(
    val owner: String? = null,
    val snapshot: CloudBlacklistSnapshot? = null,
    val busy: Boolean = false,
    val pending: PendingBlacklistChange? = null,
    val pendingChecked: Boolean = false,
    val canEdit: Boolean = false,
    val message: String? = null,
    val target: CloudBlacklistEntry? = null,
)

internal class PrivacyController(
    private val store: LocalStore,
    private val api: TiebaApi,
    private val scope: CoroutineScope,
    private val currentOwner: () -> String?,
) {
    private var state by mutableStateOf(PrivacyState())
    private var job: Job? = null
    private var revision = 0L

    val visibleState: PrivacyState
        get() = state.takeIf { it.owner != null && it.owner == currentOwner() } ?: PrivacyState()

    fun bind() {
        val owner = currentOwner()
        if (state.owner == owner) {
            if (owner != null && !state.busy) refresh()
            return
        }
        revision++
        job?.cancel()
        state = PrivacyState(owner = owner, pending = owner?.let(store::pendingBlacklist))
        if (owner != null) refresh()
    }

    fun refresh() = operate { owner, active, update ->
        update { it.copy(canEdit = false, pendingChecked = false) }
        val snapshot = api.cloudBlacklist(api.verifiedSession(owner))
        if (!active()) return@operate
        val pending = store.pendingBlacklist(owner)
        val verified = pending != null && snapshot.confirms(pending.uid, pending.permissions)
        if (verified && !store.persistBlacklistChange(owner, null)) throw IOException("已核对，但无法清除本机待核对记录")
        if (active()) update { it.copy(snapshot = snapshot, pending = pending.takeUnless { verified }, pendingChecked = snapshot.complete, canEdit = snapshot.complete,
            message = if (verified) "已核对百度云黑名单" else null) }
    }

    fun lookup(rawUid: String) = operate { owner, _, update ->
        val uid = rawUid.trim()
        require(validCommunityUid(uid) && uid != owner) { "请输入其他吧友的有效 UID" }
        val person = api.profile(uid).person
        update { current -> current.copy(target = current.snapshot?.entries?.firstOrNull { it.uid == uid }
            ?: CloudBlacklistEntry(uid, person.name, BlacklistPermissions(false, false, false))) }
    }

    fun clearTarget() { if (state.owner == currentOwner()) state = state.copy(target = null) }

    fun edit(target: CloudBlacklistEntry, desired: BlacklistPermissions) = operate { owner, active, update ->
        check(state.canEdit && store.pendingBlacklist(owner) == null) { "请先完整读取并核对百度云黑名单" }
        check(target.uid != owner && validCommunityUid(target.uid)) { "无法更新自己的黑名单权限" }
        update { it.copy(canEdit = false, pendingChecked = false) }
        val session = api.verifiedSession(owner)
        val current = api.cloudBlacklist(session)
        if (!active()) return@operate
        update { it.copy(snapshot = current, canEdit = current.complete) }
        check(current.complete) { "百度返回的名单不完整，请刷新后再试" }
        val baseline = current.entries.firstOrNull { it.uid == target.uid }?.permissions ?: BlacklistPermissions(false, false, false)
        check(baseline == target.permissions) { "百度端权限已变化，请重新查看目标后再修改" }
        val pending = PendingBlacklistChange(target.uid, desired)
        val attempt = SubmissionAttempt()
        update { it.copy(target = null) }
        try {
            attempt.beforeDispatch { store.persistBlacklistChange(owner, pending) }
            if (!active()) return@operate
            update { it.copy(pending = pending, pendingChecked = false) }
            api.setCloudBlacklist(session, target.uid, desired)
            attempt.serverAcknowledged()
            if (!active()) return@operate
            val after = api.cloudBlacklist(session)
            if (!active()) return@operate
            val verified = after.confirms(target.uid, desired) && store.persistBlacklistChange(owner, null)
            update { it.copy(snapshot = after, pending = pending.takeUnless { verified }, pendingChecked = after.complete, canEdit = after.complete,
                message = if (verified) "已更新并核对百度云黑名单" else "结果待核对，请刷新名单") }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (!attempt.uncertain(error) && attempt.markerStarted) store.persistBlacklistChange(owner, null)
            update { it.copy(pending = store.pendingBlacklist(owner), message =
                if (attempt.uncertain(error)) "结果待核对，请刷新名单" else error.message ?: "更新失败") }
        }
    }

    fun acknowledgeUnverified() = operate { owner, _, update ->
        check(state.pendingChecked && state.pending != null) { "请先完整读取百度云黑名单" }
        if (!store.persistBlacklistChange(owner, null)) throw IOException("无法清除本机待核对记录")
        update { it.copy(pending = null, message = "已清除待核对提示，请以当前名单为准") }
    }

    private fun operate(action: suspend (String, () -> Boolean, ((PrivacyState) -> PrivacyState) -> Unit) -> Unit) {
        val owner = currentOwner() ?: return
        if (state.owner != owner || state.busy) return
        val generation = ++revision
        fun active() = generation == revision && currentOwner() == owner
        fun update(transform: (PrivacyState) -> PrivacyState) { if (active()) state = transform(state) }
        update { it.copy(busy = true, message = null, target = null) }
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try { action(owner, ::active, ::update) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { update { it.copy(message = error.message ?: "百度云黑名单暂不可用，请重试") } }
            finally { update { it.copy(busy = false) } }
        }
    }
}
