package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.VisualStyle
import dev.hydrogen.tieba.ui.theme.LocalVisualStyle
import dev.hydrogen.tieba.ui.theme.SurfaceFinish
import dev.hydrogen.tieba.ui.theme.currentDesign
import dev.hydrogen.tieba.ui.theme.actionShape
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.hydrogen.tieba.ui.theme.PixelPanelShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt

val LocalRichEffects = staticCompositionLocalOf { true }
internal val LocalGlassTransparency = compositionLocalOf { .68f }
val LocalGlassScene = staticCompositionLocalOf<GlassScene?> { null }

class GlassScene(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Unspecified)
        internal set
}

fun Modifier.captureGlassScene(scene: GlassScene): Modifier = onGloballyPositioned { scene.origin = it.positionInRoot() }
    .drawWithContent {
        scene.layer.record { this@drawWithContent.drawContent() }
        drawLayer(scene.layer)
    }

@Composable
fun glassBackground(): Brush = Brush.linearGradient(listOf(
    MaterialTheme.colorScheme.background,
    MaterialTheme.colorScheme.primaryContainer.copy(alpha = .54f),
    MaterialTheme.colorScheme.background,
    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .45f),
))

@Composable
fun GlassPanel(modifier: Modifier = Modifier, backdrop: Boolean = false, liquid: Boolean = false,
    tintStrength: Float = 1f, shapeOverride: Shape? = null, content: @Composable () -> Unit) {
    val design = currentDesign
    val rich = backdrop && liquid && LocalRichEffects.current && design.finish == SurfaceFinish.Liquid
    val refracts = design.finish == SurfaceFinish.Liquid && liquid
    val scene = LocalGlassScene.current
    val blurred = rememberGraphicsLayer()
    val refraction = remember(refracts, rich) {
        if (refracts && rich && Build.VERSION.SDK_INT >= 33) runCatching { LiquidRefraction() }.getOrNull() else null
    }
    var position by remember { mutableStateOf(Offset.Unspecified) }
    val style = LocalVisualStyle.current
    val transparency = LocalGlassTransparency.current
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < .5f
    val shape = shapeOverride ?: if (style == VisualStyle.Pixel) MaterialTheme.shapes.large
        else RoundedCornerShape(if (refracts) 48.dp else design.panel.dp)
    val tint = scheme.surface
    val strength = tintStrength.coerceIn(0f, 1f)
    val opacity = if (dark) .93f - transparency * .74f else .96f - transparency * .79f
    val fill = Brush.verticalGradient(listOf(
        tint.copy(alpha = ((opacity + .07f) * strength).coerceAtMost(1f)),
        tint.copy(alpha = ((opacity - .03f) * strength).coerceAtLeast(0f)),
    ))
    val blurRadius = glassBlurDp(transparency).dp
    val rim = Brush.verticalGradient(colorStops = arrayOf(
        0f to Color.White.copy(alpha = if (dark) (.16f + transparency * .37f) else (.48f + transparency * .48f)),
        .36f to Color.White.copy(alpha = if (dark) (.08f + transparency * .13f) else (.19f + transparency * .21f)),
        .75f to scheme.onSurface.copy(alpha = .06f),
        1f to Color.White.copy(alpha = if (dark) (.12f + transparency * .20f) else (.36f + transparency * .43f)),
    ))
    Box(modifier.shadow(if (rich) 12.dp else 0.dp, shape, ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = .15f),
        spotColor = MaterialTheme.colorScheme.primary.copy(alpha = .18f)).clip(shape)
        .onGloballyPositioned { position = it.positionInRoot() }
        .drawWithCache {
            // Geometry and tint change rarely. The independent lens moves as a layer,
            // so its position never makes the backdrop build a new shader chain.
            val effect = if (rich && size.minDimension >= 1f && Build.VERSION.SDK_INT >= 31) {
                if (Build.VERSION.SDK_INT >= 33 && refraction != null)
                    refraction.effect(size.width, size.height, density, transparency)
                else BlurEffect(blurRadius.toPx(), blurRadius.toPx(), TileMode.Clamp)
            } else null
            blurred.renderEffect = effect
            onDrawWithContent {
                if (effect != null && scene != null && position.isSpecified && scene.origin.isSpecified &&
                    scene.layer.size.width > 0 && scene.layer.size.height > 0) {
                    blurred.record(size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                        drawRect(tint)
                        val delta = scene.origin - position
                        translate(delta.x, delta.y) { drawLayer(scene.layer) }
                    }
                    drawLayer(blurred)
                    drawRect(fill)
                } else drawRect(tint)
                drawContent()
            }
        }
        .then(when {
            rich -> Modifier.border(1.dp, rim, shape)
            style == VisualStyle.Pixel -> Modifier.border(1.dp, scheme.outline.copy(alpha = .75f), shape)
            style == VisualStyle.Minimal -> Modifier
            else -> Modifier.border(.75.dp, scheme.outlineVariant, shape)
        })) {
        content()
    }
}

