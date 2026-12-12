package dev.hydrogen.tieba.ui

import android.app.Activity
import android.content.Context
import android.view.accessibility.AccessibilityManager
import android.content.Intent
import android.provider.Settings
import android.database.ContentObserver
import dev.hydrogen.tieba.ui.theme.SurfaceFinish
import dev.hydrogen.tieba.ui.theme.currentDesign
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.ui.theme.HydrogenTokens
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import dev.hydrogen.tieba.OfficialActivity
import dev.hydrogen.tieba.ui.theme.HydrogenTheme

@Composable
fun HydrogenApp(model: TiebaViewModel) {
    val systemDensity = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(systemDensity.density * model.interfaceScale,
        systemDensity.fontScale * model.textScale / model.interfaceScale),
        LocalMinimumInteractiveComponentSize provides HydrogenTokens.minimumTarget / model.interfaceScale,
        LocalTouchTarget provides HydrogenTokens.minimumTarget / model.interfaceScale) {
    HydrogenTheme(model.theme, model.accentColor, model.visualStyle, model.customTheme, model.glassPalette,
        scriptFonts = selectScriptFonts(model), wallpaperColors = model.discoveryPreferences.wallpaper) {
        val context = LocalContext.current
        val accessibility = remember(context) { context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager }
        var touchExploration by remember(accessibility) { mutableStateOf(accessibility.isTouchExplorationEnabled) }
        DisposableEffect(accessibility) {
            val listener = AccessibilityManager.TouchExplorationStateChangeListener { touchExploration = it }
            accessibility.addTouchExplorationStateChangeListener(listener)
            onDispose { accessibility.removeTouchExplorationStateChangeListener(listener) }
        }
        val dark = MaterialTheme.colorScheme.background.luminance() < .5f
        var systemAnimations by remember { mutableStateOf(Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f) }
        DisposableEffect(context) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    systemAnimations = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
                }
            }
            context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
            onDispose { context.contentResolver.unregisterContentObserver(observer) }
        }
        // AnimatedContent retains transition lambdas across routes. Read the
        // current preference when each transition is created, including after
        // reduced motion has been enabled and then disabled in settings.
        val rich = model.richEffects
        val glassEnabled = rich && currentDesign.finish != SurfaceFinish.Solid
        val motion by rememberUpdatedState(!model.reduceMotion && systemAnimations)
        val layer = rememberGraphicsLayer()
        val scene = remember(layer) { GlassScene(layer) }
        CompositionLocalProvider(LocalRichEffects provides glassEnabled, LocalGlassScene provides scene, LocalMotionEnabled provides motion,
            LocalGlassTransparency provides model.glassTransparency,
            LocalColoredHeader provides model.discoveryPreferences.coloredHeader,
            LocalAppImageLoader provides coil3.SingletonImageLoader.get(context),
            LocalDecorativeBadges provides model.showDecorativeBadges, LocalFeedImageQuality provides model.feedImageQuality,
            LocalOpenVideo provides model::previewVideo) {
            LaunchedEffect(model.webUrl) {
                model.webUrl?.let { url ->
                    context.startActivity(Intent(context, OfficialActivity::class.java).putExtra("url", url).putExtra("dark", dark)
                        .putExtra("login", dev.hydrogen.tieba.data.LoginCompletion.isLoginUrl(url)))
                    model.webUrl = null
                }
            }
            SideEffect {
                (context as? Activity)?.let {
                    WindowCompat.getInsetsController(it.window, it.window.decorView).apply {
                        isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
                    }
                }
            }
            val snack = remember { SnackbarHostState() }
            LaunchedEffect(Unit) { model.messages.collect { snack.showSnackbar(it) } }
            var image by remember { mutableStateOf<dev.hydrogen.tieba.data.ImageGallery?>(null) }
            val feedScroll = rememberLazyListState()
            val followingScroll = rememberLazyListState()
            val discoveryScroll = rememberLazyListState()
            val holder = rememberSaveableStateHolder()
            LaunchedEffect(model.account) { model.chats.bind(model.account) }
            val route = model.pageRoute
            var navigationFocused by remember { mutableStateOf(false) }
            val keyboardNavigation = LocalInputModeManager.current.inputMode == InputMode.Keyboard
            val autoHide = model.autoHideNavigation && !touchExploration && !keyboardNavigation
            val autoHideBar = autoHide && !navigationFocused
            // Scroll deltas are physical px. A smaller interface must not make
            // the same short thumb movement hide/show the bar more eagerly.
            val hideDistance = with(systemDensity) { NavigationPhysics.HideDistanceDp.dp.toPx() }
            val restoreDistance = with(systemDensity) { NavigationPhysics.RestoreDistanceDp.dp.toPx() }
            val scrollConnection = remember(autoHideBar, route, hideDistance, restoreDistance) {
                NavigationScrollConnection(hideDistance, restoreDistance,
                    enabled = autoHideBar && route.startsWith("tab:") && route != "tab:Profile")
            }
            val navigationTransition = updateTransition(route.startsWith("tab:") && model.discoveryPreferences.visibleTabs.isNotEmpty() && scrollConnection.visible, label = "底栏收放")
            val backPreview = rememberBackPreview(
                enabled = model.reading != null || model.settingsOpen || model.collection != null ||
                    model.panel != null || model.forumOpen || model.tab != HomeTab.Feed,
                routeKey = route, onBack = model::back,
            )
            Scaffold(containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(snack) }, topBar = {
                if (route.startsWith("tab:") && HomeTab.Profile !in model.discoveryPreferences.visibleTabs) {
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().statusBarsPadding(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                        BubbleTextButton(onClick = { model.settingsOpen = true }) { androidx.compose.material3.Text("设置") }
                    }
                }
            }, bottomBar = {
                val reading = model.reading
                val summary = reading?.summary
                if (summary != null) {
                    ReadingActions(summary, model.bookmarks.any { it.id == reading.id },
                        onSave = { model.toggleBookmark(summary) }, onReply = { model.openComposer() },
                        onLike = { model.like(summary) }, busy = model.accountReadOnly || model.pending != null, liking = model.pending == "like:${reading.id}:")
                } else {
                    navigationTransition.AnimatedVisibility(visible = { it },
                        enter = fadeIn(tween(if (motion) 140 else 0)) + slideInVertically(tween(if (motion) 220 else 0, easing = HydrogenMotion.EaseOut)) { it },
                        exit = fadeOut(tween(if (motion) 120 else 0)) + slideOutVertically(tween(if (motion) 180 else 0, easing = HydrogenMotion.EaseOut)) { it }) {
                        GlassNavigation(model, onFocusChanged = { navigationFocused = it })
                    }
                }
            }) { padding ->
                val modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
                    .then(if (glassEnabled && route.startsWith("tab:") && (navigationTransition.currentState || navigationTransition.targetState))
                        Modifier.captureGlassScene(scene) else Modifier)
                    .themeCanvas().nestedScroll(scrollConnection)
                // Do not subscribe the root-tab transition to background forum/reader updates.
                // Keep the payload on the outgoing page during a real route change.
                val target = PageSnapshot(route, model.pageNavigation,
                    reading = if (route.startsWith("thread:")) model.reading else null,
                    panel = if (route.startsWith("panel:")) model.panel else null,
                    forum = if (route.startsWith("forum:")) ForumSnapshot(model.feed, model.forumSort) else null)
                val pageTransition = updateTransition(target, label = "页面路由")
                val pageContent: @Composable (PageSnapshot, Modifier) -> Unit = { snapshot, pageEffect ->
                    val destination=snapshot.route
                    holder.SaveableStateProvider(destination) {
                        val screen = Modifier.fillMaxSize().then(backPreview.layer(destination)).then(pageEffect).themeCanvas()
                        when {
                            destination.startsWith("thread:") -> {
                                val id = destination.substringAfter(':')
                                val reading = snapshot.reading?.takeIf { it.id == id }
                                if (reading != null) ThreadScreen(model, screen, onImage = { image = it }, state = reading, bottomInset = padding.calculateBottomPadding())
                            }
                            destination == "settings" -> SettingsScreen(model, screen)
                            destination.startsWith("collection:") -> CollectionScreen(model, destination.substringAfter(':'), screen, onImage = { image = it })
                            destination.startsWith("panel:") -> CommunityScreen(model, screen, onImage = { image = it }, state = snapshot.panel)
                            destination.startsWith("forum:") -> snapshot.forum?.let { forum ->
                                ForumScreen(model, screen, rememberLazyListState(),
                                    onSearch = { model.openForumSearch(destination.substringAfter(':'), forum.feed.forumId) },
                                    onImage = { image = it }, feed = forum.feed, forumName = destination.substringAfter(':'),
                                    sort = forum.sort, autoHideHeader = autoHide)
                            }
                            destination.startsWith("chat:") -> NativeConversation(model, screen, onImage = { image = it })
                            destination == "tab:Feed" -> StreamScreen(model, screen, if (model.followingSelected) followingScroll else feedScroll,
                                onSearch = { model.openPanel(PanelKind.Search) }, onImage = { image = it }, bottomPadding = padding, autoHideHeader = autoHide)
                            destination == "tab:Browse" -> DiscoverScreen(model, screen, discoveryScroll,
                                onSearch = { model.openPanel(PanelKind.Search) }, bottomPadding = padding, autoHideHeader = autoHide)
                            destination == "tab:Messages" -> MessagesScreen(model, screen, padding)
                            else -> ProfileScreen(model, screen, padding)
                        }
                    }
                }
                val predictive = target.navigation.isPredictiveBack(pageTransition.currentState.route, target.route)
                // Keep the same content owner when the motion policy changes.
                // Recreating it here discards a settings child's saved back stack.
                pageTransition.AnimatedContent(contentKey={ it.route },modifier=modifier,
                    transitionSpec={
                        val primary=initialState.route.startsWith("tab:") && targetState.route.startsWith("tab:") &&
                            !targetState.navigation.isBack(initialState.route, targetState.route)
                        if (!motion) EnterTransition.None togetherWith ExitTransition.None
                        else if (targetState.navigation.isPredictiveBack(initialState.route, targetState.route)) {
                            pageGestureExitTransition()
                        }
                        else if(primary) {
                            // Translation is driven on the page's graphics layer; this transition
                            // owns fade and lifetime, not animated child placement.
                            fadeIn(tween(HydrogenMotion.TabDuration, easing = HydrogenMotion.EaseOut)) togetherWith
                                fadeOut(tween(HydrogenMotion.TabDuration, easing = HydrogenMotion.EaseOut))
                        }
                        else {
                            pageSlideTransition(pageDirection(initialState.route, targetState.route, targetState.navigation))
                        }.using(SizeTransform(clip=false,sizeAnimationSpec={ _,_ -> tween(0) }))
                    }) { snapshot ->
                        val moving = pageTransition.currentState.route != pageTransition.targetState.route || pageTransition.isRunning
                        val camera = moving && motion && !predictive && pageTransition.currentState.route.startsWith("tab:") &&
                            pageTransition.targetState.route.startsWith("tab:") &&
                            !target.navigation.isBack(pageTransition.currentState.route, target.route)
                        val direction = if (camera) tabDirection(target.navigation.from, target.navigation.to) else 0
                        pageContent(snapshot, cameraMaterial(direction, MaterialTheme.colorScheme.background))
                    }
            }
            if (model.floor != null) { FloorSheet(model, onImage = { image = it }) }
            if (model.composer != null) { CommentComposer(model) }
            if (model.forumInfoOpen) { ForumInfoSheet(model) }
            image?.let { ImageViewer(it, model.imageQuality, model.stickers, resolveSources = model::resolveImageGallery) { image = null } }
            if (model.video != null) { VideoPreview(model) }
            UpdatePrompt(model.updates)
            ForumSignPreferencesDialog(model)
            UserLookupDialog(model)
            FloorImageDownloadDialog(model.floorImageDownloads)
            CloudWriteDialog(model)
            model.interactionError?.let { error -> AlertDialog(onDismissRequest = model::dismissInteractionError,
                title = { Text("操作未完成") }, text = { Text(error) },
                confirmButton = { BubbleTextButton(onClick = model::dismissInteractionError) { Text("知道了") } }) }
        }
    }
    }
}

private data class PageSnapshot(val route: String, val navigation: PageNavigation,
    val reading: ReadingState?, val panel: PanelState?, val forum: ForumSnapshot?)
private data class ForumSnapshot(val feed: FeedState, val sort: dev.hydrogen.tieba.data.ForumSort)
