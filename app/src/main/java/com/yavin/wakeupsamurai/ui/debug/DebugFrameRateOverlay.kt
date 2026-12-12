package com.yavin.wakeupsamurai.ui.debug

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.yavin.wakeupsamurai.R
import com.yavin.wakeupsamurai.ui.ringing.PlasmaPerfProbe
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

/** Frame-clock cadence, not a measurement of completed GPU/presented frames. */
@Composable
internal fun DebugFrameRateOverlay(
    probe: PlasmaPerfProbe,
    session: PlasmaPerfSession,
    configRevision: Int,
    modifier: Modifier = Modifier,
) {
    val isPreview = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var sample by remember { mutableStateOf<FrameRateSample?>(null) }
    val window = remember { PlasmaPerfWindow() }
    DisposableEffect(lifecycleOwner, session) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> session.lifecycle(true)
                Lifecycle.Event.ON_PAUSE -> session.lifecycle(false)
                Lifecycle.Event.ON_DESTROY -> session.end()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        session.lifecycle(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            session.end()
        }
    }
    LaunchedEffect(lifecycleOwner, isPreview, configRevision, session) {
        if (isPreview) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            sample = null
            var windowStart = withFrameNanos { it }
            window.reset(windowStart, probe)
            var transitionWindow = true
            var intervals = 0
            while (currentCoroutineContext().isActive) {
                val now = withFrameNanos { it }
                // A click can change the session before recomposition cancels this effect.
                if (session.revision != configRevision) break
                window.add(now, probe)
                intervals++
                val elapsed = now - windowStart
                if (elapsed >= SAMPLE_WINDOW_NANOS) {
                    val averageMillis = elapsed.toDouble() / intervals / 1_000_000.0
                    sample = FrameRateSample(1_000.0 / averageMillis, averageMillis)
                    windowStart = now
                    intervals = 0
                }
                if (window.durationNanos() >= PERF_WINDOW_NANOS) {
                    session.sample(window.summary(), probe, transitionWindow)
                    transitionWindow = false
                    window.reset(now, probe)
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
private const val PERF_WINDOW_NANOS = 2_000_000_000L
