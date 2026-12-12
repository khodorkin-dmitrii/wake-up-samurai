package com.yavin.wakeupsamurai.ui.debug

import com.yavin.wakeupsamurai.ui.ringing.PlasmaPerfProbe
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Reused primitive buffers; no per-frame samples/collections are allocated. */
internal class PlasmaPerfWindow {
    private var intervals = LongArray(1024)
    private var sorted = LongArray(1024)
    private var count = 0
    private var start = 0L
    private var previous = 0L
    private var minDistance = 0f
    private var maxDistance = 0f
    private var previousX = 0f
    private var previousY = 0f
    private var ordinary = 0
    private var active = 0
    private var detached = 0
    private var moved = false
    private var countChanged = false
    private var draggingSeen = false
    private var returningSeen = false

    fun reset(now: Long, probe: PlasmaPerfProbe) {
        count = 0
        start = now
        previous = now
        minDistance = probe.distanceDp
        maxDistance = probe.distanceDp
        previousX = probe.xDp
        previousY = probe.yDp
        ordinary = probe.ordinaryArcs
        active = probe.activeArcs
        detached = probe.detachedArcs
        moved = false
        countChanged = false
        draggingSeen = probe.isDragging
        returningSeen = probe.isReturning
    }

    fun add(now: Long, probe: PlasmaPerfProbe) {
        if (now <= previous) return
        if (count == intervals.size) {
            intervals = intervals.copyOf(intervals.size * 2)
            sorted = LongArray(intervals.size)
        }
        intervals[count++] = now - previous
        previous = now
        minDistance = min(minDistance, probe.distanceDp)
        maxDistance = max(maxDistance, probe.distanceDp)
        moved = moved || kotlin.math.abs(probe.xDp - previousX) > 0.01f ||
            kotlin.math.abs(probe.yDp - previousY) > 0.01f
        previousX = probe.xDp
        previousY = probe.yDp
        countChanged = countChanged || ordinary != probe.ordinaryArcs || active != probe.activeArcs ||
            detached != probe.detachedArcs
        ordinary = probe.ordinaryArcs
        active = probe.activeArcs
        detached = probe.detachedArcs
        draggingSeen = draggingSeen || probe.isDragging
        returningSeen = returningSeen || probe.isReturning
    }

    fun durationNanos(): Long = previous - start

    fun summary(): PlasmaPerfSummary {
        require(count > 0)
        intervals.copyInto(sorted, endIndex = count)
        java.util.Arrays.sort(sorted, 0, count)
        val duration = durationNanos()
        return PlasmaPerfSummary(
            duration / 1_000_000.0, count, count * 1_000_000_000.0 / duration,
            duration / count.toDouble() / 1_000_000.0,
            sorted[(ceil(count * 0.95).toInt() - 1).coerceAtLeast(0)] / 1_000_000.0,
            sorted[count - 1] / 1_000_000.0,
            minDistance, maxDistance, moved, countChanged, draggingSeen, returningSeen,
        )
    }
}

internal data class PlasmaPerfSummary(
    val windowMillis: Double,
    val intervals: Int,
    val fps: Double,
    val meanMillis: Double,
    val p95Millis: Double,
    val maxMillis: Double,
    val minDistanceDp: Float,
    val maxDistanceDp: Float,
    val positionChanged: Boolean,
    val arcCountChanged: Boolean,
    val draggingSeen: Boolean,
    val returningSeen: Boolean,
)
