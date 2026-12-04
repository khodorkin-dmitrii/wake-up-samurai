package com.yavin.wakeupsamurai.ui.ringing

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DismissDragPadTest {
    @Test
    fun `one short drag into the ring dismisses the alarm`() {
        assertTrue(
            isDismissRingReached(
                thumbCenter = Offset(190f, 100f),
                padCenter = Offset(100f, 100f),
                dismissDistance = 86f,
            ),
        )
    }

    @Test
    fun `releasing before the dismiss ring returns without dismissing`() {
        assertFalse(
            isDismissRingReached(
                thumbCenter = Offset(170f, 100f),
                padCenter = Offset(100f, 100f),
                dismissDistance = 86f,
            ),
        )
    }
}
