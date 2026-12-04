package com.yavin.wakeupsamurai.ui.ringing

import android.content.res.Configuration
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.StrokeCap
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
    val ringRadius = 104.dp
    val ringStrokeWidth = 20.dp
    val thumbRadiusPx = with(density) { thumbDiameter.toPx() / 2f }
    val requestedRingRadiusPx = with(density) { ringRadius.toPx() }
    val ringStrokeWidthPx = with(density) { ringStrokeWidth.toPx() }
    val requestedDismissDistancePx = with(density) { thumbDiameter.toPx() * 1.2f }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    val center = Offset(padSize.width / 2f, padSize.height / 2f)
    val maxDragDistancePx =
        (minOf(padSize.width, padSize.height) / 2f - thumbRadiusPx).coerceAtLeast(0f)
    val actualRingRadiusPx = requestedRingRadiusPx.coerceAtMost(maxDragDistancePx)
    val dismissDistancePx = requestedDismissDistancePx.coerceAtMost(maxDragDistancePx)
    val dragVisualOffset by animateOffsetAsState(
        targetValue = dragOffset,
        animationSpec = if (isDragging) snap() else spring(),
        label = "Dismiss drag position",
    )
    val thumbCenter = center + dragVisualOffset
    val isOverDismissZone = isDismissRingReached(
        thumbCenter = thumbCenter,
        padCenter = center,
        dismissDistance = dismissDistancePx,
    )
    val ringScale by animateFloatAsState(
        targetValue = if (isOverDismissZone) 1.06f else 1f,
        animationSpec = spring(),
        label = "Dismiss ring scale",
    )
    val infiniteTransition = rememberInfiniteTransition(label = "Dismiss ring pulse")
    val ringPulse by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Dismiss ring glow",
    )
    val primary = MaterialTheme.colorScheme.primary
    val ringBrush = Brush.sweepGradient(
        colors = listOf(
            primary,
            Color.Magenta,
            primary.copy(alpha = 0.7f),
            primary,
        ),
        center = center,
    )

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
            val scaledRingRadius = actualRingRadiusPx * ringScale
            drawCircle(
                color = primary.copy(alpha = 0.14f * ringPulse),
                radius = scaledRingRadius,
                center = center,
                style = Stroke(width = ringStrokeWidthPx * 2.8f, cap = StrokeCap.Round),
            )
            drawCircle(
                brush = ringBrush,
                radius = scaledRingRadius,
                center = center,
                alpha = 0.72f + 0.28f * ringPulse,
                style = Stroke(width = ringStrokeWidthPx, cap = StrokeCap.Round),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.48f * ringPulse),
                radius = scaledRingRadius,
                center = center,
                style = Stroke(width = ringStrokeWidthPx * 0.16f, cap = StrokeCap.Round),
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

@Preview(name = "Dismiss drag pad light", showBackground = true)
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
    name = "Dismiss drag pad dark",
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
