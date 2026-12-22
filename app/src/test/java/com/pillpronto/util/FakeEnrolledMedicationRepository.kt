package com.pillpronto.util

import com.pillpronto.domain.model.EnrolledMedication
import com.pillpronto.domain.repository.EnrolledMedicationRepository

class FakeEnrolledMedicationRepository : EnrolledMedicationRepository {
    val saved: MutableList<Pair<String, FloatArray>> = mutableListOf()
    // Populat DOAR de save() real (Faza 4e) — RecognizeMedicationUseCaseTest/
    // ClearEnrolledMedicationsUseCaseTest scriu direct in `saved`, ocolind save(), si nu au
    // nevoie de cadrul brut.
    val savedSourceImages: MutableList<ByteArray> = mutableListOf()

    override suspend fun save(codCim: String, embedding: FloatArray, sourceImage: ByteArray) {
        saved += codCim to embedding
        savedSourceImages += sourceImage
    }

    override suspend fun findAll(): List<EnrolledMedication> =
        saved.map { EnrolledMedication(it.first, it.second) }

    override suspend fun clearAll() {
        saved.clear()
    }
}
