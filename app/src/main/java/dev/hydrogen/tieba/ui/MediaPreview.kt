package dev.hydrogen.tieba.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.hydrogen.tieba.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.flick.FlickToDismiss
import me.saket.telephoto.flick.FlickToDismissState.GestureState
import me.saket.telephoto.flick.rememberFlickToDismissState
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

val LocalOpenVideo = staticCompositionLocalOf<(VideoSource) -> Unit> { {} }

@OptIn(ExperimentalTelephotoApi::class)
@Composable
internal fun ImageViewer(gallery: ImageGallery, defaultQuality: ImageQuality, stickers: StickerController,
    resolveSources: suspend (ImageGallery) -> ImageGallery, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val pager = rememberPagerState(initialPage = gallery.initialIndex) { gallery.sources.size }
    val scope = rememberCoroutineScope()
    val interfaceDensity = LocalDensity.current
    val zoomedPages = remember(gallery) { mutableStateMapOf<Int, Boolean>() }
    var gestureNavigation by remember(gallery) { mutableStateOf(ImageGestureNavigation.Idle) }
    val flick = rememberFlickToDismissState(rotateOnDrag = false)
    val latestDismiss by rememberUpdatedState(onDismiss)
    val timing = LocalMotionTiming.current
    val motion = LocalMotionEnabled.current
    LaunchedEffect(flick, motion) {
        snapshotFlow { flick.gestureState }.collect { state ->
            if (state is GestureState.Dismissed || (!motion && state is GestureState.Dismissing)) latestDismiss()
        }
    }
    var controlsVisible by remember(gallery) { mutableStateOf(true) }
    fun switchImage(direction: Int) {
        // Use the pager's pending destination so repeated/reversed taps can
        // interrupt an in-flight slide without snapping back to currentPage.
        val destination = (pager.targetPage + direction).coerceIn(0, pager.pageCount - 1)
        scope.launch {
            if (motion) pager.animateScrollToPage(destination, animationSpec = spring(stiffness = timing.stiffness(Spring.StiffnessMedium)))
            else pager.scrollToPage(destination)
        }
    }
    var originalPages by remember(gallery) { mutableStateOf(emptySet<Int>()) }
    val requestedQuality = if (originalPages.isEmpty()) defaultQuality else ImageQuality.Original
    var saving by remember { mutableStateOf(false) }
    var findingDownload by remember { mutableStateOf(false) }
    var pendingDownload by remember { mutableStateOf<ImageSource?>(null) }
    var resolved by remember(gallery) { mutableStateOf(gallery) }
    var resolving by remember(gallery, defaultQuality) { mutableStateOf(gallery.threadId.isNotBlank() && gallery.sources.any { it.needsPreviewDetails(defaultQuality) }) }
    var resolutionError by remember(gallery) { mutableStateOf<String?>(null) }
    var metadataRetry by remember(gallery) { mutableIntStateOf(0) }
    var acceptedPreviews by remember(gallery, defaultQuality) { mutableStateOf(emptySet<Int>()) }
    LaunchedEffect(gallery, requestedQuality, metadataRetry) {
        if (gallery.threadId.isBlank() || resolved.sources.none { it.needsPreviewDetails(requestedQuality) }) return@LaunchedEffect
        resolving = true; resolutionError = null
        try { resolved = resolveSources(gallery) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { resolutionError = "暂时无法加载完整图片，请重试" }
        finally { resolving = false }
    }
    val snack = remember { SnackbarHostState() }
    val layer = rememberGraphicsLayer()
    val scene = remember(layer) { GlassScene(layer) }
    fun download(source: ImageSource) {
        if (saving) return
        saving = true
        scope.launch {
            var downloaded: DownloadedImage? = null
            val message = try {
                val file = ImageDownload.fetch(source, context.cacheDir)
                downloaded = file
                DownloadStorage.save(context.applicationContext, file)
                "已下载到 Download/HTieBa"
            } catch (e: CancellationException) { throw e }
              catch (_: SecurityException) { "无法写入下载文件，请允许存储权限后重试" }
              catch (e: Exception) {
                e.message?.takeIf { it.any { c -> c.code > 127 } } ?: "图片下载失败，请检查网络或存储空间后重试"
            } finally {
                downloaded?.file?.delete()
                saving = false
            }
            snack.showSnackbar(message)
        }
    }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val source = pendingDownload
        pendingDownload = null
        if (granted && source != null) download(source)
        else scope.launch { snack.showSnackbar("下载需要存储权限，请在系统应用权限中允许后重试") }
    }
    fun prepareDownload(page: Int) {
        if (saving || findingDownload || pendingDownload != null) return
        findingDownload = true
        scope.launch {
            try {
                val needsOriginal = resolved.sources[page].downloadAddress(allowOnlyKnownAddress = gallery.threadId.isBlank()) == null
                if (needsOriginal && gallery.threadId.isNotBlank()) resolved = resolveSources(gallery)
                val source = resolved.sources[page]
                val address = source.downloadAddress(allowOnlyKnownAddress = gallery.threadId.isBlank())
                if (address == null) {
                    snack.showSnackbar("贴吧未提供这张图片的高清文件地址")
                    return@launch
                }
                val downloadSource = source.copy(original = address)
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingDownload = downloadSource
                    storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    download(downloadSource)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                snack.showSnackbar("无法获取高清地址，请检查网络后重试")
            } finally {
                findingDownload = false
            }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            onDispose { }
        }
        CompositionLocalProvider(LocalGlassScene provides scene, LocalDensity provides interfaceDensity) {
            Box(Modifier.fillMaxSize().semantics {
                customActions = listOf(CustomAccessibilityAction(if (controlsVisible) "隐藏图片工具栏" else "显示图片工具栏") {
                    controlsVisible = !controlsVisible; true
                }, CustomAccessibilityAction("关闭图片预览") { onDismiss(); true })
            }) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - flick.offsetFraction }.background(Color.Black))
                val dragging = flick.gestureState !is GestureState.Idle
                val navigationEnabled = gestureNavigation.allowsNavigation(zoomedPages[pager.settledPage] == true)
                FlickToDismiss(state = flick, enabled = navigationEnabled,
                    modifier = Modifier.fillMaxSize().pointerInput(pager, zoomedPages) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            // Toggling Flick/Pager while a finger is down changes the parent input
                            // chain, cancelling Telephoto just as the image crosses its zoom threshold.
                            gestureNavigation = ImageGestureNavigation.onDown(zoomedPages[pager.settledPage] == true)
                            try {
                                // Observe only. Telephoto gets first refusal on movement in Main.
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                } while (event.changes.any { it.pressed })
                            } finally {
                                gestureNavigation = ImageGestureNavigation.Idle
                            }
                        }
                    }) {
                    HorizontalPager(state = pager, userScrollEnabled = navigationEnabled,
                        modifier = Modifier.fillMaxSize().then(if (LocalRichEffects.current) Modifier.captureGlassScene(scene) else Modifier), key = { it }) { page ->
                        val source = resolved.sources[page]
                        val original = page in originalPages
                        val quality = if (original) ImageQuality.Original else defaultQuality
                        val needsDetail = gallery.threadId.isNotBlank() && source.needsPreviewDetails(quality) && page !in acceptedPreviews
                        when {
                            needsDetail && resolving -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                AppCircularProgressIndicator(color = Color.White)
                            }
                            needsDetail -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(resolutionError ?: "贴吧未返回这张图片的完整图片地址", color = Color.White, modifier = Modifier.padding(16.dp))
                                BubbleTextButton(onClick = { metadataRetry++ }) { Text("重试加载") }
                                BubbleTextButton(onClick = { acceptedPreviews = acceptedPreviews + page }) { Text("查看现有图片") }
                            }
                            else -> MediaImage(
                                source, quality, active = page == pager.settledPage, motion = motion,
                                onTap = { controlsVisible = !controlsVisible }, onZoom = { zoomedPages[page] = it },
                            )
                        }
                    }
                }
                AnimatedVisibility(visible = controlsVisible && !dragging, modifier = Modifier.align(Alignment.TopCenter),
                    enter = fadeIn(tween(if (motion) timing.duration(HydrogenMotion.ImageControlsEnterDuration) else 0, easing = LinearEasing)) +
                        slideInVertically(tween(if (motion) timing.duration(HydrogenMotion.ImageControlsEnterDuration) else 0, easing = HydrogenMotion.EaseOut)) { if (motion) -it / 12 else 0 },
                    exit = fadeOut(tween(if (motion) timing.duration(HydrogenMotion.ImageControlsExitDuration) else 0, easing = LinearEasing)) +
                        slideOutVertically(tween(if (motion) timing.duration(HydrogenMotion.ImageControlsExitDuration) else 0, easing = HydrogenMotion.EaseOut)) { if (motion) -it / 12 else 0 }) {
                    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp)) {
                        GlassPanel(Modifier.fillMaxWidth(), backdrop = true, liquid = true) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                BubbleIconButton(onClick = onDismiss) { ThemeIcon(Icons.Outlined.Close, "关闭图片") }
                                Text(if (gallery.sources.size > 1) "${pager.currentPage + 1} / ${gallery.sources.size}" else "",
                                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                if (gallery.sources.size > 1) {
                                    BubbleIconButton(onClick = { switchImage(-1) }, enabled = pager.targetPage > 0) {
                                        ThemeIcon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "上一张图片")
                                    }
                                    BubbleIconButton(onClick = { switchImage(1) }, enabled = pager.targetPage < gallery.sources.lastIndex) {
                                        ThemeIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "下一张图片")
                                    }
                                }
                                BubbleIconButton(onClick = {
                                    val page = pager.currentPage
                                    originalPages = if (page in originalPages) originalPages - page else originalPages + page
                                    acceptedPreviews = acceptedPreviews - page
                                }, enabled = defaultQuality != ImageQuality.Original) {
                                    val original = pager.currentPage in originalPages || defaultQuality == ImageQuality.Original
                                    ThemeIcon(if (original) Icons.Outlined.Hd else Icons.Outlined.Image,
                                        if (original) "恢复设置画质" else "查看高清原图")
                                }
                                val current = resolved.sources[pager.currentPage]
                                val stickerId = remember(gallery, pager.currentPage) { gallery.sources[pager.currentPage].stickerId() }
                                val saved = stickers.entries.any { it.id == stickerId }
                                BubbleIconButton(enabled = stickerId != null && !stickers.busy, onClick = {
                                    val id = stickerId ?: return@BubbleIconButton
                                    val feedback: (String) -> Unit = { message -> scope.launch { snack.showSnackbar(message) } }
                                    if (saved) stickers.remove(id, feedback)
                                    else {
                                        val address = current.downloadAddress(allowOnlyKnownAddress = true)
                                            ?: current.previewUrl(ImageQuality.Medium)
                                        stickers.save(id, ImageSource(address), feedback)
                                    }
                                }) {
                                    if (stickers.busy) AppCircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    else ThemeIcon(if (saved) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                                        if (saved) "移除收藏表情" else "收藏为表情")
                                }
                                BubbleIconButton(
                                    enabled = !saving && !findingDownload && pendingDownload == null && !resolving,
                                    onClick = { prepareDownload(pager.currentPage) },
                                ) {
                                    if (saving || findingDownload) AppCircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    else ThemeIcon(Icons.Outlined.Download, "下载图片到 Download/HTieBa")
                                }
                            }
                        }
                    }
                }
                SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
        }
    }
}

