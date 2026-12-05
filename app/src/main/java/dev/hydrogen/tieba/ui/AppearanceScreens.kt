package dev.hydrogen.tieba.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.*
import dev.hydrogen.tieba.ui.theme.HydrogenTheme
import dev.hydrogen.tieba.ui.theme.appFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val chineseFontSample = "讨论值得被好好看见。"
private const val latinFontSample = "Good stories deserve good type. Aa 123"
private val fontLicenseAssets = listOf(
    "noto_sans_sc" to "思源黑体", "source_han_serif_sc" to "思源宋体", "wenkai_lite" to "霞鹜文楷",
    "zcool_xiaowei" to "站酷小薇体", "inter" to "Inter", "lora" to "Lora",
)

@Composable
fun FontSettings(model: TiebaViewModel, onBack: () -> Unit) {
    val active = LocalScriptFonts.current
    // Keep the recovery controls readable even if a user imports a novelty font.
    CompositionLocalProvider(LocalScriptFonts provides ScriptFontFamilies()) {
        FontSettingsContent(model, active, onBack)
    }
}

@Composable
private fun FontSettingsContent(model: TiebaViewModel, active: ScriptFontFamilies, onBack: () -> Unit) {
    val context = LocalContext.current
    var script by rememberSaveable { mutableStateOf(FontScript.Chinese) }
    var licenses by rememberSaveable { mutableStateOf(false) }
    var removingId by rememberSaveable { mutableStateOf<String?>(null) }
    val enabled = !model.fontsLoading && !model.fontBusy
    val selection = model.scriptFontSettings[script]
    val sample = if (script == FontScript.Chinese) chineseFontSample else latinFontSample
    val builtIns = if (script == FontScript.Chinese) listOf(
        AppFont.Theme, AppFont.System, AppFont.NotoSans, AppFont.SourceHanSerif, AppFont.WenKai, AppFont.XiaoWei,
    ) else listOf(
        AppFont.Theme, AppFont.System, AppFont.Inter, AppFont.Lora, AppFont.NotoSans, AppFont.SourceHanSerif, AppFont.WenKai, AppFont.XiaoWei,
    )
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::importFont)
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeading("更换字体", onBack)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp)) {
            FontScript.entries.forEachIndexed { index, entry ->
                SegmentedButton(selected = script == entry, onClick = { script = entry },
                    shape = SegmentedButtonDefaults.itemShape(index, FontScript.entries.size),
                    modifier = Modifier.heightIn(min = LocalTouchTarget.current), label = { Text(entry.label) })
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).navigationBarsPadding().selectableGroup(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item("preview") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FontSectionTitle("中英文混排预览")
                    CompositionLocalProvider(LocalScriptFonts provides active) {
                        Text("$chineseFontSample $latinFontSample", style = MaterialTheme.typography.bodyLarge)
                    }
                    Text("${script.label} · ${model.fontLabel(script)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            item("import") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("支持 TTF、OTF，单个文件不超过 $MaxImportedFontMiB MB。字体仅保存在本机。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BubbleOutlinedButton(
                        // File providers can report fonts as generic binary files.
                        onClick = { picker.launch(arrayOf("*/*")) }, enabled = enabled,
                        modifier = Modifier.heightIn(min = LocalTouchTarget.current),
                    ) { Text("添加字体") }
                    val feedback = model.fontFeedback
                    val status = when {
                        model.fontsLoading -> "正在读取字体…"
                        model.fontBusy -> "正在处理字体…"
                        else -> feedback?.text
                    }
                    status?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall,
                            color = if (feedback?.isError == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
            }
            if (model.importedFonts.isNotEmpty()) item("custom-fonts") { FontSectionTitle("本机字体") }
            items(model.importedFonts, key = { it.id }) { font ->
                val preset = model.loadedImportedFont(font.id)
                val preview by produceState<FontFamily?>(null, font, preset) { value = preset ?: model.previewFont(font) }
                FontChoice(font.name, selected = selection == FontSelection.Imported(font.id), enabled = enabled,
                    preview = preset ?: preview, sample = sample, choose = { model.chooseImportedFont(script, font) },
                    remove = { removingId = font.id })
            }
            item("built-in") { FontSectionTitle("内置字体") }
            items(builtIns, key = { it.name }) { font ->
                FontChoice(font.label, font.description,
                    selected = selection == FontSelection.BuiltIn(font), enabled = enabled,
                    preview = if (font == AppFont.Theme) MaterialTheme.typography.bodyLarge.fontFamily else appFontFamily(font),
                    sample = sample, choose = { model.changeFont(script, font) })
            }
            item("licenses") {
                Text("原生界面和输入框会使用所选字体；缺字和其他文字由系统或主题字体补全。官方网页不受影响。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BubbleTextButton(onClick = { licenses = true }, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) {
                    Text("字体与授权")
                }
            }
        }
    }
    model.importedFonts.firstOrNull { it.id == removingId }?.let { font ->
        AlertDialog(onDismissRequest = { removingId = null }, title = { Text("移除此字体？") },
            text = { Text("将从氢贴吧移除 ${font.name}，不会删除原文件。正在使用此字体的语言将恢复为跟随主题。") },
            dismissButton = { BubbleTextButton(onClick = { removingId = null }) { Text("取消") } },
            confirmButton = {
                BubbleTextButton(onClick = { removingId = null; model.removeImportedFont(font) }, enabled = enabled) { Text("移除") }
            })
    }
    if(licenses) {
        val text by produceState("正在读取授权…") {
            value=withContext(Dispatchers.IO) {
                fontLicenseAssets.joinToString("\n\n") { (file, label) ->
                    context.assets.open("font_licenses/$file.txt").bufferedReader().use { "$label\n${it.readText()}" }
                }
            }
        }
        AlertDialog(onDismissRequest={ licenses=false },title={ Text("字体与授权") },text={
            SelectionContainer { Text(text,style=MaterialTheme.typography.bodySmall,modifier=Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState())) }
        },confirmButton={ BubbleTextButton(onClick={ licenses=false }) { Text("关闭") } })
    }
}

