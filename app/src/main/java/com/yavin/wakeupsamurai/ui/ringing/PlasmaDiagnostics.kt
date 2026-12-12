package com.yavin.wakeupsamurai.ui.ringing

/** All false is the agreed production appearance. These controls are exposed only by DebugScreen. */
data class PlasmaDiagnosticsConfig(
    val glowOff: Boolean = false,
    val gradientOff: Boolean = false,
    val fixedArcCount: Boolean = false,
    val deformationOff: Boolean = false,
)

/** Main-thread-only telemetry. Plain fields deliberately do not invalidate composition. */
class PlasmaPerfProbe {
    var widthPx: Int = 0
    var heightPx: Int = 0
    var ordinaryArcs: Int = 0
    var activeArcs: Int = 0
    var detachedArcs: Int = 0
    var isDragging: Boolean = false
    var isReturning: Boolean = false
    var distanceDp: Float = 0f
    var distanceRadius: Float = 0f
    var sphereRadiusDp: Float = 0f
    var xDp: Float = 0f
    var yDp: Float = 0f
}
