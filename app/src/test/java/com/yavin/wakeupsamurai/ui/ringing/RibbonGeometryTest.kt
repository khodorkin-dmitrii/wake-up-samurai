package com.yavin.wakeupsamurai.ui.ringing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RibbonGeometryTest {
    @Test
    fun frozenRouteCanPulseAcrossCapLimitWithoutMovingItsBends() {
        val points = floatArrayOf(0f, 0f, 3f, 5f, 6f, 8f)
        val cached = RibbonGeometry()
        cached.build(points, 3, 1f)
        for (width in listOf(25f, 2f)) {
            cached.resize(width)
            val fresh = RibbonGeometry()
            fresh.build(points, 3, width)
            org.junit.Assert.assertArrayEquals(fresh.positions, cached.positions, 0.001f)
        }
    }

    @Test
    fun boostedCoreFadesInsideGlassMarginEvenWhenSwitchingWithFrozenRoute() {
        val geometry = RibbonGeometry()
        val halfWidth = 15f * 3.25f // upper bound for the boosted stroke in dp
        val points = floatArrayOf(0f, 0f, 135f, 0f)
        val last = 4 * (geometry.build(points, 2, halfWidth) - 1)
        val original = geometry.positions[last]
        geometry.resize(halfWidth, full = true)
        assertTrue(geometry.positions[last] in 135.01f..145.8f)
        assertTrue(geometry.positions[0] in -10.8f..-0.01f)
        geometry.resize(halfWidth, full = false)
        assertEquals(original, geometry.positions[last], 0.001f)
    }

    @Test
    fun collapsedRouteDoesNotReplayPreviousStrip() {
        val geometry = RibbonGeometry()
        assertTrue(geometry.build(floatArrayOf(0f, 0f, 1f, 1f), 2, 3f) > 0)
        assertEquals(0, geometry.build(FloatArray(6), 3, 3f))
    }

    @Test
    fun repeatedPointsAndHairpinsKeepSharedSectionsOrderedAndBounded() {
        val geometry = RibbonGeometry()
        val points = floatArrayOf(0f, 0f, 2f, 80f, 2f, 80f, 2.01f, -80f, 10f, 0f)
        val n = geometry.build(points, 5, 10f)
        val p = geometry.positions
        assertTrue(n >= 4)
        for (i in 0 until n) {
            val j = 4 * i
            if (i > 0) assertTrue(p[j] > p[j - 4])
            assertEquals(p[j], p[j + 2], 0f)
            assertTrue(p[j + 3] > p[j + 1])
            assertTrue(abs(p[j + 3] - p[j + 1]) <= 30.001f)
        }
        assertTrue((0 until n).any { (p[it * 4 + 1] + p[it * 4 + 3]) / 2 == 80f })
        assertTrue((0 until n).any { (p[it * 4 + 1] + p[it * 4 + 3]) / 2 == -80f })
    }
}
