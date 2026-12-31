package dev.hydrogen.tieba.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import dev.hydrogen.tieba.ui.theme.LocalVisualStyle
import dev.hydrogen.tieba.ui.theme.PixelPanelShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import dev.hydrogen.tieba.data.DEFAULT_INTERFACE_SCALE
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import dev.hydrogen.tieba.R
import dev.hydrogen.tieba.data.ReleaseUpdates
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.ThemeMode
import dev.hydrogen.tieba.data.GlassPalette
import dev.hydrogen.tieba.data.VisualStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import dev.hydrogen.tieba.ui.theme.HydrogenTheme
import dev.hydrogen.tieba.ui.theme.PixelStepShape
import dev.hydrogen.tieba.ui.theme.SurfaceFinish
import dev.hydrogen.tieba.ui.theme.currentDesign

@Composable
fun SettingsScreen(model: TiebaViewModel, modifier: Modifier) {
    var colorPicker by rememberSaveable { mutableStateOf(false) }
    var logout by rememberSaveable { mutableStateOf(false) }
    var appearancePage by rememberSaveable { mutableStateOf<String?>(null) }
    var predictiveReturn by remember { mutableStateOf<Pair<String?, String?>?>(null) }
    fun openPage(page: String) { predictiveReturn = null; appearancePage = page }
    fun back(gesture: Boolean = false) {
        val parent = settingsParent(appearancePage)
        predictiveReturn = if (gesture) appearancePage to parent else null
        appearancePage = parent
    }
    val settingsScroll = rememberScrollState()
    val timing by rememberUpdatedState(LocalMotionTiming.current)
    val motion = LocalMotionEnabled.current
    val backPreview = rememberBackPreview(appearancePage != null && model.settingsOpen, motion, appearancePage) { back(it) }
    val pageContent: @Composable (String?) -> Unit = { page ->
        when (page) {
            "fonts" -> FontSettings(model) { back() }
            "themes" -> ThemeManager(model, { back() }, { openPage("guide") })
            "guide" -> ThemeGuide(model) { back() }
            "filters", "privacy-filters" -> ContentFilterSettings(model) { back() }
            "cloud-blacklist" -> CloudBlacklistSettings(model) { back() }
            "downloads" -> DownloadedImagesScreen { back() }
            "backups" -> BackupSettings(model, { back() }, { openPage("backup-reading") })
            "backup-reading", "reading-backup" -> ReadingBackupSettings(model) { back() }
            else -> Column(Modifier.fillMaxSize()) {
                val title = when (page) {
                    "appearance" -> "外观与主题"; "size" -> "字体与界面"; "media" -> "阅读与媒体"
                    "interaction" -> "交互与动效"; "privacy" -> "社区与隐私"; "account" -> "账号"; "about" -> "关于氢贴吧"
                    "updates" -> "软件更新"; "support" -> "赞赏作者"; else -> "设置"
                }
                ScreenHeading(title, onBack = { if (page == null) model.settingsOpen = false else back() })
                key(page) {
                Column(Modifier.verticalScroll(if (page == null) settingsScroll else rememberScrollState()).navigationBarsPadding().padding(bottom = 28.dp)) {
                    when (page) {
                        null -> {
                            SettingsGroup("界面与阅读") {
                                SettingsEntry("外观与主题", "视觉主题、玻璃透明度、推荐页布局", Icons.Outlined.Palette) { openPage("appearance") }
                                SettingsEntry("字体与界面", "字体、字号与界面 50–150%", Icons.Outlined.FormatSize) { openPage("size") }
                                SettingsEntry("阅读与媒体", "图片精度、徽章、内容过滤与缓存", Icons.Outlined.Article) { openPage("media") }
                                SettingsEntry("交互与动效", "玻璃效果、减弱动效、导航", Icons.Outlined.Tune) { openPage("interaction") }
                            }
                            SettingsGroup("账号与数据") {
                                SettingsEntry("社区与隐私", "本机内容过滤、百度云黑名单、互动通知入口", Icons.Outlined.Shield) { openPage("privacy") }
                                SettingsEntry("备份与恢复", "阅读记录、设置与主题、加密草稿和聊天", Icons.Outlined.Backup) { openPage("backups") }
                                SettingsEntry("账号", model.account.name.ifBlank { "登录百度账号" }, Icons.Outlined.PersonOutline) { openPage("account") }
                            }
                            SettingsGroup("关于与支持") {
                                SettingsEntry("关于氢贴吧", "软件介绍与 GitHub 地址", Icons.Outlined.Info) { openPage("about") }
                                SettingsEntry("检查更新", "当前 ${dev.hydrogen.tieba.BuildConfig.VERSION_NAME} · 启动时自动检查", Icons.Outlined.SystemUpdate) { openPage("updates") }
                                SettingsEntry("赞赏作者", "通过支付宝或微信支持作者", Icons.Outlined.FavoriteBorder) { openPage("support") }
                            }
                        }
                        "appearance" -> {
                            val preferences = model.discoveryPreferences
                            PreferenceSwitch("跟随系统壁纸取色", "Android 12 及以上，关闭后使用手动配色",
                                preferences.wallpaper, android.os.Build.VERSION.SDK_INT >= 31) { preferences.wallpaper = it }
                            PreferenceSwitch("顶栏着色", "在页面顶栏使用当前主题的强调色", preferences.coloredHeader) { preferences.coloredHeader = it }
                            StylePicker(model)
                            if (model.customTheme == null && model.visualStyle == VisualStyle.Liquid) GlassPreferences(model)
                            if (currentDesign.finish != SurfaceFinish.Solid && (model.customTheme != null || model.visualStyle != VisualStyle.Liquid))
                                NavigationFadePreferences(model, showPreview = true)
                            SectionLabel("推荐页正文行数")
                            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                (2..6).forEach { lines ->
                                    BubbleFilterChip(selected = model.recommendationLines == lines,
                                        onClick = { model.changeRecommendationLines(lines) }, label = { Text("$lines 行") },
                                        modifier = Modifier.heightIn(min = LocalTouchTarget.current))
                                }
                            }
                            SectionLabel("推荐页缩略图宽度")
                            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(50, 75, 100).forEach { percent ->
                                    BubbleFilterChip(selected = model.recommendationMediaPercent == percent,
                                        onClick = { model.changeRecommendationMediaPercent(percent) }, label = { Text("$percent%") },
                                        modifier = Modifier.heightIn(min = LocalTouchTarget.current))
                                }
                            }
                            model.customTheme?.let { Text("正在使用自制主题：${it.name}",style=MaterialTheme.typography.bodyMedium,
                                color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(horizontal=20.dp,vertical=10.dp)) }
                            BubbleOutlinedButton(onClick={ openPage("themes") },modifier=Modifier.fillMaxWidth().padding(horizontal=20.dp).heightIn(min=LocalTouchTarget.current)) { Text("导入与管理主题") }
                            Text("浅深模式", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
                            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ThemeMode.entries.forEach { mode ->
                                    BubbleFilterChip(selected = model.theme == mode, onClick = { model.setThemeMode(mode) }, label = { Text(mode.label) }, modifier = Modifier.heightIn(min = LocalTouchTarget.current))
                                }
                            }
                            Row(Modifier.fillMaxWidth().navigationBubble().pressableRow { colorPicker = true }.heightIn(min = LocalTouchTarget.current).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("自定义主题色", style = MaterialTheme.typography.bodyLarge)
                                    Text("#${model.accentColor} · 点按更换", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF000000 or model.accentColor.toLong(16)))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                            }
                        }
                        "size" -> {
                            BubbleTextButton(onClick={ openPage("fonts") },modifier=Modifier.fillMaxWidth().padding(horizontal=20.dp).heightIn(min=LocalTouchTarget.current)) { Text("更换字体 · 中英文独立设置") }
                            SizePreferences(model)
                        }
                        "media" -> {
                            SectionLabel("图片预览精度")
                            Column(Modifier.padding(horizontal=20.dp)) {
                                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    dev.hydrogen.tieba.data.ImageQuality.entries.forEach { quality ->
                                        BubbleFilterChip(selected=model.imageQuality==quality,onClick={ model.changeImageQuality(quality) },
                            label={ Text(quality.label) },modifier=Modifier.heightIn(min=LocalTouchTarget.current))
                                    }
                                }
                                Text(model.imageQuality.description + "。大图打开后按此精度读取。原图缺失时使用接口可用的最清晰地址。",
                                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            PreferenceSwitch("大字号阅读", "帖子正文、评论和楼中楼字号增加", model.largeText, model::setLargeReading)
                            SectionLabel("刷帖预览图清晰度")
                            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                dev.hydrogen.tieba.data.ImageQuality.entries.forEach { quality ->
                                    BubbleFilterChip(selected = model.feedImageQuality == quality, onClick = { model.changeFeedImageQuality(quality) },
                                        label = { Text(quality.label) })
                                }
                            }
                            Text("列表使用接口提供的对应图片地址；高清和原画可能消耗更多流量。大图预览精度独立设置。",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp))
                            PreferenceSwitch("显示装饰徽章", "控制等级旁的图片标识；保留吧内等级与吧务身份", model.showDecorativeBadges, model::changeDecorativeBadges)
                            SettingsEntry("本机内容过滤", "管理屏蔽作者、贴吧与隐藏帖子") { openPage("filters") }
                            SettingsEntry("阅读备份", "导出或合并本地收藏与浏览历史") { openPage("reading-backup") }
                            SettingsEntry("已下载的图片", "查看已保存的原图与存储占用") { openPage("downloads") }
                            CachePreferences()
                        }
                        "privacy" -> {
                            PreferenceSwitch("全局只读模式", "限制账号写入，保留浏览、登录和本机操作", model.accountReadOnly, model::changeAccountReadOnly)
                            SettingsEntry("本机内容过滤", "管理这台设备上隐藏的帖子与屏蔽规则") { openPage("privacy-filters") }
                            SettingsEntry("百度云黑名单", "按当前百度账号管理关注、互动和私信限制") { openPage("cloud-blacklist") }
                            ReminderSettings(model)
                            SectionLabel("消息首页入口")
                            val visible = model.visibleNotices
                            dev.hydrogen.tieba.data.NoticeKind.entries.forEach { kind ->
                                PreferenceSwitch(kind.label, "控制此类别在消息首页的入口", kind in visible) {
                                    model.changeNoticeVisibility(kind, it)
                                }
                            }
                            Text("仅调整氢贴吧内的入口。百度账号的通知和系统推送设置不受影响。",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                        }
                        "interaction" -> {
                            PreferenceSwitch("显示玻璃效果", "在玻璃主题中启用背景采样", model.richEffects, model::changeRichEffects)
                            PreferenceSwitch("减弱动效", "减少页面位移和按压缩放", model.reduceMotion, model::changeReduceMotion)
                            MotionSpeedPreference(model)
                            DiscoveryPreferenceRows(model)
                            PreferenceSwitch("自动收起导航", "向下刷帖时隐藏，向上滚动时恢复", model.autoHideNavigation, model::changeAutoHideNavigation)
                        }
                        "account" -> {
                            AccountDetails(model)
                            PreferenceSwitch("旧版私信连接", "首次登录凭据缺少 HTTPS 保护，默认关闭。可使用官方私信入口，吧群照常使用。", model.chats.privateEnabled, model.chats::changePrivateEnabled)
                            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BubbleOutlinedButton(onClick = model::refreshAccount, enabled = !model.account.loading && model.pending == null, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) { Text(if (model.account.loading) "正在刷新" else "刷新账号") }
                                BubbleTextButton(onClick = { if (model.account.loggedIn) logout = true else model.login() }, enabled = model.pending == null, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) { Text(if (model.account.loggedIn) "退出登录" else "登录百度账号") }
                            }
                            model.account.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(20.dp)) }
                        }
                        "updates" -> UpdateSettings(model.updates)
                        "about" -> AboutSettings()
                        "support" -> AuthorSupport()
                    }
                }
                }
            }
        }
    }
    // An instant branch must never retain an outgoing AnimatedContent child.
    // Recreate the animation container when the policy changes so its remembered
    // transition spec cannot carry the previous policy into the next navigation.
    val pageTransition = updateTransition(appearancePage, label = "设置页面路由")
    key(motion) {
        if (!motion) Box(modifier) { pageContent(appearancePage) }
        else pageTransition.AnimatedContent(modifier = modifier, transitionSpec = {
            if ((initialState to targetState) == predictiveReturn) {
                return@AnimatedContent pageGestureExitTransition(timing)
            }
            pageSlideTransition(settingsDirection(initialState, targetState), timing)
                .using(SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> tween(0) }))
        }) { page -> Box(Modifier.fillMaxSize().then(backPreview.layer(page)).themeCanvas()) { pageContent(page) } }
    }
    if (colorPicker) AccentPicker(model, onDismiss = { colorPicker = false })
    if (logout) AlertDialog(onDismissRequest = { logout = false }, title = { Text("退出当前账号？") },
        text = { Text("清除此设备中的百度登录状态，本地收藏和阅读设置会保留。") },
        confirmButton = { BubbleTextButton(onClick = { logout = false; model.logout() }) { Text("退出登录") } },
        dismissButton = { BubbleTextButton(onClick = { logout = false }) { Text("取消") } })
}

