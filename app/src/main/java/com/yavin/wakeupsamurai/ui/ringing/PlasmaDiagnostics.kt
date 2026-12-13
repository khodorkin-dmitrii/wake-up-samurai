package com.yavin.wakeupsamurai.ui.ringing

enum class PlasmaRenderer {
    LEGACY_STROKES, TEXTURED_RIBBON, TRIMMED_GLOW, FULL_RIBBON;

    val supported: Boolean get() = this == LEGACY_STROKES || ribbonsSupported

    companion object {
        val ribbonsSupported get() = android.os.Build.VERSION.SDK_INT >= 29
        val production get() = if (ribbonsSupported) FULL_RIBBON else LEGACY_STROKES
    }
}

/** Debug reset uses Legacy regardless of the production renderer. These controls are exposed only by DebugScreen. */
data class PlasmaDiagnosticsConfig(
    val renderer: PlasmaRenderer = PlasmaRenderer.LEGACY_STROKES,
    val simpleCore: Boolean = false,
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
