package com.pillpronto.domain.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionStabilityTest {

    private fun detectionAt(box: RectF01) = Detection(
        classId = 0,
        label = "cutie_medicament",
        confidence = 0.9f,
        box = box
    )

    private val baseBox = RectF01(cx = 0.5f, cy = 0.5f, width = 0.3f, height = 0.3f)

    @Test
    fun `fara detectie - reseteaza starea`() {
        val previous = StabilityState(anchor = baseBox, stableSinceMs = 100L)

        val result = updateStability(previous, detection = null, nowMs = 200L)

        assertNull(result.anchor)
        assertNull(result.stableSinceMs)
    }

    @Test
    fun `prima detectie - devine ancora, stabil de acum`() {
        val result = updateStability(StabilityState(), detectionAt(baseBox), nowMs = 100L)

        assertEquals(baseBox, result.anchor)
        assertEquals(100L, result.stableSinceMs)
    }

    @Test
    fun `detectie apropiata de ancora - pastreaza stableSinceMs original`() {
        val previous = StabilityState(anchor = baseBox, stableSinceMs = 100L)
        val almostSame = baseBox.copy(cx = baseBox.cx + 0.01f)

        val result = updateStability(previous, detectionAt(almostSame), nowMs = 300L)

        assertEquals(100L, result.stableSinceMs)
    }

    @Test
    fun `miscare peste prag - reseteaza ancora si cronometrul`() {
        val previous = StabilityState(anchor = baseBox, stableSinceMs = 100L)
        val movedAway = baseBox.copy(cx = baseBox.cx + 0.2f)

        val result = updateStability(previous, detectionAt(movedAway), nowMs = 300L)

        assertEquals(movedAway, result.anchor)
        assertEquals(300L, result.stableSinceMs)
    }

    @Test
    fun `isHeldFor - sub pragul de timp e fals`() {
        val state = StabilityState(anchor = baseBox, stableSinceMs = 100L)

        assertFalse(state.isHeldFor(nowMs = 400L, holdMs = 500L))
    }

    @Test
    fun `isHeldFor - la sau peste pragul de timp e adevarat`() {
        val state = StabilityState(anchor = baseBox, stableSinceMs = 100L)

        assertTrue(state.isHeldFor(nowMs = 600L, holdMs = 500L))
    }

    @Test
    fun `isHeldFor - fara stableSinceMs e mereu fals`() {
        val state = StabilityState()

        assertFalse(state.isHeldFor(nowMs = 10_000L, holdMs = 500L))
    }
}
