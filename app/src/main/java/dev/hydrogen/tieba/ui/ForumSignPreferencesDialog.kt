package dev.hydrogen.tieba.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import java.util.Locale

@Composable
internal fun ForumSignPreferencesDialog(model: TiebaViewModel) {
    if (!model.signPreferencesOpen) return
    val owner = model.account.uid
    val schedule = model.signSchedule
    val context = LocalContext.current
    var minute by rememberSaveable(owner) { mutableIntStateOf(schedule.minute(owner)) }
    var skipText by rememberSaveable(owner) { mutableStateOf(schedule.skips(owner).sorted().joinToString("\n")) }
    val normalized = skipText.lineSequence().map(String::trim).filter(String::isNotBlank).toSet()
    val format = { value: Int -> String.format(Locale.ROOT, "%02d:%02d", value / 60, value % 60) }
    val dismiss = { model.signPreferencesOpen = false }
    FormDialog("签到设置", dismiss, actions = {
        FormAction("取消", dismiss, Modifier.weight(1f))
        FormAction("保存", {
            schedule.setSkips(owner, normalized)
            schedule.setMinute(owner, minute)
            dismiss()
        }, Modifier.weight(1f), enabled = owner.isNotBlank() && model.account.loggedIn, primary = true)
    }) { body ->
        Column(body.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Design.space8)) {
            AppTextField(skipText, { skipText = it.take(4000) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("跳过的吧名，每行一个") }, minLines = 2, maxLines = 5)
            FormSwitch("定时签到", "每日运行一次，按北京时间", minute >= 0) { minute = if (it) 8 * 60 else -1 }
            if (minute >= 0) FormAction("修改时间 ${format(minute)}", {
                TimePickerDialog(context, { _, hour, min -> minute = hour * 60 + min }, minute / 60, minute % 60, true).show()
            }, Modifier.fillMaxWidth())
            Text("Android 可能在联网后延迟执行，仅使用当前已登录账号。")
            if (schedule.latest(owner).isNotBlank()) Text(schedule.latest(owner))
            Text("可在 Android 快捷设置中添加「贴吧签到」。经验以贴吧回执为准。")
        }
    }
}
