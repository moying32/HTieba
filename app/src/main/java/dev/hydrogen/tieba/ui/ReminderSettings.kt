package dev.hydrogen.tieba.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ReminderSettings(model: TiebaViewModel) {
    val service = model.reminders
    val context = LocalContext.current
    val uid = model.account.uid
    val signedIn = model.account.loggedIn && uid.isNotBlank()
    var enabled by remember(uid) { mutableStateOf(signedIn && service.owner == uid) }
    var allowed by remember { mutableStateOf(service.allowed) }
    var checking by remember(uid) { mutableStateOf(false) }
    var status by remember(uid) { mutableStateOf("") }
    var message by remember(uid) { mutableStateOf("") }
    var permissionOwner by remember { mutableStateOf("") }
    fun enable() {
        if (!signedIn || uid != model.account.uid) return
        enabled = service.enable(uid)
        allowed = service.allowed
        checking = enabled && service.checking
        message = if (enabled) "" else "未能开启，请检查系统通知权限和后台限制"
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && permissionOwner == uid) enable() else message = "未开启系统通知，可稍后在系统设置中允许"
        permissionOwner = ""
    }
    LaunchedEffect(uid, enabled, signedIn) {
        while (true) {
            allowed = service.allowed
            enabled = signedIn && service.owner == uid
            checking = enabled && service.checking
            val last = service.lastCheck
            status = when {
                !signedIn -> "登录后可开启互动提醒"
                !enabled -> "仅在主动开启后检查新互动"
                !allowed -> "系统通知受限，请在系统设置中允许通知"
                !service.scheduled -> "系统任务未运行，请重新开启提醒"
                checking && last == 0L -> "首次检查中，仅记录现有消息进度。离线时等待联网"
                checking -> "已请求检查，等待联网或系统调度完成"
                service.failed -> "上次检查未全部成功，请核对网络和登录状态"
                last > 0 -> "上次检查 ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(last))}"
                else -> "等待系统首次检查"
            }
            delay(if (checking) 1000L else 3000L)
        }
    }
    PreferenceSwitch("后台互动提醒", "回复、@我和点赞。约每 30 分钟检查一次，省电和网络限制可能延迟提醒。", enabled, signedIn) { value ->
        if (!value) {
            service.disable()
            enabled = false
            message = "已关闭互动提醒"
        } else if (Build.VERSION.SDK_INT >= 33 && !allowed) {
            permissionOwner = uid
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else enable()
    }
    Column(Modifier.padding(horizontal = Design.pageInset)) {
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium)
        if (signedIn && !allowed) BubbleTextButton(onClick = {
            runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                .onFailure { message = "请在系统设置中打开氢贴吧的通知权限" }
        }) { Text("系统通知设置") }
        if (enabled && allowed) BubbleTextButton(enabled = !checking, onClick = {
            checking = service.checkNow()
            message = if (checking) "" else "暂时无法安排检查"
        }) { Text(if (checking) "等待检查完成…" else "立即检查互动") }
    }
}
