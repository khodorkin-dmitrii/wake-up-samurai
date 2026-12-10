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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.delay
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
) {
    val density = LocalDensity.current
    val dismissLabel = stringResource(R.string.dismiss)
    val dismissDragDescription = stringResource(R.string.dismiss_drag_description)
    val thumbDiameter = 72.dp
    val orbitRadius = 135.dp
    val thumbRadiusPx = with(density) { thumbDiameter.toPx() / 2f }
    val requestedOrbitRadiusPx = with(density) { orbitRadius.toPx() }
    val requestedDismissDistancePx = with(density) { thumbDiameter.toPx() * 1.2f }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    var isReturning by remember { mutableStateOf(false) }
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
    val random = remember { Random(System.nanoTime()) }
    val center = Offset(padSize.width / 2f, padSize.height / 2f)
    val maxDragDistancePx =
        (minOf(padSize.width, padSize.height) / 2f - thumbRadiusPx).coerceAtLeast(0f)
    val actualOrbitRadiusPx = requestedOrbitRadiusPx.coerceAtMost(maxDragDistancePx)
    val dismissDistancePx = requestedDismissDistancePx.coerceAtMost(maxDragDistancePx)
    val glassRadiusPx = actualOrbitRadiusPx * GLASS_ORBIT_RADIUS_MULTIPLIER
    val glassDiameter = with(density) { (glassRadiusPx * 2f).toDp() }
    val glassImageDiameter = glassDiameter * plasmaGlobeContentScale(plasmaGlobeRes)
    LaunchedEffect(actualOrbitRadiusPx, isPlasmaPreview) {
        if (actualOrbitRadiusPx == 0f) {
            if (!isPlasmaPreview) {
                ambientArcs = emptyList()
                foregroundAmbientArcs = emptyList()
                anchoredDirectionalArcs = emptyList()
            }
        } else if (!isPlasmaPreview) {
            while (currentCoroutineContext().isActive) {
                ambientArcs = createAmbientPlasmaArcs(random)
                foregroundAmbientArcs = createForegroundAmbientPlasmaArcs(random)
                delay(900)
            }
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
        finishedListener = { finalOffset ->
            if (finalOffset == Offset.Zero) isReturning = false
        },
        label = "Dismiss drag position",
    )
    val thumbCenter = center + dragVisualOffset
    val dragDistance = dragVisualOffset.getDistance()
    val currentThumbCenter by rememberUpdatedState(thumbCenter)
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
    val corePulse by infiniteTransition.animateFloat(
        initialValue = 0.48f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Dismiss plasma core glow",
    )
    val corePhaseOne by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = FULL_CIRCLE_RADIANS,
        animationSpec = infiniteRepeatable(
            animation = tween(5_300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Dismiss plasma inner phase one",
    )
    val corePhaseTwo by infiniteTransition.animateFloat(
        initialValue = FULL_CIRCLE_RADIANS,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(7_100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Dismiss plasma inner phase two",
    )
    val globeTintProgress by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.56f,
        animationSpec = infiniteRepeatable(
            animation = tween(4_600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Dismiss glass globe tint",
    )
    val globeTint = lerp(Color(0xFFFFFBFF), plasmaViolet, globeTintProgress)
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
                ).value,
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
                ).value,
            )
        }
    }
    LaunchedEffect(isDragging, actualOrbitRadiusPx, isPlasmaPreview) {
        if (!isDragging || actualOrbitRadiusPx == 0f || isPlasmaPreview) return@LaunchedEffect
        while (currentCoroutineContext().isActive) {
            val currentDistance = currentDragOffset.getDistance()
            if (currentDistance > thumbRadiusPx * 0.12f) {
                anchoredDirectionalArcs = (
                    anchoredDirectionalArcs + createAnchoredDirectionalArcPair(
                        random = random,
                        center = center,
                        outerRadius = actualOrbitRadiusPx,
                        start = currentThumbCenter,
                        direction = currentDragOffset,
                        spawnedAtMillis = SystemClock.uptimeMillis(),
                    )
                ).takeLast(MAX_ANCHORED_DIRECTIONAL_ARCS)
            }
            delay(DIRECTIONAL_ARC_SPAWN_INTERVAL_MILLIS)
        }
    }
    LaunchedEffect(isReturning, actualOrbitRadiusPx, isPlasmaPreview) {
        if (!isReturning || actualOrbitRadiusPx == 0f || isPlasmaPreview) return@LaunchedEffect
        while (currentCoroutineContext().isActive && isReturning) {
            if (currentDragOffset.getDistance() > thumbRadiusPx * 0.08f) {
                anchoredDirectionalArcs = (
                    anchoredDirectionalArcs + createAnchoredDirectionalArcPair(
                        random = random,
                        center = center,
                        outerRadius = actualOrbitRadiusPx,
                        start = currentThumbCenter,
                        direction = currentDragOffset,
                        spawnedAtMillis = SystemClock.uptimeMillis(),
                    )
                ).takeLast(MAX_ANCHORED_DIRECTIONAL_ARCS)
            }
            delay(RETURN_ARC_SPAWN_INTERVAL_MILLIS)
        }
    }
    LaunchedEffect(isDragging, isPlasmaPreview) {
        if (isPlasmaPreview) return@LaunchedEffect
        do {
            directionalNowMillis = SystemClock.uptimeMillis()
            anchoredDirectionalArcs = anchoredDirectionalArcs.filter {
                directionalNowMillis - it.spawnedAtMillis < DIRECTIONAL_ARC_LIFETIME_MILLIS
            }
            delay(DIRECTIONAL_ARC_FRAME_INTERVAL_MILLIS)
        } while (isDragging || anchoredDirectionalArcs.isNotEmpty())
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
                            if (isDragging) isReturning = false
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        dragOffset = Offset.Zero
                    },
                    onDragEnd = {
                        val wasDragging = isDragging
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
                        isReturning = wasDragging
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
        Image(
            painter = painterResource(plasmaGlobeRes),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(globeTint, BlendMode.Modulate),
            modifier = Modifier
                .align(Alignment.Center)
                .size(glassImageDiameter)
                .graphicsLayer { alpha = 0.78f },
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            ambientArcs.forEachIndexed { index, arc ->
                drawPlasmaArc(
                    arc = arc,
                    start = thumbCenter,
                    end = pointOnOrbit(center, actualOrbitRadiusPx, arc.angle),
                    primary = primary,
                    plasmaBlue = plasmaBlue,
                    plasmaMagenta = plasmaMagenta,
                    pulse = if (isPlasmaPreview) 1f else ambientPulses[index],
                )
            }
            anchoredDirectionalArcs.forEach { anchoredArc ->
                if (anchoredArc.drawsAboveCore) return@forEach
                val ageMillis = directionalNowMillis - anchoredArc.spawnedAtMillis
                val lifetimeFraction = (1f - ageMillis.toFloat() / DIRECTIONAL_ARC_LIFETIME_MILLIS)
                    .coerceIn(0f, 1f)
                if (lifetimeFraction > 0f) {
                    drawPlasmaArc(
                        arc = anchoredArc.arc,
                        start = anchoredArc.start,
                        end = anchoredArc.end,
                        primary = primary,
                        plasmaBlue = plasmaBlue,
                        plasmaMagenta = plasmaMagenta,
                        pulse = anchoredArc.pulseAt(directionalNowMillis),
                        widthMultiplier = 1.7f,
                        alphaMultiplier = lifetimeFraction * (0.9f + lifetimeFraction * 0.6f),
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
            drawPlasmaHalo(
                center = thumbCenter,
                thumbRadius = thumbRadiusPx,
                plasmaBlue = plasmaBlue,
                plasmaMagenta = plasmaMagenta,
                plasmaViolet = plasmaViolet,
                pulse = corePulse,
            )
            drawGlassHints(
                center = center,
                radius = glassRadiusPx,
                color = colorScheme.onSurface,
                phase = corePhaseOne,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(dragVisualOffset.x.toInt(), dragVisualOffset.y.toInt()) }
                .size(thumbDiameter)
                .clip(CircleShape)
                .drawBehind {
                    drawPlasmaOrb(
                        plasmaBlue = plasmaBlue,
                        plasmaMagenta = plasmaMagenta,
                        plasmaViolet = plasmaViolet,
                        phaseOne = corePhaseOne,
                        phaseTwo = corePhaseTwo,
                        pulse = corePulse,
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
                    pulse = if (isPlasmaPreview) 1f else foregroundAmbientPulses[index],
                )
            }
            anchoredDirectionalArcs.forEach { anchoredArc ->
                if (!anchoredArc.drawsAboveCore) return@forEach
                val ageMillis = directionalNowMillis - anchoredArc.spawnedAtMillis
                val lifetimeFraction = (1f - ageMillis.toFloat() / DIRECTIONAL_ARC_LIFETIME_MILLIS)
                    .coerceIn(0f, 1f)
                if (lifetimeFraction > 0f) {
                    drawPlasmaArc(
                        arc = anchoredArc.arc,
                        start = anchoredArc.start,
                        end = anchoredArc.end,
                        primary = primary,
                        plasmaBlue = plasmaBlue,
                        plasmaMagenta = plasmaMagenta,
                        pulse = anchoredArc.pulseAt(directionalNowMillis),
                        widthMultiplier = 1.7f,
                        alphaMultiplier = lifetimeFraction * (0.9f + lifetimeFraction * 0.6f),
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
)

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
    val start: Offset,
    val end: Offset,
    val spawnedAtMillis: Long,
    val drawsAboveCore: Boolean,
)

private data class PlasmaBend(
    val fraction: Float,
    val perpendicularOffset: Float,
)

private fun createAnchoredDirectionalArcPair(
    random: Random,
    center: Offset,
    outerRadius: Float,
    start: Offset,
    direction: Offset,
    spawnedAtMillis: Long,
): List<AnchoredPlasmaArc> {
    val angle = atan2(direction.y, direction.x)
    val backgroundArc = createDirectionalPlasmaArc(random)
    val foregroundArc = createDirectionalPlasmaArc(random)
    return listOf(
        AnchoredPlasmaArc(
            arc = backgroundArc,
            start = start,
            end = pointOnOrbit(center, outerRadius, angle + backgroundArc.angle),
            spawnedAtMillis = spawnedAtMillis,
            drawsAboveCore = false,
        ),
        AnchoredPlasmaArc(
            arc = foregroundArc,
            start = start,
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
            widthMultiplier = 0.22f + random.nextFloat() * 0.3f,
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
                widthMultiplier = 0.18f + random.nextFloat() * 0.26f,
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
                widthMultiplier = 0.42f,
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
    )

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
    val segmentCount = random.nextInt(from = 3, until = 6)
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
) {
    val path = arc.toPath(start, end)
    val strokeWidth =
        (1.dp.toPx() + 3.dp.toPx() * pulse) *
            arc.widthMultiplier *
            widthMultiplier *
            PLASMA_ARC_THICKNESS_MULTIPLIER
    val intensity = (arc.alpha * alphaMultiplier * pulse).coerceIn(0f, 1f)
    val plasmaTail = lerp(Color.Magenta, primary, 0.08f)
    val brush = Brush.linearGradient(
        colorStops = arrayOf(
            0f to Color.White,
            0.1f to plasmaBlue,
            0.58f to plasmaMagenta,
            1f to plasmaTail,
        ),
        start = start,
        end = end,
    )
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
    drawPlasmaArcLayer(path, brush, strokeWidth * 6.0f, intensity * 0.025f)
    drawPlasmaArcLayer(path, brush, strokeWidth * 4.8f, intensity * 0.035f)
    drawPlasmaArcLayer(path, brush, strokeWidth * 3.8f, intensity * 0.055f)
    drawPlasmaArcLayer(path, brush, strokeWidth * 2.9f, intensity * 0.085f)
    drawPlasmaArcLayer(path, brush, strokeWidth * 2.1f, intensity * 0.13f)
    drawPlasmaArcLayer(path, brush, strokeWidth * 1.45f, intensity * 0.22f)
    drawPlasmaArcLayer(path, brush, strokeWidth, intensity * 0.5f)
    drawPath(
        path = path,
        color = Color.White.copy(alpha = intensity * 0.92f),
        style = Stroke(
            width = strokeWidth * 0.24f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
}

private fun DrawScope.drawPlasmaArcLayer(
    path: Path,
    brush: Brush,
    width: Float,
    alpha: Float,
) {
    drawPath(
        path = path,
        brush = brush,
        alpha = alpha,
        style = Stroke(
            width = width,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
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

private fun PlasmaArc.toPath(start: Offset, end: Offset): Path {
    val direction = end - start
    val distance = direction.getDistance()
    if (distance == 0f) return Path().apply { moveTo(start.x, start.y) }
    val normal = Offset(x = -direction.y / distance, y = direction.x / distance)
    return Path().apply {
        moveTo(start.x, start.y)
        bends.forEach { bend ->
            val point = start + direction * bend.fraction + normal * bend.perpendicularOffset
            lineTo(point.x, point.y)
        }
        lineTo(end.x, end.y)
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
private const val DIRECTIONAL_ARC_SPAWN_INTERVAL_MILLIS = 140L
private const val RETURN_ARC_SPAWN_INTERVAL_MILLIS = 180L
private const val DIRECTIONAL_ARC_LIFETIME_MILLIS = 680L
private const val DIRECTIONAL_ARC_FRAME_INTERVAL_MILLIS = 75L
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
