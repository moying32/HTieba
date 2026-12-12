package dev.hydrogen.tieba.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.ThreadItem

@Composable
internal fun ThreadPollCard(model: TiebaViewModel, thread: ThreadItem) {
    val poll = thread.poll ?: return
    val ballot = poll.ballot
    var selection by rememberSaveable(thread.id, model.account.uid) { mutableStateOf(arrayListOf<Int>()) }
    val pending = model.pending != null
    val checking = (model.account.uid to thread.id) in model.pollVerification
    val closed = ballot?.closed(System.currentTimeMillis() / 1000) == true
    val eligible = ballot != null && !ballot.voted && !closed && !checking && model.account.loggedIn && !model.accountReadOnly
    GlassPanel(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(poll.title.ifBlank { "投票" }, style = MaterialTheme.typography.titleMedium)
            if (ballot == null) {
                poll.options.filter(String::isNotBlank).forEach { Text(it) }
                Text("贴吧未提供完整投票详情")
                BubbleTextButton(onClick = { model.updateVote(thread, null) }, enabled = !pending) { Text("刷新投票详情") }
                return@Column
            }
            val reported = ballot.choices.mapNotNull { it.votes }
            val totalVotes = if (reported.size == ballot.choices.size) reported.sum().takeIf { it > 0 } else null
            ballot.choices.forEach { option ->
                val selected = option.id in (if (ballot.voted) ballot.selected else selection)
                BubbleFilterChip(selected, onClick = {
                    selection = ArrayList(when {
                        selected -> selection - option.id
                        ballot.multiple -> selection + option.id
                        else -> listOf(option.id)
                    })
                }, enabled = eligible && !pending, label = { Text(option.text + (option.votes?.let { " · $it 票" } ?: "")) },
                    modifier = Modifier.heightIn(min = LocalTouchTarget.current))
                if (totalVotes != null && option.votes != null) {
                    LinearProgressIndicator(progress = { (option.votes.toDouble() / totalVotes).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                }
            }
            Text(when {
                closed -> "投票已截止"
                ballot.voted -> "已参与投票"
                checking -> "等待确认投票结果"
                !model.account.loggedIn -> "登录后参与投票"
                model.accountReadOnly -> "全局只读模式已开启"
                ballot.multiple -> "可选择多项"
                else -> "请选择一项"
            }, style = MaterialTheme.typography.bodySmall)
            if (eligible) BubbleOutlinedButton(onClick = { model.updateVote(thread, selection.toSet()) },
                enabled = !pending && selection.isNotEmpty()) { Text("提交投票") }
            else if (checking) BubbleTextButton(onClick = { model.updateVote(thread, null) }, enabled = !pending) { Text("查看服务器结果") }
        }
    }
}