@Composable
private fun FontSectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 6.dp).semantics { heading() })
}

@Composable
private fun FontChoice(
    label: String,
    description: String? = null,
    selected: Boolean,
    enabled: Boolean,
    preview: FontFamily?,
    sample: String,
    choose: () -> Unit,
    remove: (() -> Unit)? = null,
) {
    Surface(shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (selected) 2.dp else .5.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = LocalTouchTarget.current)
                .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = choose)
                .padding(14.dp)) {
                RadioButton(selected, onClick = null, enabled = enabled)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    description?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (preview != null) {
                        Text(sample, fontFamily = preview,
                            style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            if (remove != null) IconButton(onClick = remove, enabled = enabled,
                modifier = Modifier.sizeIn(minWidth = LocalTouchTarget.current, minHeight = LocalTouchTarget.current)) {
                Icon(Icons.Outlined.Delete, contentDescription = "移除字体：$label")
            }
        }
    }
}

@Composable
fun ThemeManager(model: TiebaViewModel, onBack: () -> Unit, onGuide: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::importTheme) }
    var deleting by remember { mutableStateOf<ThemePack?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeading("导入与管理主题",onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text("选择 .h2theme 文件，先预览再应用。主题保存在本机，液态玻璃与导航手势继续沿用你的设置。",style=MaterialTheme.typography.bodyMedium)
            Button(onClick={ picker.launch(arrayOf("*/*")) },enabled=!model.themeBusy,modifier=Modifier.fillMaxWidth().heightIn(min=LocalTouchTarget.current)) { Text(if(model.themeBusy) "正在处理…" else "导入主题包") }
            BubbleOutlinedButton(onClick=onGuide,modifier=Modifier.fillMaxWidth().heightIn(min=LocalTouchTarget.current)) { Text("制作教程与 AI 提示词") }
            if(model.customThemes.isEmpty()) Text("还没有自制主题。教程中可导出示例包。",color=MaterialTheme.colorScheme.onSurfaceVariant)
            model.customThemes.forEach { pack ->
                val selected = model.customTheme?.id == pack.id
                Surface(shape=RoundedCornerShape(18.dp),border=BorderStroke(if(selected) 2.dp else .5.dp,if(selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text(pack.name + if(selected) " · 使用中" else "",style=MaterialTheme.typography.titleMedium)
                        Text("${pack.author} · ${pack.font.label}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(pack.description.isNotBlank()) Text(pack.description,style=MaterialTheme.typography.bodyMedium)
                        ThemeSample(pack,ThemeMode.Light)
                        ThemeSample(pack,ThemeMode.Dark)
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            Button(onClick={ model.chooseCustomTheme(pack) },enabled=!selected && !model.themeBusy,modifier=Modifier.heightIn(min=LocalTouchTarget.current)) { Text(if(selected) "已应用" else "应用主题") }
                            BubbleTextButton(onClick={ deleting=pack },enabled=!model.themeBusy,modifier=Modifier.heightIn(min=LocalTouchTarget.current)) { Text("删除主题",color=MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            Text("返回外观设置可切换内置主题。手动选择的字体优先于主题字体。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    model.themeImportPreview?.let { pack -> AlertDialog(onDismissRequest={ if(!model.themeBusy) model.dismissThemePreview() },title={ Text("预览 ${pack.name}") },text={
        Column(Modifier.heightIn(max=460.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("作者：${pack.author}\n字体：${pack.font.label}\n${pack.description}",style=MaterialTheme.typography.bodyMedium)
            ThemeSample(pack,ThemeMode.Light); ThemeSample(pack,ThemeMode.Dark)
            Text("配色已适配文字对比度。导入后可独立修改主题色；手动字体和液态玻璃设置保持生效。",style=MaterialTheme.typography.bodySmall)
        }
    },confirmButton={ BubbleTextButton(onClick=model::saveImportedTheme,enabled=!model.themeBusy) { Text(if(model.themeBusy) "正在导入…" else "导入并应用") } },
        dismissButton={ BubbleTextButton(onClick=model::dismissThemePreview,enabled=!model.themeBusy) { Text("取消") } }) }
    deleting?.let { pack -> AlertDialog(onDismissRequest={ deleting=null },title={ Text("删除 ${pack.name}？") },text={ Text("从本机移除该主题。重新导入原文件可以恢复；正在使用时回到此前的内置风格。") },
        confirmButton={ BubbleTextButton(onClick={ deleting=null; model.deleteTheme(pack) }) { Text("删除") } },dismissButton={ BubbleTextButton(onClick={ deleting=null }) { Text("取消") } }) }
    ThemeError(model)
}

@Composable
private fun ThemeSample(pack: ThemePack, mode: ThemeMode) {
    HydrogenTheme(mode,pack.accent,custom=pack) {
        Surface(color=MaterialTheme.colorScheme.background,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(if(mode == ThemeMode.Dark) "深色预览" else "浅色预览",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                Surface(color=MaterialTheme.colorScheme.surface,shape=RoundedCornerShape(pack.cornerRadius.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("讨论值得被好好看见。",style=MaterialTheme.typography.titleMedium)
                        Text("真实内容 · 清晰阅读 Aa 123",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun ThemeGuide(model: TiebaViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val guide by produceState("") { value=withContext(Dispatchers.IO) { context.assets.open("theme-guide.md").bufferedReader().use { it.readText() } } }
    val prompt by produceState("") { value=withContext(Dispatchers.IO) { context.assets.open("theme-ai-prompt.txt").bufferedReader().use { it.readText() } } }
    var copied by remember { mutableStateOf(false) }
    var showPrompt by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> uri?.let(model::exportThemeExample) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeading("主题制作教程",onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Button(onClick={
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("氢贴吧主题 AI 提示词",prompt)); copied=true
            },enabled=prompt.isNotEmpty(),modifier=Modifier.fillMaxWidth().heightIn(min=LocalTouchTarget.current)) { Text(if(copied) "已复制 AI 提示词" else "复制 AI 主题提示词") }
            BubbleOutlinedButton(onClick={ exporter.launch("paper-sky.h2theme") },enabled=!model.themeBusy,modifier=Modifier.fillMaxWidth().heightIn(min=LocalTouchTarget.current)) { Text("导出示例主题包") }
            BubbleTextButton(onClick={ showPrompt=!showPrompt }) { Text(if(showPrompt) "收起完整提示词" else "查看完整提示词") }
            if(showPrompt) SelectionContainer { Text(prompt,style=MaterialTheme.typography.bodySmall) }
            guide.split("\n\n").forEach { paragraph ->
                SelectionContainer { Text(paragraph.removePrefix("# ").removePrefix("## "),style=if(paragraph.startsWith("#")) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium) }
            }
        }
    }
    ThemeError(model)
}

@Composable
private fun ThemeError(model: TiebaViewModel) {
    model.themeError?.let { error -> AlertDialog(onDismissRequest=model::dismissThemeError,title={ Text("主题操作未完成") },text={ Text(error) },
        confirmButton={ BubbleTextButton(onClick=model::dismissThemeError) { Text("知道了") } }) }
}
