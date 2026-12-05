package com.yavin.wakeupsamurai.ui.ringing

import android.content.res.Configuration
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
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
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun DismissDragPad(
    onDismiss: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val dismissLabel = stringResource(R.string.dismiss)
    val dismissDragDescription = stringResource(R.string.dismiss_drag_description)
    val thumbDiameter = 72.dp
    val orbitRadius = 104.dp
    val thumbRadiusPx = with(density) { thumbDiameter.toPx() / 2f }
    val requestedOrbitRadiusPx = with(density) { orbitRadius.toPx() }
    val requestedDismissDistancePx = with(density) { thumbDiameter.toPx() * 1.2f }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    var ambientArcs by remember { mutableStateOf(emptyList<PlasmaArc>()) }
    var directionalArcs by remember { mutableStateOf(emptyList<PlasmaArc>()) }
    val random = remember { Random(System.nanoTime()) }
    val center = Offset(padSize.width / 2f, padSize.height / 2f)
    val maxDragDistancePx =
        (minOf(padSize.width, padSize.height) / 2f - thumbRadiusPx).coerceAtLeast(0f)
    val actualOrbitRadiusPx = requestedOrbitRadiusPx.coerceAtMost(maxDragDistancePx)
    val dismissDistancePx = requestedDismissDistancePx.coerceAtMost(maxDragDistancePx)
    LaunchedEffect(actualOrbitRadiusPx) {
        if (actualOrbitRadiusPx == 0f) {
            ambientArcs = emptyList()
            directionalArcs = emptyList()
        } else {
            while (currentCoroutineContext().isActive) {
                ambientArcs = createAmbientPlasmaArcs(random)
                directionalArcs = createDirectionalPlasmaArcs(random)
                delay(900)
            }
        }
    }
    val dragVisualOffset by animateOffsetAsState(
        targetValue = dragOffset,
        animationSpec = if (isDragging) snap() else spring(),
        label = "Dismiss drag position",
    )
    val thumbCenter = center + dragVisualOffset
    val dragDistance = dragVisualOffset.getDistance()
    val isOverDismissZone = isDismissRingReached(
        thumbCenter = thumbCenter,
        padCenter = center,
        dismissDistance = dismissDistancePx,
    )
    val infiniteTransition = rememberInfiniteTransition(label = "Dismiss plasma pulse")
    val corePulse by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Dismiss plasma core glow",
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
                ).value,
            )
        }
    }
    val directionalPulses = buildList {
        directionalArcs.forEachIndexed { index, arc ->
            add(
                infiniteTransition.animateFloat(
                    initialValue = 0.4f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(
                            durationMillis = arc.pulseDurationMillis,
                            delayMillis = arc.pulseStartDelayMillis,
                            easing = FastOutSlowInEasing,
                        ),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "Directional plasma arc $index",
                ).value,
            )
        }
    }
    val primary = MaterialTheme.colorScheme.primary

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
        Canvas(modifier = Modifier.fillMaxSize()) {
            ambientArcs.forEachIndexed { index, arc ->
                drawPlasmaArc(
                    arc = arc,
                    start = thumbCenter,
                    end = pointOnOrbit(center, actualOrbitRadiusPx, arc.angle),
                    primary = primary,
                    pulse = ambientPulses[index],
                )
            }
            if (isDragging && dragDistance > 0f) {
                val dragAngle = atan2(dragVisualOffset.y, dragVisualOffset.x)
                val dragProgress = (dragDistance / dismissDistancePx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                directionalArcs.forEachIndexed { index, arc ->
                    drawPlasmaArc(
                        arc = arc,
                        start = thumbCenter,
                        end = pointOnOrbit(
                            center = center,
                            radius = actualOrbitRadiusPx,
                            angle = dragAngle + arc.angle,
                        ),
                        primary = primary,
                        pulse = directionalPulses[index],
                        widthMultiplier = 1.6f + dragProgress * 0.8f,
                        alphaMultiplier = 0.8f + dragProgress * 0.7f,
                    )
                }
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Magenta.copy(alpha = 0.26f * corePulse),
                        primary.copy(alpha = 0.12f * corePulse),
                        Color.Transparent,
                    ),
                    center = thumbCenter,
                    radius = thumbRadiusPx * 2.4f,
                ),
                radius = thumbRadiusPx * 2.4f,
                center = thumbCenter,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(dragVisualOffset.x.toInt(), dragVisualOffset.y.toInt()) }
                .size(thumbDiameter)
                .clip(CircleShape)
                .background(primary),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = dismissLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
        Text(
            text = stringResource(R.string.drag_to_dismiss),
            modifier = Modifier.align(Alignment.BottomCenter),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    val pulseDurationMillis: Int,
    val pulseStartDelayMillis: Int,
)

