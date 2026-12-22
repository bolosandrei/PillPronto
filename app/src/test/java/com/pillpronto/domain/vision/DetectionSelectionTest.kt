package com.pillpronto.domain.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetectionSelectionTest {

    private fun detection(confidence: Float, label: String = "cutie_medicament") = Detection(
        classId = 0,
        label = label,
        confidence = confidence,
        box = RectF01(cx = 0.5f, cy = 0.5f, width = 0.3f, height = 0.3f)
    )

    @Test
    fun `lista goala - intoarce null`() {
        assertNull(pickBestDetection(emptyList()))
    }

    @Test
    fun `o singura detectie - o intoarce pe aceea`() {
        val only = detection(confidence = 0.42f)
        assertEquals(only, pickBestDetection(listOf(only)))
    }

    @Test
    fun `mai multe detectii - alege scorul maxim`() {
        val low = detection(confidence = 0.2f)
        val high = detection(confidence = 0.9f)
        val mid = detection(confidence = 0.5f)

        assertEquals(high, pickBestDetection(listOf(low, high, mid)))
    }
}
