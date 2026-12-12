package com.yavin.wakeupsamurai.ui.debug

import com.yavin.wakeupsamurai.ui.ringing.PlasmaPerfProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlasmaPerfWindowTest {
    @Test
    fun measuresIntervalsRatherThanAveragingInstantaneousFps() {
        val window = PlasmaPerfWindow()
        val probe = PlasmaPerfProbe()
        window.reset(0L, probe)
        window.add(10_000_000L, probe)
        window.add(30_000_000L, probe)
        window.add(60_000_000L, probe)
        val result = window.summary()
        assertEquals(3, result.intervals)
        assertEquals(60.0, result.windowMillis, 0.0001)
        assertEquals(50.0, result.fps, 0.0001)
        assertEquals(20.0, result.meanMillis, 0.0001)
        assertEquals(30.0, result.p95Millis, 0.0001)
        assertEquals(30.0, result.maxMillis, 0.0001)
    }

    @Test
    fun nearestRankP95DoesNotBecomeMaximumForTwentyIntervals() {
        val window = PlasmaPerfWindow()
        val probe = PlasmaPerfProbe()
        window.reset(0L, probe)
        repeat(19) { window.add((it + 1L) * 10_000_000L, probe) }
        window.add(290_000_000L, probe)
        val result = window.summary()
        assertEquals(10.0, result.p95Millis, 0.0001)
        assertEquals(100.0, result.maxMillis, 0.0001)
    }

    @Test
    fun resetExcludesOldConfigurationPauseAndMotion() {
        val window = PlasmaPerfWindow()
        val probe = PlasmaPerfProbe().apply { ordinaryArcs = 40 }
        window.reset(0L, probe)
        probe.xDp = 50f
        probe.distanceDp = 50f
        probe.activeArcs = 4
        probe.isReturning = true
        window.add(100_000_000L, probe)
        val changed = window.summary()
        assertTrue(changed.positionChanged)
        assertTrue(changed.arcCountChanged)
        assertTrue(changed.returningSeen)
        assertEquals(0f, changed.minDistanceDp, 0f)
        assertEquals(50f, changed.maxDistanceDp, 0f)

        probe.isReturning = false
        window.reset(20_000_000_000L, probe)
        window.add(20_020_000_000L, probe)
        val reset = window.summary()
        assertEquals(1, reset.intervals)
        assertEquals(20.0, reset.windowMillis, 0.0001)
        assertFalse(reset.positionChanged)
        assertFalse(reset.arcCountChanged)
        assertFalse(reset.returningSeen)
        assertEquals(50f, reset.minDistanceDp, 0f)
    }
}