internal fun Modifier.frostedNavigationLabel(tint: Color, opacity: Float, coverage: () -> Float = { 1f }): Modifier = drawWithCache {
    val radius = (size.height / 2f).coerceAtLeast(.5f)
    val center = Offset(size.width / 2f, radius)
    val brush = Brush.radialGradient(
        0f to tint.copy(alpha = opacity),
        .46f to tint.copy(alpha = opacity),
        .72f to tint.copy(alpha = opacity * .55f),
        1f to tint.copy(alpha = 0f),
        center = center,
        radius = radius,
    )
    val horizontalScale = size.width / (radius * 2f)
    onDrawBehind {
        scale(scaleX = horizontalScale, scaleY = 1f, pivot = center) {
            drawCircle(brush, radius, center, alpha = coverage())
        }
    }
}

internal const val NavigationGlassTintStrength = .76f

@Composable
internal fun tabContentPadding(scaffoldPadding: PaddingValues): PaddingValues {
    // Read in layout so list content keeps its scroll state when the bar is remeasured.
    return remember(scaffoldPadding) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateTopPadding() = 0.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateBottomPadding() = maxOf(132.dp, scaffoldPadding.calculateBottomPadding() + 12.dp)
        }
    }
}

@Composable
fun GlassNavigation(model: TiebaViewModel, onFocusChanged: (Boolean) -> Unit = {}) {
    val entries = model.discoveryPreferences.visibleTabs
    if (entries.isEmpty()) return
    val activeIndex = entries.indexOf(model.tab).coerceAtLeast(0)
    val regularOrder = entries == HomeTab.entries
    val timing = LocalMotionTiming.current
    val motion = LocalMotionEnabled.current
    val design = currentDesign
    val rich = LocalRichEffects.current
    val style = LocalVisualStyle.current
    // Label tint feathers out over the same blurred scene as the surrounding bar.
    val labelOpacity = navigationFadeOpacity(model.navigationFadeEnabled && rich && style != VisualStyle.Pixel, model.navigationFadeTransparency)
    // The drawing and the gesture share one rendered position. Grabbing a spring
    // never replays its target, and releasing doesn't wait for a snap coroutine.
    var position by remember { mutableFloatStateOf(activeIndex.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var releaseVelocity by remember { mutableFloatStateOf(0f) }
    var settle by remember { mutableIntStateOf(0) }
    val stretch = animateFloatAsState(if (motion && dragging && design.finish == SurfaceFinish.Liquid) .065f else 0f,
        tween(if (motion) timing.duration(120) else 0, easing = HydrogenMotion.EaseOut), label = "导航透镜形变")
    LaunchedEffect(activeIndex, dragging, settle, motion, timing) {
        if (!dragging) {
            val target = activeIndex.toFloat()
            val velocity = releaseVelocity * timing.speed
            releaseVelocity = 0f
            if (!motion) position = target
            else if (position != target || velocity != 0f) animate(position, target, velocity,
                spring(dampingRatio = if (velocity == 0f) 1f else .88f, stiffness = timing.stiffness(650f))) { value, _ ->
                if (!dragging) position = value
            }
        }
    }
    val lensShape = if (design.finish == SurfaceFinish.Liquid) CircleShape else design.actionShape(style)
    val outerShape = when (style) { VisualStyle.Liquid -> CircleShape; VisualStyle.Pixel -> PixelPanelShape; else -> null }
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        val target = LocalTouchTarget.current
        val density = LocalDensity.current
        val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
        val usableWidth = with(density) { maxWidth.roundToPx() }
        val targetPx = with(density) { target.roundToPx() }
        val columns = NavigationPhysics.columns(usableWidth, targetPx,
            with(density) { 16.dp.roundToPx() * 2 + 5.dp.roundToPx() * 2 })
        val compact = columns < entries.size
        val inset = if (compact) 0.dp else 5.dp
        val group = Modifier.padding(horizontal = if (compact) 0.dp else 16.dp, vertical = 9.dp)
        GlassPanel(group.widthIn(max = 500.dp).fillMaxWidth(), backdrop = !compact, liquid = !compact, tintStrength = NavigationGlassTintStrength,
            shapeOverride = if (compact) null else outerShape) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(inset)
                .onFocusChanged { onFocusChanged(it.hasFocus) }.focusGroup().selectableGroup()) {
                val slot = maxWidth / entries.size
                val slotPx = with(LocalDensity.current) { slot.toPx() }
                val insetPx = with(LocalDensity.current) { 2.dp.toPx() }
                val tint = MaterialTheme.colorScheme.surface
                if (!compact && model.tab in entries) Box(Modifier.matchParentSize()) {
                    Box(Modifier.width((slot - 4.dp).coerceAtLeast(0.dp)).fillMaxHeight().graphicsLayer {
                        translationX = direction * (position * slotPx + insetPx)
                        scaleX = 1f + stretch.value
                        scaleY = 1f - stretch.value * .25f
                    }.then(if (rich) Modifier.shadow(2.dp, lensShape) else Modifier)
                        .clip(lensShape)
                        .background(if (rich) Brush.verticalGradient(listOf(
                            MaterialTheme.colorScheme.surface.copy(alpha = .91f), MaterialTheme.colorScheme.primaryContainer.copy(alpha = .88f),
                        )) else Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primaryContainer)))
                        .then(if (style == VisualStyle.Pixel) Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .60f), lensShape) else Modifier)
                        .then(if (rich && style == VisualStyle.Liquid) Modifier.border(.8.dp,
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = .78f), tint.copy(alpha = .16f))), lensShape)
                            else Modifier))
                }
                val drag = if (compact || entries.count { it != HomeTab.Compose } < 2) Modifier else Modifier.pointerInput(slotPx, motion, direction, entries) {
                    if (slotPx <= 0f) return@pointerInput
                    val tracker = VelocityTracker()
                    var rawPosition = 0f
                    var lastMove = 0L
                    fun finish(cancelled: Boolean, up: Long = lastMove) {
                        val velocity = if (cancelled) 0f else NavigationPhysics.liftVelocity(
                            (direction * tracker.calculateVelocity().x / slotPx).coerceIn(-15f, 15f), lastMove, up)
                        val destination = when {
                            cancelled -> model.tab
                            regularOrder -> NavigationPhysics.destination(rawPosition, velocity, model.tab)
                            else -> NavigationPhysics.configuredDestination(rawPosition, velocity, entries, model.tab)
                        }
                        releaseVelocity = NavigationPhysics.renderedVelocity(rawPosition, velocity, entries.lastIndex.toFloat())
                        dragging = false
                        settle++
                        if (!cancelled && destination != model.tab) model.navigateTab(destination)
                    }
                    try {
                        detectDragGestures(
                            orientationLock = Orientation.Horizontal, shouldAwaitTouchSlop = { true },
                            onDragStart = { down, _, _ ->
                                rawPosition = NavigationPhysics.unresist(position, entries.lastIndex.toFloat())
                                tracker.resetTracking()
                                tracker.addPosition(down.uptimeMillis, down.position)
                                lastMove = down.uptimeMillis
                                dragging = true
                            },
                            onDrag = { change, delta ->
                                change.consume()
                                if (delta.x != 0f) lastMove = change.uptimeMillis
                                rawPosition += direction * delta.x / slotPx
                                position = NavigationPhysics.resist(rawPosition, entries.lastIndex.toFloat())
                                tracker.addPosition(change.uptimeMillis, change.position)
                            },
                            onDragEnd = { up -> finish(false, up.uptimeMillis) }, onDragCancel = { finish(true) },
                        )
                    } finally {
                        if (dragging) finish(true)
                    }
                }
                val items = if (compact) entries.chunked(columns) else listOf(entries)
                Column(Modifier.fillMaxWidth().then(drag)) {
                    items.forEach { row ->
                        val sideWeight = if (compact) (columns - row.size) / 2f else 0f
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (sideWeight > 0f) Spacer(Modifier.weight(sideWeight))
                            row.forEach { destination ->
                                key(destination) {
                                    NavigationEntry(destination, model.tab == destination, Modifier.weight(1f), lensShape,
                                        compact, labelOpacity, coverage = { NavigationPhysics.labelCoverage(position, entries.indexOf(destination)) },
                                        onClick = { model.navigateTab(destination) })
                                }
                            }
                            if (sideWeight > 0f) Spacer(Modifier.weight(sideWeight))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationEntry(destination: HomeTab, active: Boolean, modifier: Modifier, shape: Shape,
    compact: Boolean, labelOpacity: Float, coverage: () -> Float, onClick: () -> Unit) {
    val style = LocalVisualStyle.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val labelBacking = if (!compact && labelOpacity > 0f) Modifier.frostedNavigationLabel(colors.surface, labelOpacity, coverage) else Modifier
    val role = if (destination == HomeTab.Compose) Role.Button else Role.Tab
    val action = if (role == Role.Tab) Modifier.selectable(active, interactionSource = interaction, indication = null, role = role, onClick = onClick)
        else Modifier.clickable(interactionSource = interaction, indication = null, role = role, onClick = onClick)
    val background = when {
        pressed -> colors.onSurface.copy(alpha = .08f)
        compact && active -> colors.primaryContainer
        else -> Color.Transparent
    }
    val tint = if (active || destination == HomeTab.Compose) colors.primary else colors.onSurfaceVariant
    val focusRing = if (focused) Modifier.border(2.dp, colors.onSurface, shape) else Modifier
    Column(modifier.clip(shape).then(labelBacking).background(background).then(focusRing)
        .onFocusChanged { focused = it.isFocused }.then(action)
        .heightIn(min = maxOf(if (compact) 0.dp else 60.dp, LocalTouchTarget.current)).padding(vertical = if (compact) 4.dp else 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val claudeAction = style == VisualStyle.Claude && destination == HomeTab.Compose
        val pixelAction = style == VisualStyle.Pixel && destination == HomeTab.Compose
        val badge = when {
            pixelAction -> Modifier.clip(shape).background(colors.tertiary).padding(horizontal = 5.dp)
            claudeAction -> Modifier.background(colors.primary, RoundedCornerShape(9.dp)).padding(horizontal = 5.dp, vertical = 1.dp)
            else -> Modifier
        }
        val iconTint = when {
            pixelAction -> colors.onTertiary
            claudeAction -> colors.onPrimary
            else -> tint
        }
        val lift = animateFloatAsState(if (active) 1f else 0f,
            if (LocalMotionEnabled.current) spring(dampingRatio = .8f, stiffness = LocalMotionTiming.current.stiffness(620f)) else tween(0),
            label = "导航选中")
        Box(Modifier.pressFeedback(pressed, .9f).graphicsLayer {
            val progress = lift.value
            translationY = -1.dp.toPx() * progress
            scaleX = 1f + .075f * progress
            scaleY = scaleX
        }.then(badge)) {
            ThemeTabIcon(destination, active, Modifier.size(if (style == VisualStyle.Pixel) 25.dp else 23.dp), iconTint)
        }
        Text(destination.title, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelMedium,
            color = if (active) colors.primary else colors.onSurfaceVariant)
    }
}