private data class PlasmaBend(
    val fraction: Float,
    val perpendicularOffset: Float,
)

private fun createAmbientPlasmaArcs(random: Random): List<PlasmaArc> {
    val arcCount = 12
    return List(arcCount) { index ->
        createPlasmaArc(
            random = random,
            angle = index * (2f * PI.toFloat() / arcCount) + (random.nextFloat() - 0.5f) * 0.22f,
            bendAmplitude = 14f + random.nextFloat() * 18f,
            widthMultiplier = 0.34f + random.nextFloat() * 0.42f,
            alpha = 0.28f + random.nextFloat() * 0.34f,
        )
    }
}

private fun createDirectionalPlasmaArcs(random: Random): List<PlasmaArc> =
    List(4) {
        createPlasmaArc(
            random = random,
            angle = (random.nextFloat() - 0.5f) * 0.68f,
            bendAmplitude = 24f + random.nextFloat() * 24f,
            widthMultiplier = 0.7f + random.nextFloat() * 0.38f,
            alpha = 0.58f + random.nextFloat() * 0.3f,
        )
    }

private fun createPlasmaArc(
    random: Random,
    angle: Float,
    bendAmplitude: Float,
    widthMultiplier: Float,
    alpha: Float,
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
        pulseDurationMillis = random.nextInt(from = 720, until = 1_140),
        pulseStartDelayMillis = random.nextInt(from = 0, until = 260),
    )
}

private fun DrawScope.drawPlasmaArc(
    arc: PlasmaArc,
    start: Offset,
    end: Offset,
    primary: Color,
    pulse: Float,
    widthMultiplier: Float = 1f,
    alphaMultiplier: Float = 1f,
) {
    val path = arc.toPath(start, end)
    val strokeWidth = (1.dp.toPx() + 3.dp.toPx() * pulse) * arc.widthMultiplier * widthMultiplier
    val brush = Brush.linearGradient(
        colors = listOf(
            primary.copy(alpha = 0.32f * pulse),
            Color.Magenta.copy(alpha = 0.86f * pulse),
            primary.copy(alpha = 0.58f * pulse),
        ),
        start = start,
        end = end,
    )
    drawPath(
        path = path,
        brush = brush,
        alpha = arc.alpha * alphaMultiplier * 0.2f * pulse,
        style = Stroke(width = strokeWidth * 3.4f, cap = StrokeCap.Round),
    )
    drawPath(
        path = path,
        brush = brush,
        alpha = arc.alpha * alphaMultiplier * pulse,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )
    drawPath(
        path = path,
        color = Color.White.copy(alpha = arc.alpha * alphaMultiplier * 0.78f * pulse),
        style = Stroke(width = strokeWidth * 0.3f, cap = StrokeCap.Round),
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

@Preview(name = "Dismiss plasma light", showBackground = true)
@Composable
private fun DismissDragPadLightPreview() {
    WakeUpSamuraiTheme(darkTheme = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            DismissDragPad(onDismiss = {}, enabled = true, modifier = Modifier.fillMaxSize())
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
            DismissDragPad(onDismiss = {}, enabled = true, modifier = Modifier.fillMaxSize())
        }
    }
}