@Composable
private fun AboutSettings() {
    val uriHandler = LocalUriHandler.current
    var openFailed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("氢贴吧 ${dev.hydrogen.tieba.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
        Text("氢贴吧是一款第三方 Android 贴吧客户端。你可以在推荐和关注之间切换，逛吧、看帖、发图文，在楼中楼里接着聊。",
            style = MaterialTheme.typography.bodyLarge)
        Text("应用采用原生界面，过滤广告，支持自定义主题、字体和阅读布局。",
            style = MaterialTheme.typography.bodyLarge)
        Text("氢贴吧并不是由专业的软件工程师所制作的，所以问题较多请见谅。氢贴吧并不希望成为你的最后一款第三方百度贴吧，但是希望能在你找到下一款更好的第三方贴吧之前为你带来最好的体验",
            style = MaterialTheme.typography.bodyLarge)
    }
    SettingsEntry("GitHub 项目主页", ReleaseUpdates.REPOSITORY_URL) {
        openFailed = runCatching { uriHandler.openUri(ReleaseUpdates.REPOSITORY_URL) }.isFailure
    }
    if (openFailed) {
        Text("无法打开 GitHub，请检查浏览器后重试。", color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
    }
}

@Composable
private fun AuthorSupport() {
    Column(Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("作者没零花钱了，希望你的支持（不支持也没事）",
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Image(painterResource(R.drawable.support_smile), contentDescription = "咧嘴笑的猫咪",
            modifier = Modifier.widthIn(max = 160.dp).fillMaxWidth().aspectRatio(644f / 608f).clip(RoundedCornerShape(12.dp)))
        Image(painterResource(R.drawable.support_codes), contentDescription = "赞赏作者，左侧为支付宝收款码，右侧为微信收款码",
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().aspectRatio(4f / 3f))
    }
}

@Composable
private fun SettingsGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = if (LocalVisualStyle.current == VisualStyle.Pixel) PixelPanelShape else MaterialTheme.shapes.large
    Text(label, Modifier.padding(start = 24.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = colors.primary)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape).background(colors.surface),
        content = content)
}

