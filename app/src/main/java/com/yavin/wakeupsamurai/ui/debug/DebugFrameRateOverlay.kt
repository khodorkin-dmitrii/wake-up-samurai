package com.yavin.wakeupsamurai.ui.debug

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.yavin.wakeupsamurai.R
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

/** Frame-clock cadence, not a measurement of completed GPU/presented frames. */
@Composable
internal fun DebugFrameRateOverlay(modifier: Modifier = Modifier) {
    val isPreview = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var sample by remember { mutableStateOf<FrameRateSample?>(null) }
    LaunchedEffect(lifecycleOwner, isPreview) {
        if (isPreview) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            sample = null
            var windowStart = withFrameNanos { it }
            var intervals = 0
            while (currentCoroutineContext().isActive) {
                val now = withFrameNanos { it }
                intervals++
                val elapsed = now - windowStart
                if (elapsed >= SAMPLE_WINDOW_NANOS) {
                    val averageMillis = elapsed.toDouble() / intervals / 1_000_000.0
                    sample = FrameRateSample(1_000.0 / averageMillis, averageMillis)
                    windowStart = now
                    intervals = 0
                }
            }
        }
    }
    val displayed = if (isPreview) FrameRateSample(60.0, 16.7) else sample
    Surface(
        modifier = modifier.widthIn(min = 132.dp),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Text(
            text = displayed?.let {
                stringResource(R.string.debug_frame_rate, it.fps, it.frameMillis)
            } ?: stringResource(R.string.debug_frame_rate_pending),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
        )
    }
}

private data class FrameRateSample(val fps: Double, val frameMillis: Double)

private const val SAMPLE_WINDOW_NANOS = 500_000_000L
