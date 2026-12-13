package com.yavin.wakeupsamurai.ui.ringing

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yavin.wakeupsamurai.R
import com.yavin.wakeupsamurai.ui.theme.WakeUpSamuraiTheme
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun DismissDragPad(
    onDismiss: () -> Unit,
    enabled: Boolean,
    plasmaGlobeRes: Int = R.drawable.plasma_globe_shell,
    isPlasmaPreview: Boolean = false,
    modifier: Modifier = Modifier,
    diagnostics: PlasmaDiagnosticsConfig = PlasmaDiagnosticsConfig(),
    perfProbe: PlasmaPerfProbe? = null,
) {
    val density = LocalDensity.current
    val dismissLabel = stringResource(R.string.dismiss)
    val dismissDragDescription = stringResource(R.string.dismiss_drag_description)
    val thumbDiameter = 72.dp
    val orbitRadius = 135.dp
    val thumbRadiusPx = with(density) { thumbDiameter.toPx() / 2f }
    val requestedOrbitRadiusPx = with(density) { orbitRadius.toPx() }
    val requestedDismissDistancePx = with(density) { thumbDiameter.toPx() * 1.2f }
    val resources = LocalResources.current
    val ribbon = remember(resources) { lazy(LazyThreadSafetyMode.NONE) { PlasmaRibbon(resources) } }
    val activeRibbon = if (diagnostics.renderer.supported &&
        (diagnostics.renderer == PlasmaRenderer.FULL_RIBBON ||
            diagnostics.renderer != PlasmaRenderer.LEGACY_STROKES && !diagnostics.glowOff)
    ) {
        ribbon.value
    } else null
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    var ambientArcs by remember(isPlasmaPreview) {
        mutableStateOf(if (isPlasmaPreview) createAmbientPlasmaArcs(Random(0)) else emptyList())
    }
    var foregroundAmbientArcs by remember(isPlasmaPreview) {
        mutableStateOf(
            if (isPlasmaPreview) createForegroundAmbientPlasmaArcs(Random(1)) else emptyList(),
        )
    }
    var anchoredDirectionalArcs by remember { mutableStateOf(emptyList<AnchoredPlasmaArc>()) }
    var directionalNowMillis by remember { mutableStateOf(SystemClock.uptimeMillis()) }
    var nextDirectionalSpawnAt by remember { mutableStateOf(Long.MAX_VALUE) }
    val random = remember { Random(System.nanoTime()) }
    val center = Offset(padSize.width / 2f, padSize.height / 2f)
    val maxDragDistancePx =
        (minOf(padSize.width, padSize.height) / 2f - thumbRadiusPx).coerceAtLeast(0f)
    val actualOrbitRadiusPx = requestedOrbitRadiusPx.coerceAtMost(maxDragDistancePx)
    val dismissDistancePx = requestedDismissDistancePx.coerceAtMost(maxDragDistancePx)
    val glassRadiusPx = actualOrbitRadiusPx * GLASS_ORBIT_RADIUS_MULTIPLIER
    val glassDiameter = with(density) { (glassRadiusPx * 2f).toDp() }
    val glassImageDiameter = glassDiameter * plasmaGlobeContentScale(plasmaGlobeRes)
    val motionSeconds = remember { mutableStateOf(0f) }
    LaunchedEffect(actualOrbitRadiusPx, isPlasmaPreview) {
        if (actualOrbitRadiusPx == 0f) {
            if (!isPlasmaPreview) {
                ambientArcs = emptyList()
                foregroundAmbientArcs = emptyList()
                anchoredDirectionalArcs = emptyList()
            }
        } else if (!isPlasmaPreview) {
            ambientArcs = createAmbientPlasmaArcs(random)
            foregroundAmbientArcs = createForegroundAmbientPlasmaArcs(random)
        }
    }
    val dragVisualOffset by animateOffsetAsState(
        targetValue = dragOffset,
        animationSpec = if (isDragging) {
            snap()
        } else {
            spring(
                dampingRatio = 0.38f,
                stiffness = Spring.StiffnessMediumLow,
            )
        },
        label = "Dismiss drag position",
    )
    val thumbCenter = center + dragVisualOffset
    val dragDistance = dragVisualOffset.getDistance()
    val directionalArcsActive = dragDistance > with(density) { 2.dp.toPx() }
    val currentDirectionalArcsActive by rememberUpdatedState(directionalArcsActive)
    val currentDiagnostics by rememberUpdatedState(diagnostics)
    val currentDragOffset by rememberUpdatedState(dragVisualOffset)
    val isOverDismissZone = isDismissRingReached(
        thumbCenter = thumbCenter,
        padCenter = center,
        dismissDistance = dismissDistancePx,
    )
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
    val plasmaBlue = lerp(colorScheme.tertiary, Color(0xFF93B6FF), 0.62f)
    val plasmaMagenta = lerp(Color.Magenta, colorScheme.secondary, 0.2f)
    val plasmaViolet = lerp(plasmaMagenta, Color(0xFF58236B), 0.52f)
    val infiniteTransition = rememberInfiniteTransition(label = "Dismiss plasma pulse")
    val corePulse = infiniteTransition.animateFloat(
        initialValue = 0.48f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Dismiss plasma core glow",
    )
    val corePhaseOne = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = FULL_CIRCLE_RADIANS,
        animationSpec = infiniteRepeatable(
            animation = tween(5_300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Dismiss plasma inner phase one",
    )
    val corePhaseTwo = infiniteTransition.animateFloat(
        initialValue = FULL_CIRCLE_RADIANS,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(7_100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Dismiss plasma inner phase two",
    )
    val globeTintProgress = infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.56f,
        animationSpec = infiniteRepeatable(
            animation = tween(4_600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Dismiss glass globe tint",
    )
    val ambientPulses = buildList {
        ambientArcs.forEachIndexed { index, arc ->
            add(
                infiniteTransition.animateFloat(
                    initialValue = 0.32f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(
                            durationMillis = arc.pulseDurationMillis,
                            delayMillis = arc.pulseStartDelayMillis,
                            easing = FastOutSlowInEasing,
                        ),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "Ambient plasma arc $index",
                ),
            )
        }
    }
    val foregroundAmbientPulses = buildList {
        foregroundAmbientArcs.forEachIndexed { index, foregroundArc ->
            val arc = foregroundArc.arc
            add(
                infiniteTransition.animateFloat(
                    initialValue = 0.32f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(
                            durationMillis = arc.pulseDurationMillis,
                            delayMillis = arc.pulseStartDelayMillis,
                            easing = FastOutSlowInEasing,
                        ),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "Foreground plasma arc $index",
                ),
            )
        }
    }
    LaunchedEffect(diagnostics.deformationOff) {
        val frozen = if (diagnostics.deformationOff) motionSeconds.value else null
        ambientArcs.forEach { it.renderCache.frozenMotionSeconds = frozen }
        foregroundAmbientArcs.forEach { it.arc.renderCache.frozenMotionSeconds = frozen }
        anchoredDirectionalArcs.forEach { it.arc.renderCache.frozenMotionSeconds = frozen }
    }
    LaunchedEffect(directionalArcsActive, actualOrbitRadiusPx, isPlasmaPreview, diagnostics.fixedArcCount) {
        nextDirectionalSpawnAt = Long.MAX_VALUE
        if (actualOrbitRadiusPx == 0f || isPlasmaPreview) {
            anchoredDirectionalArcs = emptyList()
            return@LaunchedEffect
        }
        if (!directionalArcsActive) {
            val detachedAt = SystemClock.uptimeMillis()
            anchoredDirectionalArcs = anchoredDirectionalArcs.map { arc ->
                if (arc.detachedAtMillis != null) arc else arc.copy(
                    detachedStart = thumbCenter,
                    detachedAtMillis = detachedAt,
                )
            }
            return@LaunchedEffect
        }
        val enteredAt = SystemClock.uptimeMillis()
        if (diagnostics.fixedArcCount) {
            anchoredDirectionalArcs = fixedDirectionalGroup(
                anchoredDirectionalArcs, random, center, actualOrbitRadiusPx, currentDragOffset, enteredAt,
            )
            return@LaunchedEffect
        }
        // Two pairs are already lit when the core leaves the central dead zone.
        if (anchoredDirectionalArcs.none { it.detachedAtMillis == null }) repeat(2) {
            anchoredDirectionalArcs = (anchoredDirectionalArcs + createAnchoredDirectionalArcPair(
                random = random,
                center = center,
                outerRadius = actualOrbitRadiusPx,
                direction = currentDragOffset,
                spawnedAtMillis = enteredAt - 120L,
            )).takeLast(MAX_ANCHORED_DIRECTIONAL_ARCS)
        }
        directionalNowMillis = enteredAt
        nextDirectionalSpawnAt = enteredAt + DIRECTIONAL_ARC_SPAWN_INTERVAL_MILLIS
    }
    // One clock drives deformation, aging, cleanup and scheduled spawning.
    LaunchedEffect(actualOrbitRadiusPx, center, isPlasmaPreview) {
        if (isPlasmaPreview) {
            motionSeconds.value = 0f
            return@LaunchedEffect
        }
        val previousMotionSeconds = motionSeconds.value
        val origin = withFrameNanos { it }
        while (currentCoroutineContext().isActive) {
            withFrameNanos {
                motionSeconds.value = previousMotionSeconds + (it - origin) / 1_000_000_000f
            }
            val now = SystemClock.uptimeMillis()
            directionalNowMillis = now
            if (anchoredDirectionalArcs.any { it.isExpiredAt(now) }) {
                anchoredDirectionalArcs = anchoredDirectionalArcs.filterNot { it.isExpiredAt(now) }
            }
            if (currentDirectionalArcsActive && actualOrbitRadiusPx > 0f && currentDiagnostics.fixedArcCount) {
                if (anchoredDirectionalArcs.count { it.detachedAtMillis == null } != 4) {
                    anchoredDirectionalArcs = fixedDirectionalGroup(
                        anchoredDirectionalArcs, random, center, actualOrbitRadiusPx, currentDragOffset, now,
                    )
                }
            } else if (currentDirectionalArcsActive && actualOrbitRadiusPx > 0f && now >= nextDirectionalSpawnAt) {
                anchoredDirectionalArcs = (
                    anchoredDirectionalArcs + createAnchoredDirectionalArcPair(
                        random = random,
                        center = center,
                        outerRadius = actualOrbitRadiusPx,
                        direction = currentDragOffset,
                        spawnedAtMillis = now,
                    )
                ).takeLast(MAX_ANCHORED_DIRECTIONAL_ARCS)
                nextDirectionalSpawnAt = now + DIRECTIONAL_ARC_SPAWN_INTERVAL_MILLIS
            }
        }
    }

    Box(
        modifier = modifier
            .heightIn(min = 240.dp)
            .onSizeChanged { padSize = it }
            .semantics(mergeDescendants = true) {
                contentDescription = dismissDragDescription
                onClick(label = dismissLabel) {
                    if (enabled) onDismiss()
                    enabled
                }
            }
            .pointerInput(enabled, padSize, dismissDistancePx) {
                detectDragGestures(
                    onDragStart = { startOffset ->
                        if (enabled) {
                            isDragging =
                                (startOffset - (center + dragVisualOffset)).getDistance() <= thumbRadiusPx
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        dragOffset = Offset.Zero
                    },
                    onDragEnd = {
                        if (
                            isDragging && isDismissRingReached(
                                thumbCenter = center + dragOffset,
                                padCenter = center,
                                dismissDistance = dismissDistancePx,
                            )
                        ) {
                            onDismiss()
                        }
                        isDragging = false
                        dragOffset = Offset.Zero
                    },
                    onDrag = { _, dragAmount ->
                        if (isDragging) {
                            dragOffset = (dragOffset + dragAmount).coerceToDismissPad(padSize, thumbRadiusPx)
                        }
                    },
                )
            },
    ) {
        PlasmaGlobeImage(
            drawableRes = plasmaGlobeRes,
            tintProgress = globeTintProgress,
            plasmaViolet = plasmaViolet,
            modifier = Modifier
                .align(Alignment.Center)
                .size(glassImageDiameter)
                .graphicsLayer { alpha = 0.78f },
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            perfProbe?.let { probe ->
                probe.widthPx = padSize.width
                probe.heightPx = padSize.height
                probe.ordinaryArcs = ambientArcs.size + foregroundAmbientArcs.size
                probe.activeArcs = anchoredDirectionalArcs.count { it.detachedAtMillis == null }
                probe.detachedArcs = anchoredDirectionalArcs.size - probe.activeArcs
                probe.isDragging = isDragging
                probe.isReturning = !isDragging && dragDistance > 0.01f
                probe.distanceDp = dragDistance / density.density
                probe.sphereRadiusDp = glassRadiusPx / density.density
                probe.distanceRadius = if (glassRadiusPx > 0f) dragDistance / glassRadiusPx else 0f
                probe.xDp = dragVisualOffset.x / density.density
                probe.yDp = dragVisualOffset.y / density.density
            }
            ambientArcs.forEachIndexed { index, arc ->
                drawPlasmaArc(
                    arc = arc,
                    start = thumbCenter,
                    end = pointOnOrbit(center, actualOrbitRadiusPx, arc.angle),
                    primary = primary,
                    plasmaBlue = plasmaBlue,
                    plasmaMagenta = plasmaMagenta,
                    pulse = if (isPlasmaPreview) 1f else ambientPulses[index].value,
                    motionSeconds = motionSeconds.value,
                    diagnostics = diagnostics,
                    ribbon = activeRibbon,
                )
            }
            anchoredDirectionalArcs.forEach { anchoredArc ->
                if (anchoredArc.drawsAboveCore) return@forEach
                val lifetimeFraction = anchoredArc.visibilityAt(directionalNowMillis)
                if (lifetimeFraction > 0f) {
                    drawPlasmaArc(
                        arc = anchoredArc.arc,
                        start = anchoredArc.detachedStart ?: thumbCenter,
                        end = anchoredArc.end,
                        primary = primary,
                        plasmaBlue = plasmaBlue,
                        plasmaMagenta = plasmaMagenta,
                        pulse = anchoredArc.pulseAt(directionalNowMillis),
                        motionSeconds = motionSeconds.value,
                        diagnostics = diagnostics,
                        ribbon = activeRibbon,
                        widthMultiplier = 1.7f,
                        alphaMultiplier = lifetimeFraction * 1.2f,
                    )
                }
            }
            if (isDragging && dragDistance > 0f) {
                val dragProgress = (dragDistance / dismissDistancePx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                drawPlasmaTrail(
                    center = thumbCenter,
                    dragOffset = dragVisualOffset,
                    primary = primary,
                    plasmaMagenta = plasmaMagenta,
                    intensity = dragProgress,
                )
            }
            if (!diagnostics.simpleCore) drawPlasmaHalo(
                center = thumbCenter,
                thumbRadius = thumbRadiusPx,
                plasmaBlue = plasmaBlue,
                plasmaMagenta = plasmaMagenta,
                plasmaViolet = plasmaViolet,
                pulse = corePulse.value,
            )
            drawGlassHints(
                center = center,
                radius = glassRadiusPx,
                color = colorScheme.onSurface,
                phase = corePhaseOne.value,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(dragVisualOffset.x.toInt(), dragVisualOffset.y.toInt()) }
                .size(thumbDiameter)
                .clip(CircleShape)
                .drawBehind {
                    if (diagnostics.simpleCore) {
                        drawCircle(Color(0xFF522278))
                    } else drawPlasmaOrb(
                        plasmaBlue = plasmaBlue,
                        plasmaMagenta = plasmaMagenta,
                        plasmaViolet = plasmaViolet,
                        phaseOne = corePhaseOne.value,
                        phaseTwo = corePhaseTwo.value,
                        pulse = corePulse.value,
                        isCharged = isOverDismissZone,
                    )
                },
            contentAlignment = Alignment.Center,
        ) {}
        Canvas(modifier = Modifier.fillMaxSize()) {
            foregroundAmbientArcs.forEachIndexed { index, foregroundArc ->
                drawPlasmaArc(
                    arc = foregroundArc.arc,
                    start = thumbCenter,
                    end = pointOnOrbit(
                        center,
                        actualOrbitRadiusPx * foregroundArc.endRadiusFraction,
                        foregroundArc.arc.angle,
                    ),
                    primary = primary,
                    plasmaBlue = plasmaBlue,
                    plasmaMagenta = plasmaMagenta,
                    pulse = if (isPlasmaPreview) 1f else foregroundAmbientPulses[index].value,
                    motionSeconds = motionSeconds.value,
                    diagnostics = diagnostics,
                    ribbon = activeRibbon,
                )
            }
            anchoredDirectionalArcs.forEach { anchoredArc ->
                if (!anchoredArc.drawsAboveCore) return@forEach
                val lifetimeFraction = anchoredArc.visibilityAt(directionalNowMillis)
                if (lifetimeFraction > 0f) {
                    drawPlasmaArc(
                        arc = anchoredArc.arc,
                        start = anchoredArc.detachedStart ?: thumbCenter,
                        end = anchoredArc.end,
                        primary = primary,
                        plasmaBlue = plasmaBlue,
                        plasmaMagenta = plasmaMagenta,
                        pulse = anchoredArc.pulseAt(directionalNowMillis),
                        motionSeconds = motionSeconds.value,
                        diagnostics = diagnostics,
                        ribbon = activeRibbon,
                        widthMultiplier = 1.7f,
                        alphaMultiplier = lifetimeFraction * 1.2f,
                    )
                }
            }
        }
        Text(
            text = dismissLabel,
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(dragVisualOffset.x.toInt(), dragVisualOffset.y.toInt()) },
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.96f),
        )
        Text(
            text = stringResource(R.string.drag_to_dismiss),
            modifier = Modifier.align(Alignment.BottomCenter),
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlasmaGlobeImage(
    drawableRes: Int,
    tintProgress: State<Float>,
    plasmaViolet: Color,
    modifier: Modifier = Modifier,
) {
    val tint = lerp(Color(0xFFFFFBFF), plasmaViolet, tintProgress.value)
    Image(
        painter = painterResource(drawableRes),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        colorFilter = ColorFilter.tint(tint, BlendMode.Modulate),
        modifier = modifier,
    )
}

private fun Offset.coerceToDismissPad(padSize: IntSize, thumbRadius: Float): Offset {
    val maxX = (padSize.width / 2f - thumbRadius).coerceAtLeast(0f)
    val maxY = (padSize.height / 2f - thumbRadius).coerceAtLeast(0f)
    return Offset(x = x.coerceIn(-maxX, maxX), y = y.coerceIn(-maxY, maxY))
}

internal fun isDismissRingReached(
    thumbCenter: Offset,
    padCenter: Offset,
    dismissDistance: Float,
): Boolean = (thumbCenter - padCenter).getDistance() >= dismissDistance

private data class PlasmaArc(
    val angle: Float,
    val bends: List<PlasmaBend>,
    val widthMultiplier: Float,
    val alpha: Float,
    val hasTerminalGlow: Boolean,
    val pulseDurationMillis: Int,
    val pulseStartDelayMillis: Int,
    val motionPhase: Float,
    val motionPeriodSeconds: Float,
    val renewalPeriodSeconds: Float,
    val deformationMultiplier: Float = 1f,
) {
    // Each live arc owns its mutable drawing objects; copies get an independent cache.
    val renderCache = PlasmaArcRenderCache()
}

private class PlasmaArcRenderCache {
    var frozenMotionSeconds: Float? = null
    var pathStart = Offset.Unspecified
    var pathEnd = Offset.Unspecified
    var pathTime = Float.NaN
    var hasStroke = false
    var pathCycle = Float.NaN
    var mesh: ArcMesh? = null
    val points = FloatArray(2 * MAX_ROUTE_POINTS)
    val path = Path()
    val paint = Paint().apply {
        isAntiAlias = true
        style = PaintingStyle.Stroke
        strokeCap = StrokeCap.Round
        strokeJoin = StrokeJoin.Round
    }
    private var start = Offset.Unspecified
    private var end = Offset.Unspecified
    private var primary = Color.Unspecified
    private var blue = Color.Unspecified
    private var magenta = Color.Unspecified
    private var brush: Brush? = null

    fun brush(start: Offset, end: Offset, primary: Color, blue: Color, magenta: Color): Brush {
        if (brush == null || this.start != start || this.end != end ||
            this.primary != primary || this.blue != blue || this.magenta != magenta
        ) {
            this.start = start
            this.end = end
            this.primary = primary
            this.blue = blue
            this.magenta = magenta
            brush = Brush.linearGradient(
                0f to Color.White,
                0.1f to blue,
                0.58f to magenta,
                1f to lerp(Color.Magenta, primary, 0.08f),
                start = start,
                end = end,
            )
        }
        return checkNotNull(brush)
    }
}

private data class PlasmaLightningSample(
    val arc: PlasmaArc,
    val widthMultiplier: Float,
    val alphaMultiplier: Float,
)

private data class ForegroundAmbientPlasmaArc(
    val arc: PlasmaArc,
    val endRadiusFraction: Float,
)

private data class AnchoredPlasmaArc(
    val arc: PlasmaArc,
    val end: Offset,
    val spawnedAtMillis: Long,
    val drawsAboveCore: Boolean,
    val detachedStart: Offset? = null,
    val detachedAtMillis: Long? = null,
)

private data class PlasmaBend(
    val fraction: Float,
    val perpendicularOffset: Float,
)

private fun fixedDirectionalGroup(
    arcs: List<AnchoredPlasmaArc>,
    random: Random,
    center: Offset,
    radius: Float,
    direction: Offset,
    now: Long,
): List<AnchoredPlasmaArc> {
    val active = arcs.filter { it.detachedAtMillis == null }
    val back = active.filterNot { it.drawsAboveCore }.take(2).toMutableList()
    val front = active.filter { it.drawsAboveCore }.take(2).toMutableList()
    while (back.size < 2 || front.size < 2) {
        val pair = createAnchoredDirectionalArcPair(random, center, radius, direction, now - 120L)
        if (back.size < 2) back.add(pair[0])
        if (front.size < 2) front.add(pair[1])
    }
    return (arcs.filter { it.detachedAtMillis != null }.takeLast(8) + back + front)
}

private fun createAnchoredDirectionalArcPair(
    random: Random,
    center: Offset,
    outerRadius: Float,
    direction: Offset,
    spawnedAtMillis: Long,
): List<AnchoredPlasmaArc> {
    val angle = atan2(direction.y, direction.x)
    val backgroundArc = createDirectionalPlasmaArc(random)
    val foregroundArc = createDirectionalPlasmaArc(random)
    return listOf(
        AnchoredPlasmaArc(
            arc = backgroundArc,
            end = pointOnOrbit(center, outerRadius, angle + backgroundArc.angle),
            spawnedAtMillis = spawnedAtMillis,
            drawsAboveCore = false,
        ),
        AnchoredPlasmaArc(
            arc = foregroundArc,
            end = pointOnOrbit(
                center,
                outerRadius * randomForegroundDepth(random),
                angle + foregroundArc.angle,
            ),
            spawnedAtMillis = spawnedAtMillis,
            drawsAboveCore = true,
        ),
    )
}

private fun createAmbientPlasmaArcs(random: Random): List<PlasmaArc> {
    val arcCount = BACKGROUND_AMBIENT_ARC_COUNT
    return List(arcCount) { index ->
        createPlasmaArc(
            random = random,
            angle = index * (FULL_CIRCLE_RADIANS / arcCount) + (random.nextFloat() - 0.5f) * 0.22f,
            bendAmplitude = 14f + random.nextFloat() * 18f,
            widthMultiplier = 0.36f + random.nextFloat() * 0.32f,
            alpha = 0.18f + random.nextFloat() * 0.26f,
            hasTerminalGlow = random.nextFloat() > 0.58f,
        )
    }
}

private fun createForegroundAmbientPlasmaArcs(random: Random): List<ForegroundAmbientPlasmaArc> =
    List(FOREGROUND_AMBIENT_ARC_COUNT) { index ->
        ForegroundAmbientPlasmaArc(
            arc = createPlasmaArc(
                random = random,
                angle = index * (FULL_CIRCLE_RADIANS / FOREGROUND_AMBIENT_ARC_COUNT) +
                    (random.nextFloat() - 0.5f) * 0.34f,
                bendAmplitude = 10f + random.nextFloat() * 18f,
                widthMultiplier = 0.3f + random.nextFloat() * 0.28f,
                alpha = 0.14f + random.nextFloat() * 0.22f,
                hasTerminalGlow = random.nextFloat() > 0.62f,
            ),
            endRadiusFraction = randomForegroundDepth(random),
        )
    }

private fun randomForegroundDepth(random: Random): Float =
    FOREGROUND_MIN_RADIUS_FRACTION +
        random.nextFloat() * (FOREGROUND_MAX_RADIUS_FRACTION - FOREGROUND_MIN_RADIUS_FRACTION)

private fun createPreviewLightningSamples(): List<PlasmaLightningSample> {
    val random = Random(17)
    return listOf(
        PlasmaLightningSample(
            arc = createPlasmaArc(
                random = random,
                angle = -0.62f,
                bendAmplitude = 18f,
                widthMultiplier = 0.54f,
                alpha = 0.68f,
                hasTerminalGlow = true,
            ),
            widthMultiplier = 1f,
            alphaMultiplier = 1f,
        ),
        PlasmaLightningSample(
            arc = createPlasmaArc(
                random = random,
                angle = 0.58f,
                bendAmplitude = 34f,
                widthMultiplier = 0.9f,
                alpha = 0.92f,
                hasTerminalGlow = true,
            ),
            widthMultiplier = 1.7f,
            alphaMultiplier = 1.2f,
        ),
    )
}

private fun createDirectionalPlasmaArc(random: Random): PlasmaArc =
    createPlasmaArc(
        random = random,
        angle = (random.nextFloat() - 0.5f) * 0.68f,
        bendAmplitude = 24f + random.nextFloat() * 24f,
        widthMultiplier = 0.7f + random.nextFloat() * 0.38f,
        alpha = 0.58f + random.nextFloat() * 0.3f,
        hasTerminalGlow = true,
    ).copy(
        motionPeriodSeconds = 1f + random.nextFloat() * 1.2f,
        renewalPeriodSeconds = 3f + random.nextFloat() * 3f,
        deformationMultiplier = 1.35f,
    )

private fun AnchoredPlasmaArc.visibilityAt(nowMillis: Long): Float {
    val age = (nowMillis - spawnedAtMillis).coerceAtLeast(0L)
    val fadeIn = (age / 120f).coerceIn(0f, 1f)
    val fadeOut = ((DIRECTIONAL_ARC_LIFETIME_MILLIS - age) / 650f).coerceIn(0f, 1f)
    val detachFade = detachedAtMillis?.let {
        val progress = ((nowMillis - it) / DIRECTIONAL_DETACH_FADE_MILLIS.toFloat()).coerceIn(0f, 1f)
        1f - progress * progress * (3f - 2f * progress)
    } ?: 1f
    return min(fadeIn, fadeOut) * detachFade
}

private fun AnchoredPlasmaArc.isExpiredAt(nowMillis: Long): Boolean =
    nowMillis - spawnedAtMillis >= DIRECTIONAL_ARC_LIFETIME_MILLIS ||
        detachedAtMillis?.let { nowMillis - it >= DIRECTIONAL_DETACH_FADE_MILLIS } == true

private fun AnchoredPlasmaArc.pulseAt(nowMillis: Long): Float {
    val elapsed = (nowMillis - spawnedAtMillis + arc.pulseStartDelayMillis).coerceAtLeast(0L)
    val phase = (elapsed % arc.pulseDurationMillis) / arc.pulseDurationMillis.toFloat()
    return 0.55f + 0.45f * ((sin(phase * FULL_CIRCLE_RADIANS) + 1f) / 2f)
}

private fun createPlasmaArc(
    random: Random,
    angle: Float,
    bendAmplitude: Float,
    widthMultiplier: Float,
    alpha: Float,
    hasTerminalGlow: Boolean,
): PlasmaArc {
    val segmentCount = random.nextInt(from = 3, until = MAX_ROUTE_POINTS)
    return PlasmaArc(
        angle = angle,
        bends = (1 until segmentCount).map { segment ->
            PlasmaBend(
                fraction = (segment.toFloat() / segmentCount) + (random.nextFloat() - 0.5f) * 0.1f,
                perpendicularOffset = (random.nextFloat() * 2f - 1f) * bendAmplitude,
            )
        },
        widthMultiplier = widthMultiplier,
        alpha = alpha,
        hasTerminalGlow = hasTerminalGlow,
        pulseDurationMillis = random.nextInt(from = 720, until = 1_140),
        pulseStartDelayMillis = random.nextInt(from = 0, until = 260),
        motionPhase = random.nextFloat() * FULL_CIRCLE_RADIANS,
        motionPeriodSeconds = 1.4f + random.nextFloat() * 2f,
        renewalPeriodSeconds = 4f + random.nextFloat() * 5f,
    )
}

private fun DrawScope.drawPlasmaArc(
    arc: PlasmaArc,
    start: Offset,
    end: Offset,
    primary: Color,
    plasmaBlue: Color,
    plasmaMagenta: Color,
    pulse: Float,
    widthMultiplier: Float = 1f,
    alphaMultiplier: Float = 1f,
    motionSeconds: Float = 0f,
    ribbon: PlasmaRibbon? = null,
    diagnostics: PlasmaDiagnosticsConfig = PlasmaDiagnosticsConfig(),
) {
    val cycleTime = motionSeconds + arc.motionPhase
    val cycle = kotlin.math.floor(cycleTime / arc.renewalPeriodSeconds)
    val cyclePosition = cycleTime % arc.renewalPeriodSeconds
    // Renew the route while invisible: fast extinction, brief break, quick reignition.
    val renewalAlpha = when {
        cyclePosition < 0.045f -> 0f
        cyclePosition < 0.14f -> ((cyclePosition - 0.045f) / 0.095f).coerceIn(0f, 1f)
        cyclePosition > arc.renewalPeriodSeconds - 0.055f ->
            ((arc.renewalPeriodSeconds - cyclePosition) / 0.055f).coerceIn(0f, 1f)
        else -> 1f
    }
    val intensity = (arc.alpha * alphaMultiplier * pulse * renewalAlpha).coerceIn(0f, 1f)
    if (intensity == 0f || start == end) return
    val cache = arc.renderCache
    if (!diagnostics.deformationOff) cache.frozenMotionSeconds = null
    val shapeTime = if (diagnostics.deformationOff) {
        cache.frozenMotionSeconds ?: motionSeconds.also { cache.frozenMotionSeconds = it }
    } else motionSeconds
    val full = ribbon != null && diagnostics.renderer == PlasmaRenderer.FULL_RIBBON
    val path = arc.toPath(start, end, shapeTime, cycle, !full)
    val strokeWidth =
        (1.dp.toPx() + 3.dp.toPx() * pulse) *
            arc.widthMultiplier *
            widthMultiplier *
            PLASMA_ARC_THICKNESS_MULTIPLIER
    val brush = if (full || diagnostics.gradientOff) null else cache.brush(start, end, primary, plasmaBlue, plasmaMagenta)
    if (arc.hasTerminalGlow) {
        val glowRadius = 7.dp.toPx() + 6.dp.toPx() * pulse
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to plasmaMagenta.copy(alpha = 0.45f * intensity),
                    0.45f to plasmaBlue.copy(alpha = 0.16f * intensity),
                    1f to Color.Transparent,
                ),
                center = end,
                radius = glowRadius,
            ),
            radius = glowRadius,
            center = end,
        )
    }
    val paint = arc.renderCache.paint
    if (ribbon != null) {
        ribbon.draw(
            drawContext.canvas.nativeCanvas, cache.mesh ?: ArcMesh().also { cache.mesh = it },
            cache.points, arc.bends.size + 2, strokeWidth, intensity,
            primary, plasmaBlue, plasmaMagenta, diagnostics,
        )
        if (full) return
    } else if (!diagnostics.glowOff) {
        drawPlasmaArcLayer(path, paint, brush, plasmaMagenta, strokeWidth * 6.0f, intensity * 0.025f)
        drawPlasmaArcLayer(path, paint, brush, plasmaMagenta, strokeWidth * 4.8f, intensity * 0.035f)
        drawPlasmaArcLayer(path, paint, brush, plasmaMagenta, strokeWidth * 3.8f, intensity * 0.055f)
        drawPlasmaArcLayer(path, paint, brush, plasmaMagenta, strokeWidth * 2.9f, intensity * 0.085f)
        drawPlasmaArcLayer(path, paint, brush, plasmaMagenta, strokeWidth * 2.1f, intensity * 0.13f)
        drawPlasmaArcLayer(path, paint, brush, plasmaMagenta, strokeWidth * 1.45f, intensity * 0.22f)
    }
    drawPlasmaArcLayer(path, paint, brush, plasmaMagenta, strokeWidth, intensity * 0.5f)
    paint.shader = null
    paint.color = Color.White.copy(alpha = intensity * 0.92f)
    paint.strokeWidth = strokeWidth * 0.24f
    drawContext.canvas.drawPath(path, paint)
}

private fun DrawScope.drawPlasmaArcLayer(
    path: Path,
    paint: Paint,
    brush: Brush?,
    solidColor: Color,
    width: Float,
    alpha: Float,
) {
    if (brush != null) {
        brush.applyTo(size, paint, alpha)
    } else {
        paint.shader = null
        paint.color = solidColor.copy(alpha = alpha)
    }
    paint.strokeWidth = width
    drawContext.canvas.drawPath(path, paint)
}

private fun DrawScope.drawPlasmaTrail(
    center: Offset,
    dragOffset: Offset,
    primary: Color,
    plasmaMagenta: Color,
    intensity: Float,
) {
    val distance = dragOffset.getDistance()
    if (distance == 0f) return
    val direction = dragOffset / distance
    repeat(3) { index ->
        val radius = (22 - index * 5).dp.toPx() * intensity
        val trailCenter = center - direction * (8 + index * 12).dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    plasmaMagenta.copy(alpha = (0.16f - index * 0.035f) * intensity),
                    primary.copy(alpha = (0.07f - index * 0.015f) * intensity),
                    Color.Transparent,
                ),
                center = trailCenter,
                radius = radius,
            ),
            radius = radius,
            center = trailCenter,
        )
    }
}

