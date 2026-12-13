package com.yavin.wakeupsamurai.ui.debug

import android.os.Build
import com.yavin.wakeupsamurai.ui.ringing.PlasmaRenderer
import android.os.SystemClock
import android.util.Log
import com.yavin.wakeupsamurai.ui.ringing.PlasmaDiagnosticsConfig
import com.yavin.wakeupsamurai.ui.ringing.PlasmaPerfProbe
import org.json.JSONObject
import java.util.UUID

internal class PlasmaPerfSession(
    private val density: Float,
    private val refreshRate: Float?,
    private val debuggable: Boolean,
    private val preview: Boolean,
) {
    private val sessionId = UUID.randomUUID().toString()
    private var origin = 0L
    private var started = false
    private var resumed = false
    private var ended = false
    var revision: Int = 0
        private set
    var config = PlasmaDiagnosticsConfig()
        private set

    fun start(width: Int, height: Int) {
        if (started || ended || preview || width <= 0 || height <= 0) return
        origin = SystemClock.elapsedRealtimeNanos()
        started = true
        emit("session_start") {
            put("ribbonBackend", if (PlasmaRenderer.ribbonsSupported) "Canvas.drawVertices" else "unsupported")
            put("ribbonTexture", "plasma_glow_profile.png 256x4 RGBA nodpi alpha=0..253")
            put("model", Build.MODEL)
            put("manufacturer", Build.MANUFACTURER)
            put("api", Build.VERSION.SDK_INT)
            put("density", density)
            put("widthPx", width)
            put("heightPx", height)
            put("refreshRateHz", refreshRate ?: JSONObject.NULL)
            put("debuggable", debuggable)
            put("buildType", if (debuggable) "debuggable" else "non_debuggable")
            put("buildTypeSource", "ApplicationInfo.FLAG_DEBUGGABLE")
            put("measurement", "compose_frame_clock_callbacks")
        }
        if (resumed) emit("session_resume")
    }

    fun change(next: PlasmaDiagnosticsConfig, reset: Boolean, probe: PlasmaPerfProbe) {
        val old = config
        config = next
        revision++
        emit("config_changed") {
            put("oldConfig", old.json())
            put("newConfig", next.json())
            put("reason", if (reset) "reset" else "toggle")
            put("fixedCountReconciliation", old.fixedArcCount != next.fixedArcCount)
            put("activeEnhancedBefore", probe.activeArcs)
            put("detachedBefore", probe.detachedArcs)
            put("activeTarget", if (next.fixedArcCount && probe.distanceDp > 2f) 4 else JSONObject.NULL)
        }
    }

    fun lifecycle(isResumed: Boolean) {
        if (resumed == isResumed) return
        resumed = isResumed
        emit(if (isResumed) "session_resume" else "session_pause")
    }

    fun end() {
        if (ended) return
        if (resumed) lifecycle(false)
        emit("session_end")
        ended = true
    }

    fun sample(summary: PlasmaPerfSummary, probe: PlasmaPerfProbe, transition: Boolean) {
        if (!resumed) return
        emit("perf_sample") {
            put("measurement", "compose_frame_clock_callbacks")
            put("transitionWindow", transition)
            put("windowMs", summary.windowMillis)
            put("intervalCount", summary.intervals)
            put("fps", summary.fps)
            put("meanCallbackMs", summary.meanMillis)
            put("p95CallbackMs", summary.p95Millis)
            put("maxCallbackMs", summary.maxMillis)
            put("ordinaryArcs", probe.ordinaryArcs)
            put("activeEnhancedArcs", probe.activeArcs)
            put("detachedArcs", probe.detachedArcs)
            put("arcCountChanged", summary.arcCountChanged)
            put("isDragging", probe.isDragging)
            put("isReturning", probe.isReturning)
            put("draggingSeen", summary.draggingSeen)
            put("returningSeen", summary.returningSeen)
            put("distanceDp", probe.distanceDp)
            put("distanceRadius", probe.distanceRadius)
            put("sphereRadiusDp", probe.sphereRadiusDp)
            put("minDistanceDp", summary.minDistanceDp)
            put("maxDistanceDp", summary.maxDistanceDp)
            put("positionChanged", summary.positionChanged)
            put("widthPx", probe.widthPx)
            put("heightPx", probe.heightPx)
        }
    }

    private fun emit(event: String, body: JSONObject.() -> Unit = {}) {
        if (!started || ended || preview) return
        val json = JSONObject()
            .put("schemaVersion", 3)
            .put("event", event)
            .put("sessionId", sessionId)
            .put("elapsedMs", (SystemClock.elapsedRealtimeNanos() - origin) / 1_000_000.0)
            .put("configRevision", revision)
            .put("config", config.json())
        json.body()
        Log.i("PlasmaPerf", json.toString())
    }
}

private fun PlasmaDiagnosticsConfig.json(): JSONObject = JSONObject()
    .put("simpleCore", simpleCore)
    .put("renderer", renderer.name)
    .put("glowOff", glowOff)
    .put("gradientOff", gradientOff)
    .put("fixedArcCount", fixedArcCount)
    .put("deformationOff", deformationOff)
