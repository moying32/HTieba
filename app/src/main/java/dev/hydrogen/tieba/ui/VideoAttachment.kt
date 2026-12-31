package dev.hydrogen.tieba.ui

import android.content.Context
import android.os.SystemClock
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import dev.hydrogen.tieba.R
import dev.hydrogen.tieba.data.IdentityParser
import dev.hydrogen.tieba.data.VideoSource
import dev.hydrogen.tieba.data.MediaParser
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun VideoAttachment(url: String, cover: String = "", title: String = "贴吧视频", threadId: String = "",
    modifier: Modifier = Modifier.fillMaxWidth(), iconOnly: Boolean = false) {
    val open=LocalOpenVideo.current
    Surface(
        onClick = { open(VideoSource(url, cover, title, threadId)) },
        shape = RoundedCornerShape(12.dp), color = Color(0xFF101216),
        modifier = modifier.aspectRatio(16f / 9f).semantics { role = Role.Button },
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (cover.isNotBlank()) PostImage(cover, Modifier.fillMaxSize())
            Box(Modifier.size(if (iconOnly) 42.dp else 54.dp)
                .background(Color.Black.copy(alpha = .64f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(VideoPlayIcon, "播放视频", Modifier.size(27.dp), tint = Color.White)
            }
        }
    }
}

private fun videoColors() = darkColorScheme(primary=Color.White,onPrimary=Color.Black,
    surface=Color(0xFF181C23),onSurface=Color.White,background=Color.Black,onBackground=Color.White,outline=Color(0xFFADB6C2))

@Composable
fun VideoPreview(model: TiebaViewModel) {
    val source = model.video ?: return
    val queue = model.videoQueue
    val pager = rememberPagerState(initialPage = model.videoIndex) { queue.size }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val timing = LocalMotionTiming.current
    val motion = LocalMotionEnabled.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val interfaceDensity = LocalDensity.current
    val activity = remember(context) { context.mediaActivity() }
    val rotation = remember(activity) { activity?.let(::VideoOrientation) }
    val preferences = remember { VideoSessionPreferences() }
    DisposableEffect(rotation) { onDispose { rotation?.restore() } }
    LaunchedEffect(pager.settledPage) { model.seekVideoPage(pager.settledPage) }

    fun navigate(delta: Int) {
        val destination = pager.targetPage + delta
        if (destination !in queue.indices) return
        scope.launch {
            if (motion) pager.animateScrollToPage(destination, animationSpec = spring(stiffness = timing.stiffness(Spring.StiffnessMedium)))
            else pager.scrollToPage(destination)
        }
    }

    Dialog(onDismissRequest = model::closeVideo,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        DisposableEffect(view) {
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            controller?.apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
        }
        CompositionLocalProvider(LocalDensity provides interfaceDensity, LocalGlassScene provides null) {
            MaterialTheme(colorScheme = videoColors()) {
                VerticalPager(
                    state = pager, modifier = Modifier.fillMaxSize().background(Color.Black),
                    userScrollEnabled = queue.size > 1 && !landscape,
                    beyondViewportPageCount = if (queue.size > 1) 1 else 0,
                    key = { if (queue.size > 1) queue[it].threadId else it },
                ) { page ->
                    if (page == model.videoIndex) {
                        VideoPlaybackPage(
                            source, model, window, landscape, queue.size > 1 && !landscape,
                            preferences, pageIndex = page, pageCount = queue.size,
                            onPage = ::navigate, onRotate = {
                                rotation?.request(if (landscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
                            },
                        )
                    } else VideoPoster(queue[page].cover)
                }
            }
        }
    }
}

private class VideoSessionPreferences {
    var muted by mutableStateOf(false)
    var speed by mutableFloatStateOf(1f)
    var volume by mutableFloatStateOf(1f)
}

@Composable
private fun VideoPoster(url: String) {
    val cover = remember(url) { IdentityParser.imageUrl(url) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (cover.isNotBlank()) AsyncImage(model = cover, contentDescription = null,
            modifier = Modifier.fillMaxSize(), imageLoader = LocalAppImageLoader.current, contentScale = ContentScale.Fit)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoPlaybackPage(
    source: VideoSource, model: TiebaViewModel, window: android.view.Window?, landscape: Boolean,
    swipePages: Boolean, preferences: VideoSessionPreferences, pageIndex: Int, pageCount: Int,
    onPage: (Int) -> Unit, onRotate: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val playableUrl = remember(source.url) { MediaParser.playable(source.url) }
    val player = remember(playableUrl) {
        playableUrl.takeIf(String::isNotEmpty)?.let {
            ExoPlayer.Builder(context.applicationContext).setSeekBackIncrementMs(5_000).build().apply {
                setAudioAttributes(AudioAttributes.DEFAULT, true)
                setHandleAudioBecomingNoisy(true)
                volume = if (preferences.muted) 0f else preferences.volume
                setPlaybackSpeed(preferences.speed)
                setMediaItem(MediaItem.fromUri(it))
                prepare()
                playWhenReady = lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            }
        }
    }
    var playing by remember(player) { mutableStateOf(false) }
    var buffering by remember(player) { mutableStateOf(player!=null) }
    var ended by remember(player) { mutableStateOf(false) }
    var firstFrame by remember(player) { mutableStateOf(false) }
    var error by remember(player) { mutableStateOf<String?>(null) }
    var position by remember(player) { mutableLongStateOf(0) }
    var duration by remember(player) { mutableLongStateOf(0) }
    var seeking by remember(player) { mutableStateOf<Long?>(null) }
    var seekable by remember(player) { mutableStateOf(false) }
    var seekOrigin by remember(player) { mutableLongStateOf(0L) }
    var scrubWasPlaying by remember(player) { mutableStateOf(false) }
    var lastPreviewAt by remember(player) { mutableLongStateOf(0L) }
    var tracks by remember(player) { mutableStateOf(Tracks.EMPTY) }
    var qualityMenu by remember(player) { mutableStateOf(false) }
    var timeBarFocused by remember(player) { mutableStateOf(false) }
    var gestureFeedback by remember(player) { mutableStateOf<String?>(null) }
    var gestureActive by remember(player) { mutableStateOf(false) }
    var wantsToPlay by remember(player) { mutableStateOf(player?.playWhenReady == true) }
    var controls by remember { mutableStateOf(true) }
    var speedMenu by remember { mutableStateOf(false) }
    val holdSpeed=remember(player) { VideoHoldSpeed() }
    var boosting by remember(player) { mutableStateOf(false) }
    var multipleTouches by remember(player) { mutableStateOf(false) }
    var controlFocused by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    val revealControls: () -> Unit = { controls=true; interactionTick++ }
    val finishHold: () -> Unit = {
        holdSpeed.finish()?.let { previous ->
            player?.setPlaybackSpeed(previous)
            boosting=false
            revealControls()
        }
    }
    val latestFinishHold by rememberUpdatedState(finishHold)
    val accessibility=remember { context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager }
    var touchExploration by remember { mutableStateOf(accessibility.isTouchExplorationEnabled) }
    DisposableEffect(accessibility) {
        val listener=AccessibilityManager.TouchExplorationStateChangeListener { touchExploration=it }
        accessibility.addTouchExplorationStateChangeListener(listener)
        onDispose { accessibility.removeTouchExplorationStateChangeListener(listener) }
    }
    DisposableEffect(player,lifecycle) {
        val listener=object: Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                duration = player.duration.coerceAtLeast(0L)
                seekable = player.isCurrentMediaItemSeekable && duration > 0L
                tracks = player.currentTracks
                wantsToPlay = player.playWhenReady
            }
            override fun onRenderedFirstFrame() { firstFrame = true }
            override fun onIsPlayingChanged(value: Boolean) {
                playing=value
                position=player?.currentPosition?.coerceAtLeast(0) ?: 0
                if(!value) { latestFinishHold(); controls=true }
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo,newPosition: Player.PositionInfo,reason: Int) {
                position=newPosition.positionMs.coerceAtLeast(0)
            }
            override fun onPlaybackStateChanged(state: Int) { buffering=state==Player.STATE_BUFFERING; ended=state==Player.STATE_ENDED }
            override fun onPlayerError(e: PlaybackException) {
                latestFinishHold(); error="视频暂时无法播放（${e.errorCodeName}）"; buffering=false; controls=true
            }
        }
        playing = player?.isPlaying == true
        buffering = player?.playbackState == Player.STATE_BUFFERING
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_PAUSE) {
            scrubWasPlaying = false
            latestFinishHold()
            speedMenu = false
            qualityMenu = false
            player?.pause()
        } }
        player?.addListener(listener); lifecycle.lifecycle.addObserver(observer)
        onDispose { latestFinishHold(); player?.removeListener(listener); player?.release(); lifecycle.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(player, preferences.muted, preferences.speed, preferences.volume) {
        player?.volume = if (preferences.muted) 0f else preferences.volume
        if (!holdSpeed.active) player?.setPlaybackSpeed(preferences.speed)
    }
    LaunchedEffect(player, playing, controls, touchExploration, seeking != null) {
        if (player != null && (controls || touchExploration || !playing) && seeking == null) {
            position = player.currentPosition.coerceAtLeast(0)
            while (playing) {
                delay(100)
                position = player.currentPosition.coerceAtLeast(0)
            }
        }
    }
    val failure = model.videoError ?: error ?: if (player == null && !model.videoLoading) "视频地址不可用" else null
    val scrubbing = seeking != null
    val controlsPinned = gestureActive || !VideoControlsPolicy.canAutoHide(
        playing = playing, busy = buffering || model.videoLoading, seeking = scrubbing, menuOpen = speedMenu || qualityMenu,
        touchExploration = touchExploration, holding = boosting, failed = failure != null,
        controlFocused = controlFocused || timeBarFocused,
    )
    LaunchedEffect(controls, controlsPinned, boosting, interactionTick) {
        if (controls && !controlsPinned && !boosting) {
            delay(VideoControlsPolicy.AutoHideDelay)
            controls = false
        }
    }
    LaunchedEffect(gestureFeedback, gestureActive) {
        if (gestureFeedback != null && !gestureActive) {
            delay(750)
            gestureFeedback = null
        }
    }
    fun seekTo(target: Long, preview: Boolean = false) {
        if (!seekable || player == null) return
        player.setSeekParameters(if (preview) SeekParameters.CLOSEST_SYNC else SeekParameters.DEFAULT)
        player.seekTo(target.coerceIn(0, duration))
    }
    fun beginSeek(target: Long) {
        if (!seekable || player == null) return
        seekOrigin = player.currentPosition.coerceIn(0, duration)
        scrubWasPlaying = player.playWhenReady
        player.pause()
        seeking = target
        lastPreviewAt = 0L
        revealControls()
    }
    fun finishSeek(target: Long, cancelled: Boolean) {
        if (seeking == null) return
        position = (if (cancelled) seekOrigin else target).coerceIn(0, duration)
        seekTo(position)
        seeking = null
        if (scrubWasPlaying && lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) player?.play()
        scrubWasPlaying = false
        revealControls()
    }
    val togglePlayback: () -> Unit = letPlayback@{
        latestFinishHold(); revealControls()
        if (scrubbing) return@letPlayback
        player?.let {
            if (error != null) return@let
            if (ended) { it.seekTo(0); it.play() }
            else if (it.playWhenReady) it.pause() else it.play()
        }
    }
    val latestTogglePlayback by rememberUpdatedState(togglePlayback)
    val latestToggleControls by rememberUpdatedState<() -> Unit> {
        if (!controlsPinned) controls = !controls
        interactionTick++
    }
    val latestBeginHold by rememberUpdatedState<() -> Unit> {
        if(player!=null && !multipleTouches && !touchExploration && error==null && model.videoError==null && !model.videoLoading) {
            holdSpeed.begin(player.isPlaying,player.playbackParameters.speed)?.let { rate ->
                boosting=true; controls=false; speedMenu=false; player.setPlaybackSpeed(rate)
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (player != null) AndroidView(
            factory = { LayoutInflater.from(it).inflate(R.layout.video_player, null, false) as PlayerView },
            update = { it.player = player; it.keepScreenOn = wantsToPlay && failure == null },
            modifier = Modifier.fillMaxSize(), onRelease = { it.player = null },
        )
        if (!firstFrame) VideoPoster(source.cover)
        val showControls = (controls || controlsPinned) && !boosting
        Box(Modifier.fillMaxSize()
            .semantics {
                role=Role.Button
                contentDescription="视频画面，播放时长按左右两侧临时2倍速，松手恢复"
                if (!controlsPinned) onClick(if(showControls) "隐藏播放控件" else "显示播放控件") {
                    latestToggleControls(); true
                }
                customActions = buildList {
                    if (player != null && failure == null) add(CustomAccessibilityAction("播放或暂停") { latestTogglePlayback(); true })
                    if (pageIndex > 0) add(CustomAccessibilityAction("上一个视频") { onPage(-1); true })
                    if (pageIndex + 1 < pageCount) add(CustomAccessibilityAction("下一个视频") { onPage(1); true })
                }
            }.onKeyEvent { event ->
                if(event.type==KeyEventType.KeyUp && (event.key==Key.Spacebar || event.key==Key.Enter)) {
                    latestTogglePlayback(); true
                } else false
            }.focusable()
            .pointerInput(player,touchExploration) {
                detectTapGestures(onTap={ latestToggleControls() }, onDoubleTap = { latestTogglePlayback() },
                    onLongPress=if(touchExploration) null else { point ->
                        if(VideoControlsPolicy.isHoldEdge(point.x,size.width.toFloat())) latestBeginHold()
                    },onPress={
                        try { tryAwaitRelease() } finally { latestFinishHold() }
                    })
            }.pointerInput(player) {
                try {
                    awaitPointerEventScope {
                        while(true) {
                            val count=awaitPointerEvent(PointerEventPass.Initial).changes.count { it.pressed }
                            if(count>1) { multipleTouches=true; latestFinishHold() }
                            if(count==0) multipleTouches=false
                        }
                    }
                } finally { multipleTouches=false; latestFinishHold() }
            }.videoDragInput(
                enabled = player != null && failure == null && !touchExploration,
                pageSwipe = swipePages,
                onStart = {
                    latestFinishHold()
                    revealControls()
                    gestureActive = true
                    gestureFeedback = null
                },
                duration = { if (seekable) duration else 0L },
                position = { player?.currentPosition ?: 0L },
                readBrightness = { window.videoBrightness(context) },
                writeBrightness = { value -> window?.let { it.attributes = it.attributes.apply { screenBrightness = value } } },
                readVolume = { if (preferences.muted) 0f else preferences.volume },
                writeVolume = { value -> preferences.muted = false; preferences.volume = value },
                onPreview = { gestureFeedback = it },
                onFinish = { target ->
                    target?.let { seekTo(it) }
                    gestureActive = false
                    revealControls()
                },
            ))
        val busy = failure == null && (model.videoLoading || buffering)
        var showLoading by remember(player) { mutableStateOf(false) }
        LaunchedEffect(busy) {
            if (busy) delay(220)
            showLoading = busy
        }
        when {
            gestureFeedback != null -> VideoFeedback(gestureFeedback.orEmpty(), Modifier.align(Alignment.Center))
            busy && showLoading && !scrubbing -> VideoLoading(model.videoLoading, firstFrame, Modifier.align(Alignment.Center))
            !busy && failure == null && !scrubbing && !wantsToPlay -> VideoCenterButton(
                ended, landscape, Modifier.align(Alignment.Center), togglePlayback,
            )
            ended && failure == null -> VideoCenterButton(true, landscape, Modifier.align(Alignment.Center), togglePlayback)
        }

        val timing = LocalMotionTiming.current
        val motion = LocalMotionEnabled.current
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(if (motion) tween(timing.duration(150), easing = HydrogenMotion.EaseOut) else snap()),
            exit = fadeOut(if (motion) tween(timing.duration(110), easing = HydrogenMotion.EaseOut) else snap()),
            modifier = Modifier.fillMaxSize().onFocusChanged { controlFocused = it.hasFocus }.focusGroup(),
        ) {
            Box(Modifier.fillMaxSize()) {
                VideoTopBar(pageIndex, pageCount, source, landscape, model::closeVideo, onPage,
                    Modifier.align(Alignment.TopCenter))
                VideoBottomBar(
                    source = source, landscape = landscape, playing = wantsToPlay && !ended, ended = ended,
                    enabled = player != null && failure == null, muted = preferences.muted, speed = preferences.speed,
                    time = videoTime(seeking ?: position), total = videoTime(duration),
                    onPlayback = togglePlayback, onMute = { preferences.muted = !preferences.muted; revealControls() },
                    onRotate = { latestFinishHold(); revealControls(); onRotate() },
                    speedMenu = speedMenu, onSpeedMenu = { speedMenu = it; revealControls() },
                    onSpeed = { preferences.speed = it; speedMenu = false; revealControls() },
                    qualityMenu = qualityMenu, onQualityMenu = { qualityMenu = it; revealControls() },
                    qualityChoices = remember(tracks) { tracks.videoQualityChoices() },
                    selectedQuality = player?.trackSelectionParameters?.overrides?.values?.firstOrNull(),
                    onQuality = { choice ->
                        player?.let {
                            it.trackSelectionParameters = it.trackSelectionParameters.buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO).apply {
                                    if (choice != null) setOverrideForType(choice)
                                }.build()
                        }
                        qualityMenu = false
                        revealControls()
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    VideoTimeline(
                        player = player, playing = playing, position = position, duration = duration,
                        enabled = seekable && failure == null, modifier = Modifier.fillMaxWidth(),
                        onFocus = { timeBarFocused = it }, onStart = ::beginSeek,
                        onMove = { target ->
                            if (seeking != null) {
                                seeking = target
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastPreviewAt >= 160) {
                                    lastPreviewAt = now
                                    seekTo(target, preview = true)
                                }
                            }
                        },
                        onStop = ::finishSeek,
                    )
                }
            }
        }
        if (boosting) VideoFeedback("2× 倍速播放", Modifier.align(Alignment.TopCenter)
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility).padding(top = 20.dp))
        if (failure != null) VideoFailure(failure, Modifier.align(Alignment.Center), onRetry = {
            revealControls()
            if (player != null && error != null) {
                error = null
                firstFrame = false
                player.prepare()
                player.play()
            } else model.retryVideo()
        }, onOriginal = source.threadId.takeIf(String::isNotBlank)?.let { id ->
            { model.closeVideo(); model.officialThread(id) }
        })
    }
}

internal fun videoTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000
    val minutes = seconds / 60
    return if (minutes >= 60) "%d:%02d:%02d".format(minutes / 60, minutes % 60, seconds % 60)
    else "%d:%02d".format(minutes, seconds % 60)
}