private fun DrawScope.drawPlasmaHalo(
    center: Offset,
    thumbRadius: Float,
    plasmaBlue: Color,
    plasmaMagenta: Color,
    plasmaViolet: Color,
    pulse: Float,
) {
    val radius = thumbRadius * 4.25f
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to plasmaMagenta.copy(alpha = 0.2f * pulse),
                0.22f to plasmaBlue.copy(alpha = 0.1f * pulse),
                0.55f to plasmaViolet.copy(alpha = 0.045f * pulse),
                0.78f to plasmaViolet.copy(alpha = 0.015f * pulse),
                1f to Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

private fun DrawScope.drawGlassHints(
    center: Offset,
    radius: Float,
    color: Color,
    phase: Float,
) {
    if (radius <= 0f) return
    drawArc(
        color = color.copy(alpha = 0.07f),
        startAngle = phase * 180f / PI.toFloat() + 202f,
        sweepAngle = 52f,
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f),
        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
    )
    drawArc(
        color = Color.White.copy(alpha = 0.055f),
        startAngle = phase * 180f / PI.toFloat() + 24f,
        sweepAngle = 26f,
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f),
        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawPlasmaOrb(
    plasmaBlue: Color,
    plasmaMagenta: Color,
    plasmaViolet: Color,
    phaseOne: Float,
    phaseTwo: Float,
    pulse: Float,
    isCharged: Boolean,
) {
    val radius = min(size.width, size.height) / 2f
    val center = Offset(size.width / 2f, size.height / 2f)
    val edgeColor = lerp(
        plasmaViolet,
        plasmaMagenta,
        if (isCharged) 0.62f else 0.46f,
    )
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to lerp(plasmaMagenta, Color.White, 0.16f).copy(alpha = 0.96f),
                0.3f to plasmaMagenta.copy(alpha = 0.94f),
                0.6f to plasmaViolet.copy(alpha = 0.76f),
                0.8f to edgeColor.copy(alpha = 0.42f),
                0.94f to edgeColor.copy(alpha = 0.1f),
                1f to edgeColor.copy(alpha = 0f),
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
    drawOrbBlob(
        center = center + Offset(cos(phaseOne.toDouble()).toFloat(), sin(phaseOne.toDouble()).toFloat()) * radius * 0.28f,
        radius = radius * 0.58f,
        color = plasmaBlue.copy(alpha = 0.32f * pulse),
    )
    drawOrbBlob(
        center = center + Offset(cos(phaseTwo.toDouble()).toFloat(), sin(phaseTwo.toDouble()).toFloat()) * radius * 0.32f,
        radius = radius * 0.5f,
        color = plasmaMagenta.copy(alpha = 0.38f * pulse),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.16f * pulse), Color.Transparent),
            center = center,
            radius = radius * 0.48f,
        ),
        radius = radius * 0.48f,
        center = center,
    )
    drawArc(
        color = Color.White.copy(alpha = 0.2f * pulse),
        startAngle = 222f,
        sweepAngle = 54f,
        useCenter = false,
        topLeft = Offset(center.x - radius * 0.76f, center.y - radius * 0.76f),
        size = androidx.compose.ui.geometry.Size(radius * 1.52f, radius * 1.52f),
        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawOrbBlob(center: Offset, radius: Float, color: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color, color.copy(alpha = color.alpha * 0.25f), Color.Transparent),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

private fun PlasmaArc.toPath(
    start: Offset,
    end: Offset,
    motionSeconds: Float,
    renewalCycle: Float,
    needsStroke: Boolean,
): Path {
    val cache = renderCache
    val path = cache.path
    if (cache.pathStart == start && cache.pathEnd == end &&
        (!needsStroke || cache.hasStroke) && cache.pathTime == motionSeconds && cache.pathCycle == renewalCycle
    ) return path
    cache.mesh?.invalidateRoute()
    cache.pathStart = start
    cache.pathEnd = end
    cache.pathTime = motionSeconds
    cache.hasStroke = needsStroke
    cache.pathCycle = renewalCycle
    if (needsStroke) path.rewind()
    val direction = end - start
    val distance = direction.getDistance()
    if (distance == 0f) return path.apply { moveTo(start.x, start.y) }
    val normal = Offset(x = -direction.y / distance, y = direction.x / distance)
    val phase = motionSeconds * FULL_CIRCLE_RADIANS / motionPeriodSeconds + motionPhase
    val riseProgress = ((motionSeconds + motionPhase) % renewalPeriodSeconds) / renewalPeriodSeconds
    return path.apply {
        cache.points[0] = start.x
        cache.points[1] = start.y
        if (needsStroke) moveTo(start.x, start.y)
        bends.forEachIndexed { index, bend ->
            val envelope = sin(bend.fraction * PI).toFloat()
            val sway = sin(phase + index * 1.7f) * distance * 0.045f
            val ripple = sin(phase * 1.83f + index * 2.3f) * distance * 0.014f
            val routeVariation = sin(renewalCycle * 2.4f + motionPhase + index) * distance * 0.035f
            val rise = Offset(0f, -distance * 0.12f * riseProgress * envelope)
            val point = start + direction * bend.fraction +
                normal * (bend.perpendicularOffset +
                    (sway + ripple + routeVariation) * envelope * deformationMultiplier) +
                rise * deformationMultiplier
            cache.points[2 * index + 2] = point.x
            cache.points[2 * index + 3] = point.y
            if (needsStroke) lineTo(point.x, point.y)
        }
        cache.points[2 * bends.size + 2] = end.x
        cache.points[2 * bends.size + 3] = end.y
        if (needsStroke) lineTo(end.x, end.y)
    }
}

private fun pointOnOrbit(center: Offset, radius: Float, angle: Float): Offset =
    Offset(
        x = center.x + cos(angle.toDouble()).toFloat() * radius,
        y = center.y + sin(angle.toDouble()).toFloat() * radius,
    )

private fun plasmaGlobeContentScale(drawableRes: Int): Float = when (drawableRes) {
    R.drawable.plasma_globe_reflections -> PLASMA_GLOBE_REFLECTIONS_CONTENT_SCALE
    R.drawable.plasma_globe_shell -> PLASMA_GLOBE_SHELL_CONTENT_SCALE
    else -> 1f
}

private const val FULL_CIRCLE_RADIANS = (2f * PI.toFloat())
private const val DIRECTIONAL_ARC_SPAWN_INTERVAL_MILLIS = 1_100L
private const val DIRECTIONAL_ARC_LIFETIME_MILLIS = 5_200L
private const val DIRECTIONAL_DETACH_FADE_MILLIS = 600L
private const val BACKGROUND_AMBIENT_ARC_COUNT = 20
private const val FOREGROUND_AMBIENT_ARC_COUNT = 20
private const val FOREGROUND_MIN_RADIUS_FRACTION = 0.38f
private const val FOREGROUND_MAX_RADIUS_FRACTION = 0.84f
private const val MAX_ANCHORED_DIRECTIONAL_ARCS = 12
private const val GLASS_ORBIT_RADIUS_MULTIPLIER = 1.08f
private const val PLASMA_GLOBE_REFLECTIONS_CONTENT_SCALE = 1.13f
private const val PLASMA_GLOBE_SHELL_CONTENT_SCALE = 1.11f
private const val PLASMA_ARC_THICKNESS_MULTIPLIER = 2f

@Composable
private fun PlasmaLightningSamples(modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
    val plasmaBlue = lerp(colorScheme.tertiary, Color(0xFF93B6FF), 0.62f)
    val plasmaMagenta = lerp(Color.Magenta, colorScheme.secondary, 0.2f)
    val samples = remember { createPreviewLightningSamples() }
    Canvas(modifier = modifier) {
        val left = size.width * 0.12f
        val right = size.width * 0.88f
        val sampleYPositions = listOf(size.height * 0.34f, size.height * 0.66f)
        samples.forEachIndexed { index, sample ->
            val y = sampleYPositions[index]
            drawPlasmaArc(
                arc = sample.arc,
                start = Offset(left, y),
                end = Offset(right, y),
                primary = primary,
                plasmaBlue = plasmaBlue,
                plasmaMagenta = plasmaMagenta,
                pulse = 1f,
                widthMultiplier = sample.widthMultiplier,
                alphaMultiplier = sample.alphaMultiplier,
            )
        }
    }
}

@Preview(name = "Lightning samples light", showBackground = true)
@Composable
private fun PlasmaLightningSamplesLightPreview() {
    WakeUpSamuraiTheme(darkTheme = false) {
        PlasmaLightningSamples(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
    }
}

@Preview(
    name = "Lightning samples dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PlasmaLightningSamplesDarkPreview() {
    WakeUpSamuraiTheme(darkTheme = true) {
        PlasmaLightningSamples(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
    }
}

@Preview(name = "Dismiss plasma light", showBackground = true)
@Composable
private fun DismissDragPadLightPreview() {
    WakeUpSamuraiTheme(darkTheme = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            DismissDragPad(
                onDismiss = {},
                enabled = true,
                isPlasmaPreview = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Preview(
    name = "Dismiss plasma dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DismissDragPadDarkPreview() {
    WakeUpSamuraiTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            DismissDragPad(
                onDismiss = {},
                enabled = true,
                isPlasmaPreview = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