@Composable
private fun SettingsEntry(title: String, subtitle: String, icon: ImageVector? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val outer = if (icon == null) Modifier.navigationBubble() else Modifier
    Row(Modifier.fillMaxWidth().then(outer)
        .clickable(interactionSource = source, indication = androidx.compose.foundation.LocalIndication.current,
            role = Role.Button, onClick = onClick)
        .heightIn(min = LocalTouchTarget.current).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) {
            val shape = if (LocalVisualStyle.current == VisualStyle.Pixel) PixelStepShape else CircleShape
            Box(Modifier.size(36.dp).pressMotion(source, .9f).background(colors.primaryContainer, shape),
                contentAlignment = Alignment.Center) {
                ThemeIcon(icon, null, Modifier.size(20.dp), colors.onPrimaryContainer)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        ThemeIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), colors.onSurfaceVariant)
    }
}

@Composable
private fun MotionSpeedPreference(model: TiebaViewModel) {
    var speed by remember(model.motionSpeed) { mutableFloatStateOf(model.motionSpeed) }
    val display = String.format(java.util.Locale.ROOT, "%.2f×", speed)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("动效速度 · $display", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            BubbleTextButton(
                onClick = { speed = 1f; model.changeMotionSpeed(1f) },
                enabled = speed != 1f, modifier = Modifier.heightIn(min = LocalTouchTarget.current)
            ) { Text("恢复默认") }
        }
        GlassSlider(value = speed, onValueChange = { speed = it },
            valueRange = dev.hydrogen.tieba.data.MotionSpeedRange, steps = 0, label = "动效速度",
            onValueChangeFinished = { model.changeMotionSpeed(speed) })
        Text(if (LocalMotionEnabled.current) "0.1× 至 2×，默认 1×" else "已减弱动效，恢复动效后使用此速度",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SizePreferences(model: TiebaViewModel) {
    var text by rememberSaveable(model.textScale) { mutableFloatStateOf(model.textScale) }
    var interfaceSize by rememberSaveable(model.interfaceScale) { mutableFloatStateOf(model.interfaceScale) }
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("字体大小 · ${(text * 100).roundToInt()}%", style = MaterialTheme.typography.bodyLarge)
        GlassSlider(value = text, onValueChange = { text = (it * 100).roundToInt() / 100f }, valueRange = .5f..1.5f,
            steps = 99, label = "字体大小")
        FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            listOf(50,75,100,125,150).forEach { percent ->
                BubbleTextButton(onClick={ text=percent/100f },modifier=Modifier.heightIn(min=LocalTouchTarget.current)) { Text("$percent%") }
            }
        }
        Text("界面大小 · ${(interfaceSize * 100).roundToInt()}%", style = MaterialTheme.typography.bodyLarge)
        GlassSlider(value = interfaceSize, onValueChange = { interfaceSize = it },
            valueRange = .5f..1.5f, steps = 0, label = "界面大小")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(50, 75, 100, 125, 150).forEach { percent ->
                BubbleTextButton(onClick = { interfaceSize = percent / 100f }) { Text("$percent%") }
            }
        }
        Text("字体在系统字号基础上调整；界面倍率调整图标、间距和控件。点应用后生效。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding((14 * interfaceSize / model.interfaceScale).dp)) {
                Text("讨论值得被好好看见。", fontSize = (16 * text / model.textScale).sp)
                Text("字号预览 · 中文与 Aa 123", fontSize = (12 * text / model.textScale).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { model.changeTextScale(text); model.changeInterfaceScale(interfaceSize) },
                enabled = text != model.textScale || interfaceSize != model.interfaceScale, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) { Text("应用大小") }
            BubbleTextButton(onClick = {
                text = 1f; interfaceSize = DEFAULT_INTERFACE_SCALE
                model.changeTextScale(text); model.changeInterfaceScale(interfaceSize)
            }, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) { Text("恢复默认大小") }
        }
    }
}