@OptIn(ExperimentalTelephotoApi::class)
@Composable
private fun MediaImage(
    source: ImageSource,
    quality: ImageQuality,
    active: Boolean,
    motion: Boolean,
    onTap: () -> Unit,
    onZoom: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val timing = LocalMotionTiming.current
    val url = IdentityParser.imageUrl(source.previewUrl(quality))
    var attempt by remember(url) { mutableIntStateOf(0) }
    key(url, attempt) {
        val zoom = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 8f))
        val state = rememberZoomableImageState(zoom)
        var failed by remember { mutableStateOf(false) }
        val request = remember(context, url) {
            ImageRequest.Builder(context).data(url).crossfade(false)
                .listener(onError = { _, _ -> failed = true }).build()
        }
        LaunchedEffect(zoom, active) {
            if (active) snapshotFlow { (zoom.zoomFraction ?: 0f) > .001f }.collect(onZoom)
            else {
                zoom.resetZoom(SnapSpec())
                onZoom(false)
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (url.isNotEmpty()) ZoomableAsyncImage(
                model = request, contentDescription = "预览图片", modifier = Modifier.fillMaxSize(),
                state = state, imageLoader = LocalAppImageLoader.current, onClick = { onTap() },
                onDoubleClick = DoubleClickToZoomListener { current, point ->
                    val animation = if (motion) tween<Float>(timing.duration(HydrogenMotion.ImageZoomDuration), easing = CubicBezierEasing(.22f, .61f, .36f, 1f)) else SnapSpec()
                    if ((current.zoomFraction ?: 0f) > .001f) current.resetZoom(animation)
                    else current.zoomBy(zoomFactor = 1.5f, centroid = point, animationSpec = animation)
                },
            )
            when {
                url.isEmpty() || failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (url.isEmpty()) "图片地址不可用" else "图片加载失败，请检查网络后重试", color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp))
                    if (url.isNotEmpty()) BubbleTextButton(onClick = { attempt++ }) { Text("重试") }
                }
                !state.isImageDisplayed -> AppCircularProgressIndicator(color = Color.White)
            }
        }
    }
}
