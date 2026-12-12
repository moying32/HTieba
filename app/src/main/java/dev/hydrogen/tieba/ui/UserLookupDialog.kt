package dev.hydrogen.tieba.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import dev.hydrogen.tieba.data.parsePublicUid

@Composable
internal fun UserLookupDialog(model: TiebaViewModel) {
    if (!model.userLookupOpen) return
    var input by rememberSaveable { mutableStateOf("") }
    val valid = parsePublicUid(input, allowBare = true) != null
    val submit = { if (valid) model.openUid(input) else false }
    val dismiss = { model.userLookupOpen = false }
    FormDialog("按 UID 查人", dismiss, actions = {
        FormAction("取消", dismiss, Modifier.weight(1f))
        FormAction("查看资料", { submit() }, Modifier.weight(1f), enabled = valid, primary = true)
    }) { body ->
        Column(body.verticalScroll(rememberScrollState())) {
            AppTextField(input, { input = it.take(4096) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("贴吧 UID 或分享文案") },
                supportingText = { if (input.isNotBlank() && !valid) Text("请输入有效的 UID 或包含 UID 的贴吧分享文案") },
                isError = input.isNotBlank() && !valid,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }))
        }
    }
}