@Composable
private fun GlassPreferences(model: TiebaViewModel) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("整条玻璃底栏", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("${(model.glassTransparency * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
        }
        GlassTransparencyPreview(navigationLabelOpacity = navigationFadeOpacity(model.navigationFadeEnabled, model.navigationFadeTransparency))
        GlassSlider(
            value = model.glassTransparency,
            onValueChange = model::previewGlassTransparency,
            onValueChangeFinished = model::saveGlassTransparency,
            valueRange = 0f..1f, steps = 0, label = "整条玻璃底栏透明度",
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("柔雾", style = MaterialTheme.typography.bodySmall)
            Text("通透", style = MaterialTheme.typography.bodySmall)
        }
        Text("玻璃底色", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPalette.entries.forEach { palette ->
                BubbleFilterChip(selected = palette == model.glassPalette, onClick = { model.changeGlassPalette(palette) },
                    label = { Text(palette.label) })
            }
        }
    }
    NavigationFadePreferences(model, showPreview = false)
}

@Composable
private fun NavigationFadePreferences(model: TiebaViewModel, showPreview: Boolean) {
    val rich = LocalRichEffects.current
    val enabled = model.navigationFadeEnabled
    val transparency = model.navigationFadeTransparency
    PreferenceSwitch(
        "底栏标签渐隐",
        if (rich) "只改变未选中标签的底色，不改变整条玻璃" else "开启「显示玻璃效果」后生效",
        enabled, model::changeNavigationFadeEnabled,
    )
    if (!enabled) return

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("渐隐中心透明度", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("${(transparency * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
        }
        if (rich && showPreview) GlassTransparencyPreview(navigationLabelOpacity = navigationFadeOpacity(true, transparency))
        GlassSlider(
            value = transparency,
            onValueChange = model::previewNavigationFadeTransparency,
            onValueChangeFinished = model::saveNavigationFadeTransparency,
            valueRange = 0f..1f, steps = 0, label = "渐隐中心透明度",
        )
        Text("数值越高，标签底色越淡", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GlassTransparencyPreview(navigationLabelOpacity: Float? = null) {
    val scheme = MaterialTheme.colorScheme
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val scene = remember(layer) { GlassScene(layer) }
    Box(Modifier.fillMaxWidth().height(58.dp).clip(MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
        val sample = if (LocalRichEffects.current) Modifier.captureGlassScene(scene) else Modifier
        Canvas(Modifier.matchParentSize().then(sample)) {
            drawRect(Brush.horizontalGradient(listOf(scheme.primaryContainer, scheme.surface, scheme.primaryContainer)))
            for (stripe in 0..8) {
                val x = size.width * stripe / 8f
                drawLine(
                    color = scheme.primary.copy(alpha = if (stripe % 2 == 0) .62f else .30f),
                    start = Offset(x - size.height * .3f, size.height),
                    end = Offset(x + size.height * .3f, 0f),
                    strokeWidth = (if (stripe % 2 == 0) 5.dp else 2.dp).toPx(),
                )
            }
        }
        CompositionLocalProvider(LocalGlassScene provides scene) {
            GlassPanel(Modifier.fillMaxWidth(.59f).heightIn(min = 40.dp), backdrop = true, liquid = true,
                tintStrength = if (navigationLabelOpacity == null) 1f else NavigationGlassTintStrength) {
                Box(Modifier.heightIn(min = 40.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val backing = if (navigationLabelOpacity != null && navigationLabelOpacity > 0f) {
                        Modifier.frostedNavigationLabel(scheme.surface, navigationLabelOpacity)
                    } else Modifier
                    Text(if (navigationLabelOpacity == null) "玻璃预览" else "底栏预览",
                        style = MaterialTheme.typography.labelLarge, color = scheme.onSurface,
                        modifier = backing.padding(horizontal = 18.dp, vertical = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun StylePicker(model: TiebaViewModel) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).selectableGroup()) {
        Text("界面主题", style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 12.dp, bottom = 10.dp))
        listOf(VisualStyle.Liquid, VisualStyle.Pixel, VisualStyle.Claude, VisualStyle.Minimal).forEach { style ->
            val selected = model.customTheme == null && model.visualStyle == style
            val colors = MaterialTheme.colorScheme
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (selected) colors.primaryContainer else colors.surface,
                contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
                border = BorderStroke(if (selected) 1.dp else .5.dp,
                    if (selected) colors.primary else colors.outlineVariant),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    .heightIn(min = LocalTouchTarget.current)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { model.changeVisualStyle(style) }),
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val previewAccent = when {
                        selected -> model.accentColor
                        style == VisualStyle.Liquid -> model.glassPalette.accent
                        else -> style.defaultAccent
                    }
                    HydrogenTheme(model.theme, previewAccent, style, glassPalette = model.glassPalette) {
                        val preview = MaterialTheme.colorScheme
                        Surface(shape = if (style == VisualStyle.Pixel) PixelStepShape else MaterialTheme.shapes.small,
                            color = preview.background,
                            border = BorderStroke(.75.dp, preview.outlineVariant), modifier = Modifier.size(48.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                ThemeTabIcon(HomeTab.Feed, selected = true, Modifier.size(25.dp), preview.primary)
                            }
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(style.label, style = MaterialTheme.typography.titleSmall)
                        Text(style.description, style = MaterialTheme.typography.bodySmall,
                            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
                    }
                    if (selected) ThemeIcon(Icons.Outlined.Check, null, Modifier.size(20.dp), tint = colors.onPrimaryContainer)
                }
            }
        }
    }
}

@Composable
internal fun PreferenceSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    PreferenceSwitch(title, subtitle, checked, enabled = true, onChange = onChange)

@Composable
internal fun PreferenceSwitch(title: String, subtitle: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBubble().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
        .heightIn(min = LocalTouchTarget.current).padding(horizontal = 18.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun AccentPicker(model: TiebaViewModel, onDismiss: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var input by rememberSaveable { mutableStateOf(model.accentColor) }
    val hex = input.trim().removePrefix("#").uppercase()
    val valid = Regex("[0-9A-F]{6}").matches(hex)
    AlertDialog(onDismissRequest = onDismiss, modifier = Modifier.imePadding(), title = { Text("选一个你的颜色") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("选取预设，或输入任意六位十六进制色值。")
            listOf(listOf("326A54", "246BCE", "7954AB"), listOf("B64C68", "A45D20", "53616A")).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { value ->
                        val chosen = hex == value
                        Box(Modifier.size(52.dp).clip(CircleShape).selectable(chosen, role = Role.RadioButton, onClick = { input = value })
                            .semantics { contentDescription = "主题色 #$value" }.padding(6.dp)
                            .background(Color(0xFF000000 or value.toLong(16)), CircleShape)
                            .border(if (chosen) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape), contentAlignment = Alignment.Center) {
                            if (chosen) ThemeIcon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            if (model.customTheme == null && model.visualStyle == VisualStyle.Pixel) {
                BubbleTextButton(onClick = { input = VisualStyle.Pixel.defaultAccent }) { Text("恢复像素默认色") }
            }
            AppTextField(value = input, onValueChange = { input = it.take(7) }, label = { Text("色值，例如 #246BCE") }, singleLine = true,
                isError = !valid, supportingText = { Text(if (valid) "自动适配浅色、深色与文字对比度" else "请输入六位 0–9 或 A–F，可带 #") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focus.clearFocus() }), modifier = Modifier.fillMaxWidth())
            HydrogenTheme(model.theme, if (valid) hex else model.accentColor, model.visualStyle,
                model.customTheme, model.glassPalette, scriptFonts = LocalScriptFonts.current) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("主题预览", color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
                        Text("讨论值得被好好看见。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (model.customTheme == null && model.visualStyle == VisualStyle.Pixel) {
                            val colors = MaterialTheme.colorScheme
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(shape = PixelStepShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                                    Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        ThemeTabIcon(HomeTab.Feed, selected = true, Modifier.size(20.dp), colors.primary)
                                        Text("选中")
                                    }
                                }
                                Surface(shape = PixelStepShape, color = colors.tertiary, contentColor = colors.onTertiary) {
                                    Text("发帖", modifier = Modifier.padding(8.dp))
                                }
                            }
                        } else Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary) {
                            Text("你的主题色", color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
    }, confirmButton = { BubbleTextButton(onClick = { model.changeAccent(hex); onDismiss() }, enabled = valid) { Text("应用") } },
        dismissButton = { BubbleTextButton(onClick = onDismiss) { Text("取消") } })
}
