package com.pillpronto.domain.usecase

import com.pillpronto.util.FakeEnrolledMedicationRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class EnrollMedicationUseCaseTest {

    private val repository = FakeEnrolledMedicationRepository()
    private val useCase = EnrollMedicationUseCase(repository)
    private val sourceImage = byteArrayOf(10, 20, 30)

    @Test
    fun `persista o captura legata de codCim`() = runTest {
        val embedding = floatArrayOf(0.1f, 0.2f, 0.3f)

        useCase("W43451001", embedding, sourceImage)

        assertEquals(1, repository.saved.size)
        assertEquals("W43451001", repository.saved[0].first)
        assertArrayEquals(embedding, repository.saved[0].second, 1e-6f)
        assertArrayEquals(sourceImage, repository.savedSourceImages[0])
    }

    @Test
    fun `mai multe capturi pentru acelasi codCim salveaza mai multe randuri`() = runTest {
        useCase("W43451001", floatArrayOf(0.1f), sourceImage)
        useCase("W43451001", floatArrayOf(0.2f), sourceImage)

        assertEquals(2, repository.saved.size)
        assertEquals(2, repository.savedSourceImages.size)
    }

    @Test
    fun `codCim gol nu persista nimic`() = runTest {
        useCase("", floatArrayOf(0.1f), sourceImage)
        assertEquals(0, repository.saved.size)
    }

    @Test
    fun `embedding gol nu persista nimic`() = runTest {
        useCase("W43451001", floatArrayOf(), sourceImage)
        assertEquals(0, repository.saved.size)
    }

    @Test
    fun `sourceImage gol nu persista nimic`() = runTest {
        useCase("W43451001", floatArrayOf(0.1f), byteArrayOf())
        assertEquals(0, repository.saved.size)
    }
}
