package com.pillpronto.domain.recognition

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EmbeddingCenteringTest {

    @Test
    fun `mean null - intoarce vectorul neschimbat`() {
        val v = floatArrayOf(1f, 2f, 3f)
        assertArrayEquals(v, v.centered(null), 1e-6f)
    }

    @Test
    fun `mean nenul - scade element cu element`() {
        val v = floatArrayOf(5f, 3f, 1f)
        val mean = floatArrayOf(1f, 1f, 1f)

        val result = v.centered(mean)

        assertArrayEquals(floatArrayOf(4f, 2f, 0f), result, 1e-6f)
    }

    @Test
    fun `dimensiuni diferite - arunca eroare`() {
        val v = floatArrayOf(1f, 2f, 3f)
        val mean = floatArrayOf(1f, 1f)

        assertThrows(IllegalArgumentException::class.java) { v.centered(mean) }
    }
}
